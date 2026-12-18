package com.xiaofengzhuxue.settlement.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.web.XlsxWorkbook;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.recruitment.mapper.PlacementMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import com.xiaofengzhuxue.recruitment.service.ApplicationService;
import com.xiaofengzhuxue.recruitment.service.JobPostService;
import com.xiaofengzhuxue.recruitment.service.RecruitmentAccess;
import com.xiaofengzhuxue.rules.service.BusinessRulesService;
import com.xiaofengzhuxue.settlement.dto.SettlementDto;
import com.xiaofengzhuxue.settlement.dto.SettlementQuery;
import com.xiaofengzhuxue.settlement.entity.SettlementRows.*;
import com.xiaofengzhuxue.settlement.mapper.SettlementMapper;
import com.xiaofengzhuxue.workhour.service.StudentMonthLock;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SettlementService {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final Scope CENTER = new Scope(null, null, false);

    private final SettlementMapper mapper;
    private final SettlementCalculator calculator;
    private final StudentMonthLock months;
    private final RecruitmentAccess access;
    private final PlacementMapper placement;
    private final RecruitmentMapper recruitment;
    private final JobPostService clock;
    private final OperationAudit audit;
    private final NoticeMapper notices;
    private final ObjectMapper json;
    private final TransactionTemplate write;
    private final ReentrantLock[] postingGates = IntStream.range(0, 128).mapToObj(i -> new ReentrantLock(true))
            .toArray(ReentrantLock[]::new);

    public SettlementService(SettlementMapper mapper, SettlementCalculator calculator, StudentMonthLock months,
                             RecruitmentAccess access, PlacementMapper placement, RecruitmentMapper recruitment,
                             JobPostService clock, OperationAudit audit, NoticeMapper notices,
                             ObjectMapper json, PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.calculator = calculator;
        this.months = months;
        this.access = access;
        this.placement = placement;
        this.recruitment = recruitment;
        this.clock = clock;
        this.audit = audit;
        this.notices = notices;
        this.json = json;
        this.write = new TransactionTemplate(transactions);
        write.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        write.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly=true)
    public PageResponse<SettlementDto.Statement> list(SessionPrincipal actor, SettlementQuery query, String role) {
        Scope scope = scope(actor, role);
        LocalDate month = month(query.getMonth(), !"STUDENT".equals(role));
        Long student = "CENTER".equals(role) ? optionalId(query.getStudentId()) : scope.student();
        Long unit = "CENTER".equals(role) ? optionalId(query.getUnitId()) : scope.unit();
        String status = text(query.getStatus());
        var rows = mapper.bills(student, unit, month, status, scope.published(), query.getPageSize(), query.offset())
                .stream().map(row -> view(row, scope)).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(),
                mapper.countBills(student, unit, month, status, scope.published()));
    }

    @Transactional(readOnly=true)
    public SettlementDto.Statement statement(SessionPrincipal actor, String id) {
        var scope = scope(actor, null);
        return view(findBill(WireValues.id(id), scope), scope);
    }

    public List<SettlementDto.Batch<SettlementDto.Statement>> generate(SessionPrincipal actor, String month,
                                                                      SettlementDto.Generate input) {
        scope(actor, "CENTER");
        var period = BusinessRulesService.parseMonth(month);
        distinct(input.studentIds(), "studentIds");
        return batch(input.studentIds(), id -> write.execute(result -> generateOne(actor, WireValues.id(id), period)));
    }

    private SettlementDto.Statement generateOne(SessionPrincipal actor, long studentId, YearMonth period) {
        lockMonth(studentId, period);
        Student student = required(mapper.student(studentId));
        Bill bill = mapper.studentBill(studentId, period.atDay(1));
        Posting original = bill == null ? null : required(mapper.original(bill.id()));
        if (original != null && !"DRAFT".equals(original.status())) return view(bill, CENTER);
        var sources = calculator.eligible(studentId, period);
        if (sources.isEmpty()) throw ApiException.conflict("该学生当月没有可结算的排班");
        if (bill == null) {
            mapper.createBill("M-" + period + "-" + studentId, studentId, period.atDay(1),
                    student.realName(), student.studentNo(), actor.accountId());
            long id = mapper.generated();
            mapper.addPosting(id, 1, "ORIGINAL", actor.accountId(), null);
            bill = findBill(id, CENTER);
            original = required(mapper.original(id));
        }
        required(mapper.lockPosting(original.id()));
        calculator.rebuildOriginal(bill, original, sources);
        audit.success(actor, "SETTLEMENT_GENERATE", "SETTLEMENT", bill.id());
        return view(bill, CENTER);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public SettlementDto.Supplement supplement(SessionPrincipal actor, String key, SettlementDto.SupplementInput input) {
        scope(actor, "CENTER");
        var bill = findBill(WireValues.id(key), CENTER);
        lockMonth(bill.studentId(), YearMonth.from(bill.workMonth()));
        var postings = mapper.postings(bill.id());
        if (postings.isEmpty() || !"FINALIZED".equals(postings.getLast().status()))
            throw ApiException.conflict("上一笔结算定稿后才能创建补结");
        var revisions = ids(input.workHourRevisionIds(), "workHourRevisionIds");
        var sources = calculator.additional(bill, revisions, true);
        mapper.addPosting(bill.id(), postings.getLast().sequenceNo() + 1, "SUPPLEMENT",
                actor.accountId(), input.reason().strip());
        long posting = mapper.generated();
        calculator.write(bill, posting, sources, true);
        audit.success(actor, "SETTLEMENT_SUPPLEMENT_CREATE", "SETTLEMENT", bill.id());
        var row = required(mapper.posting(posting));
        return supplementView(row, bill, lines(row, CENTER));
    }

    public List<SettlementDto.Batch<SettlementDto.Publication>> publish(SessionPrincipal actor, String month,
                                                                         SettlementDto.Publish input) {
        scope(actor, "CENTER");
        var period = BusinessRulesService.parseMonth(month);
        var keys = input.targets().stream().map(SettlementDto.Target::id).toList();
        distinct(keys, "targets");
        var results = new ArrayList<SettlementDto.Batch<SettlementDto.Publication>>();
        for (var item : input.targets()) results.add(one(item.id(), () -> write.execute(status -> publishOne(actor, period, item, input.appealPeriodDays()))));
        return results;
    }

    private SettlementDto.Publication publishOne(SessionPrincipal actor, YearMonth period, SettlementDto.Target target,
                                                  Integer appealDays) {
        var initial = target(target);
        var bill = findBill(initial.billId(), CENTER);
        verifyMonth(bill, period);
        lockMonth(bill.studentId(), period);
        var posting = lockPosting(initial.id());
        if (!"DRAFT".equals(posting.status())) return publication(posting, bill);
        if ("ORIGINAL".equals(posting.kind())) {
            var eligible = calculator.eligible(bill.studentId(), period);
            if (eligible.isEmpty()) throw ApiException.conflict("该学生当月没有可结算的排班");
            calculator.rebuildOriginal(bill, posting, eligible);
        } else {
            List<Long> selectedRevisions = mapper.postingRevisionIds(posting.id());
            calculator.clearDraft(posting.id());
            calculator.write(bill, posting.id(), calculator.additional(bill, selectedRevisions, true), true);
        }
        var policy = mapper.policy();
        int hours = appealDays == null ? policy.durationHours() : appealDays * 24;
        var now = clock.now();
        var deadline = now.plusHours(hours);
        if (deadline.getYear() >= 9999) throw ApiException.invalid("appealPeriodDays", "公示截止时间超出有效范围");
        if (mapper.publish(posting.id(), appealDays == null ? policy.id() : null, hours,
                actor.accountId(), now, deadline) != 1) throw ApiException.conflict("公示状态已变化");
        var student = mapper.student(bill.studentId());
        if (student != null) notices.send(student.userId(), "settlement-publish:" + posting.id(), "SETTLEMENT_PUBLISHED",
                "结算已公示", "请在个人公示期内核对结算明细", "SETTLEMENT", bill.id());
        audit.success(actor, "SETTLEMENT_PUBLISH", "SETTLEMENT", bill.id());
        return publication(required(mapper.posting(posting.id())), bill);
    }

    public List<SettlementDto.Batch<SettlementDto.Finalized>> finalize(SessionPrincipal actor, String month,
                                                                       SettlementDto.Finalize input) {
        scope(actor, "CENTER");
        var period = BusinessRulesService.parseMonth(month);
        distinct(input.targets().stream().map(SettlementDto.Target::id).toList(), "targets");
        var results = new ArrayList<SettlementDto.Batch<SettlementDto.Finalized>>();
        for (var item : input.targets()) {
            results.add(one(item.id(), () -> {
                var posting = target(item);
                return gated(posting.id(), () -> write.execute(status -> finalizeOne(actor, period, posting)));
            }));
        }
        return results;
    }

    private SettlementDto.Finalized finalizeOne(SessionPrincipal actor, YearMonth period, Posting initial) {
        var bill = findBill(initial.billId(), CENTER);
        verifyMonth(bill, period);
        lockMonth(bill.studentId(), period);
        var posting = lockPosting(initial.id());
        if (!"FINALIZED".equals(posting.status())) {
            var now = clock.now();
            if (!"PUBLISHED".equals(posting.status()) || now.isBefore(posting.appealDeadlineAt())
                    || mapper.pendingAppeals(posting.id()) != 0)
                throw ApiException.conflict("公示期尚未结束或仍有待裁定申诉");
            if (mapper.finalize(posting.id(), actor.accountId(), now) != 1) throw ApiException.conflict("定稿状态已变化");
            audit.success(actor, "SETTLEMENT_FINALIZE", "SETTLEMENT", bill.id());
            posting = required(mapper.posting(posting.id()));
        }
        return new SettlementDto.Finalized(externalKind(posting), targetId(posting, bill), posting.status(),
                WireValues.responseTime(posting.finalizedAt()));
    }

    public SettlementDto.Appeal submitAppeal(SessionPrincipal actor, SettlementDto.SubmitAppeal input) {
        var received = clock.now();
        var scope = scope(actor, "STUDENT");
        long postingId = WireValues.id(input.publicationId());
        long itemId = WireValues.id(input.lineId());
        return gated(postingId, () -> write.execute(status -> {
            var prior = required(mapper.posting(postingId));
            var bill = findBill(prior.billId(), scope);
            lockMonth(bill.studentId(), YearMonth.from(bill.workMonth()));
            var posting = lockPosting(postingId);
            var item = required(mapper.item(itemId, postingId));
            if (!"PUBLISHED".equals(posting.status()) || received.isBefore(posting.publishedAt()))
                throw ApiException.conflict("该明细当前不可申诉");
            if (!received.isBefore(posting.appealDeadlineAt())) throw ApplicationService.deadline("个人申诉期限已结束");
            try {
                mapper.submitAppeal(item.id(), scope.student(), input.reason().strip(), received);
            } catch (DuplicateKeyException duplicate) {
                throw ApiException.duplicate("该结算明细已有处理中申诉");
            }
            long appeal = mapper.generated();
            for (long recipient : recruitment.activeUnitMembers(item.unitId()))
                notices.send(recipient, "appeal:" + appeal, "APPEAL_UNIT_REVIEW", "结算申诉待核实",
                        "本单位有新的结算申诉", "APPEAL", appeal);
            audit.success(actor, "SETTLEMENT_APPEAL_SUBMIT", "APPEAL", appeal);
            return appealView(findAppeal(appeal, scope));
        }));
    }

    @Transactional(readOnly=true)
    public PageResponse<SettlementDto.Appeal> appeals(SessionPrincipal actor, SettlementQuery query) {
        var scope = scope(actor, null);
        LocalDate month = month(query.getMonth(), false);
        Long statement = optionalId(query.getStatementId());
        String status = text(query.getStatus());
        var items = mapper.appeals(scope.student(), scope.unit(), month, status, statement, query.getPageSize(), query.offset())
                .stream().map(this::appealView).toList();
        return new PageResponse<>(items, query.getPage(), query.getPageSize(),
                mapper.countAppeals(scope.student(), scope.unit(), month, status, statement));
    }

    @Transactional(readOnly=true)
    public SettlementDto.Appeal appeal(SessionPrincipal actor, String id) {
        return appealView(findAppeal(WireValues.id(id), scope(actor, null)));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public SettlementDto.Appeal unitReview(SessionPrincipal actor, String id, SettlementDto.UnitReview input) {
        var scope = scope(actor, "EMPLOYER");
        var row = lockAppeal(WireValues.id(id), scope);
        if (mapper.unitReview(row.id(), actor.accountId(), clock.now(), input.opinion().strip()) != 1)
            throw ApiException.conflict("该申诉已提交单位核实意见");
        audit.success(actor, "SETTLEMENT_APPEAL_UNIT_REVIEW", "APPEAL", row.id());
        return appealView(findAppeal(row.id(), scope));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public SettlementDto.Appeal decide(SessionPrincipal actor, String id, SettlementDto.Decide input) {
        scope(actor, "CENTER");
        var row = lockAppeal(WireValues.id(id), CENTER);
        if (!"PENDING_CENTER".equals(row.status())) throw ApiException.conflict("申诉须先由本单位核实");
        var now = clock.now();
        String reason = input.reason().strip();
        if ("ADJUST".equals(input.decision())) createAdjustment(actor, row, input, now);
        else if (input.workHourRevisionIds() != null && !input.workHourRevisionIds().isEmpty())
            throw ApiException.invalid("workHourRevisionIds", "维持原结算时无需提交调整版本");
        if (mapper.decideAppeal(row.id(), actor.accountId(), now, input.decision(), reason) != 1)
            throw ApiException.conflict("申诉状态已变化");
        var student = mapper.student(row.studentId());
        if (student != null) notices.send(student.userId(), "appeal-decision:" + row.id(), "APPEAL_RESULT",
                "结算申诉已裁定", "可查看中心的裁定理由和调整明细", "APPEAL", row.id());
        audit.success(actor, "SETTLEMENT_APPEAL_DECIDE", "APPEAL", row.id());
        return appealView(findAppeal(row.id(), CENTER));
    }

    private void createAdjustment(SessionPrincipal actor, Appeal appeal, SettlementDto.Decide input, LocalDateTime now) {
        var selected = input.workHourRevisionIds();
        if (selected == null || selected.isEmpty()) throw ApiException.invalid("workHourRevisionIds", "请选择核定的工时版本");
        var bill = findBill(appeal.billId(), CENTER);
        var item = required(mapper.item(appeal.itemId(), appeal.postingId()));
        var sources = calculator.additional(bill, ids(selected, "workHourRevisionIds"), false);
        for (var source : sources) {
            var assignment = source.assignment();
            if (assignment.unitId() != item.unitId() || assignment.postId() != item.postId()
                    || assignment.hourlyRate().compareTo(item.hourlyRate()) != 0) throw ApiException.notFound();
        }
        long minutes = sources.stream().mapToLong(SettlementCalculator.Source::minutes).sum();
        var subsidies = calculator.subsidies(bill, sources, false);
        var subsidyDelta = subsidies.stream().map(SettlementCalculator.Subsidy::amount).reduce(ZERO, BigDecimal::add);
        var wageDelta = calculator.adjustmentWages(bill, item, minutes);
        var before = effectiveLine(item);
        long updatedMinutes = before.payableMinutes() + minutes;
        var wages = new BigDecimal(before.wages()).add(wageDelta);
        var subsidy = new BigDecimal(before.subsidyAmount()).add(subsidyDelta);
        if (updatedMinutes < 0 || wages.add(subsidy).signum() < 0)
            throw ApiException.conflict("调整后明细金额不得低于零");
        var after = line(item, updatedMinutes, wages, subsidy);
        mapper.adjust(appeal.id(), encode(before), encode(after), wageDelta.add(subsidyDelta),
                input.reason().strip(), actor.accountId(), now);
        long adjustment = mapper.generated();
        calculator.addSources(item.id(), adjustment, sources, subsidies);
    }

    @Transactional
    public byte[] export(SessionPrincipal actor, String month, String unitId) {
        var scope = scope(actor, null);
        if (scope.student() != null) throw ApiException.forbidden();
        LocalDate period = BusinessRulesService.parseMonth(month).atDay(1);
        Long unit = scope.unit() == null ? optionalId(unitId) : scope.unit();
        if (scope.unit() != null && unitId != null && !scope.unit().equals(WireValues.id(unitId))) throw ApiException.notFound();
        var rows = new ArrayList<List<String>>();
        rows.add(List.of("月份", "学生", "学号", "单位", "岗位", "计薪分钟", "时薪（元）", "工时酬金（元）", "补贴（元）", "合计（元）"));
        for (var bill : mapper.exportBills(period, unit)) {
            for (var posting : mapper.postings(bill.id())) {
                if (!"FINALIZED".equals(posting.status())) continue;
                for (var item : mapper.items(posting.id(), unit)) {
                    var line = effectiveLine(item);
                    rows.add(List.of(month, bill.studentName(), scope.unit() == null ? bill.studentNo() : maskedNo(bill.studentNo()),
                            item.unitName(), line.postTitle(), Long.toString(line.payableMinutes()), line.hourlyRate(),
                            line.wages(), line.subsidyAmount(), line.amount()));
                }
            }
        }
        byte[] workbook = XlsxWorkbook.build("定稿清单", rows);
        audit.success(actor, "SETTLEMENT_EXPORT", "SETTLEMENT", null);
        return workbook;
    }

    private SettlementDto.Statement view(Bill bill, Scope scope) {
        var postings = mapper.postings(bill.id());
        var original = postings.getFirst();
        List<SettlementDto.Line> originalLines = visible(original, scope) ? lines(original, scope) : List.of();
        var combined = new ArrayList<>(originalLines);
        var supplements = new ArrayList<SettlementDto.Supplement>();
        var adjustments = new ArrayList<SettlementDto.Adjustment>();
        for (var posting : postings) {
            if (!visible(posting, scope)) continue;
            if ("SUPPLEMENT".equals(posting.kind())) {
                var lines = lines(posting, scope);
                if (scope.published() && lines.isEmpty()) continue;
                combined.addAll(lines);
                supplements.add(supplementView(posting, bill, lines));
            }
            for (var item : mapper.items(posting.id(), scope.unit()))
                mapper.itemAdjustments(item.id()).forEach(row -> adjustments.add(adjustmentView(row)));
        }
        var publication = scope.unit() != null && originalLines.isEmpty() ? null : publication(original, bill);
        return new SettlementDto.Statement(Long.toString(bill.id()), Long.toString(bill.studentId()),
                YearMonth.from(bill.workMonth()).toString(), original.status(), originalLines, totals(combined),
                publication, supplements, adjustments,
                scope.unit() != null && originalLines.isEmpty() ? null : WireValues.responseTime(original.finalizedAt()));
    }

    private static SettlementDto.Supplement supplementView(Posting row, Bill bill, List<SettlementDto.Line> lines) {
        return new SettlementDto.Supplement(Long.toString(row.id()), Long.toString(bill.id()), row.status(),
                row.supplementReason(), lines, totals(lines), publication(row, bill), WireValues.responseTime(row.finalizedAt()));
    }

    private List<SettlementDto.Line> lines(Posting posting, Scope scope) {
        return mapper.items(posting.id(), scope.unit()).stream().map(this::effectiveLine).toList();
    }

    private SettlementDto.Line effectiveLine(Item row) {
        var adjustments = mapper.itemAdjustments(row.id());
        return adjustments.isEmpty() ? line(row, row.payableMinutes(), row.wageAmount(), row.subsidyAmount())
                : decode(adjustments.getLast().afterJson());
    }

    private static SettlementDto.Line line(Item item, long minutes, BigDecimal wages, BigDecimal subsidy) {
        return new SettlementDto.Line(Long.toString(item.id()), Long.toString(item.unitId()), Long.toString(item.postId()),
                item.postTitle(), item.hourlyRate().toPlainString(), minutes, wages.toPlainString(),
                subsidy.toPlainString(), wages.add(subsidy).toPlainString());
    }

    private static SettlementDto.Totals totals(List<SettlementDto.Line> lines) {
        long minutes = lines.stream().mapToLong(SettlementDto.Line::payableMinutes).sum();
        BigDecimal wage = lines.stream().map(line -> new BigDecimal(line.wages())).reduce(ZERO, BigDecimal::add);
        BigDecimal subsidy = lines.stream().map(line -> new BigDecimal(line.subsidyAmount())).reduce(ZERO, BigDecimal::add);
        return new SettlementDto.Totals(minutes, wage.toPlainString(), subsidy.toPlainString(), wage.add(subsidy).toPlainString());
    }

    private SettlementDto.Appeal appealView(Appeal row) {
        var adjustment = mapper.adjustment(row.id());
        return new SettlementDto.Appeal(Long.toString(row.id()), Long.toString(row.billId()),
                Long.toString(row.postingId()), Long.toString(row.itemId()), Long.toString(row.unitId()),
                row.requestReason(), row.status(), WireValues.responseTime(row.submittedAt()), row.unitReviewNote(),
                WireValues.responseTime(row.unitReviewedAt()), row.decisionCode(), row.decisionNote(),
                WireValues.responseTime(row.decidedAt()), adjustment == null ? null : adjustmentView(adjustment));
    }

    private SettlementDto.Adjustment adjustmentView(Adjustment row) {
        return new SettlementDto.Adjustment(Long.toString(row.id()), Long.toString(row.appealId()),
                Long.toString(row.itemId()), row.decisionReason(), Long.toString(row.decidedById()),
                WireValues.responseTime(row.decidedAt()), row.deltaAmount().toPlainString(),
                decode(row.beforeJson()), decode(row.afterJson()));
    }

    private Appeal lockAppeal(long id, Scope scope) {
        var initial = findAppeal(id, scope);
        var bill = findBill(initial.billId(), scope);
        lockMonth(bill.studentId(), YearMonth.from(bill.workMonth()));
        if (!"PUBLISHED".equals(lockPosting(initial.postingId()).status())) throw ApiException.conflict("该公示记录已定稿");
        return findAppeal(id, scope);
    }

    private Appeal findAppeal(long id, Scope scope) {
        return required(mapper.appeal(id, scope.student(), scope.unit(), null, null, null));
    }

    private Bill findBill(long id, Scope scope) {
        return required(mapper.bill(id, scope.student(), scope.unit(), scope.published()));
    }

    private Posting target(SettlementDto.Target input) {
        long id = WireValues.id(input.id());
        var value = "STATEMENT".equals(input.kind()) ? mapper.original(id) : mapper.posting(id);
        if (value == null || !input.kind().equals(externalKind(value))) throw ApiException.notFound();
        return value;
    }

    private Posting lockPosting(long id) {
        required(mapper.lockPosting(id));
        return required(mapper.posting(id));
    }

    private void lockMonth(long student, YearMonth period) {
        required(placement.lockStudent(student));
        months.lock(student, List.of(period));
    }

    private static boolean visible(Posting row, Scope scope) {
        return !scope.published() || !"DRAFT".equals(row.status());
    }

    private static String externalKind(Posting posting) { return "ORIGINAL".equals(posting.kind()) ? "STATEMENT" : "SUPPLEMENT"; }
    private static String targetId(Posting posting, Bill bill) {
        return Long.toString("ORIGINAL".equals(posting.kind()) ? bill.id() : posting.id());
    }
    private static SettlementDto.Publication publication(Posting posting, Bill bill) {
        return posting.publishedAt() == null ? null : new SettlementDto.Publication(Long.toString(posting.id()),
                externalKind(posting), targetId(posting, bill), WireValues.responseTime(posting.publishedAt()),
                WireValues.responseTime(posting.appealDeadlineAt()));
    }

    private static void verifyMonth(Bill bill, YearMonth month) {
        if (!bill.workMonth().equals(month.atDay(1))) throw ApiException.notFound();
    }

    private Scope scope(SessionPrincipal actor, String requestedRole) {
        String role = requestedRole;
        if (role == null) role = actor.roles().contains("CENTER") ? "CENTER" : actor.roles().contains("EMPLOYER") ? "EMPLOYER" : "STUDENT";
        return switch (role) {
            case "STUDENT" -> new Scope(access.student(actor, "student.settlement"), null, true);
            case "EMPLOYER" -> new Scope(null, RecruitmentAccess.employer(actor, "employer.settlement"), true);
            case "CENTER" -> {
                RecruitmentAccess.center(actor, "center.settlement");
                yield CENTER;
            }
            default -> throw ApiException.forbidden();
        };
    }

    private <T> T gated(long postId, Supplier<T> action) {
        var gate = postingGates[Math.floorMod(postId, postingGates.length)];
        gate.lock();
        try { return action.get(); }
        finally { gate.unlock(); }
    }

    private <T> List<SettlementDto.Batch<T>> batch(List<String> keys, Function<String,T> action) {
        return keys.stream().map(key -> one(key, () -> action.apply(key))).toList();
    }

    private <T> SettlementDto.Batch<T> one(String key, Supplier<T> action) {
        try {
            return new SettlementDto.Batch<>(key, "OK", "成功", action.get());
        } catch (ApiException error) {
            return new SettlementDto.Batch<>(key, error.code(), error.getMessage(), error.data());
        }
    }

    private String encode(SettlementDto.Line line) {
        try { return json.writeValueAsString(line); }
        catch (JsonProcessingException failure) { throw new IllegalStateException("无法保存结算快照", failure); }
    }

    private SettlementDto.Line decode(String data) {
        try { return json.readValue(data, SettlementDto.Line.class); }
        catch (JsonProcessingException failure) { throw new IllegalStateException("无法读取结算快照", failure); }
    }

    private static List<Long> ids(List<String> values, String field) {
        distinct(values, field);
        return values.stream().map(WireValues::id).sorted().toList();
    }
    private static void distinct(List<String> values, String field) {
        if (values.stream().distinct().count() != values.size()) throw ApiException.invalid(field, "编号不能重复");
    }
    private static Long optionalId(String value) { return value == null ? null : WireValues.id(value); }
    private static String text(String value) { return value == null || value.isBlank() ? null : value.strip(); }
    private static LocalDate month(String value, boolean required) {
        return value == null && !required ? null : BusinessRulesService.parseMonth(value).atDay(1);
    }
    private static String maskedNo(String value) { return value.length() <= 4 ? "****" : "****" + value.substring(value.length() - 4); }
    private static <T> T required(T value) {
        if (value == null) throw ApiException.notFound();
        return value;
    }

    private record Scope(Long student, Long unit, boolean published) {}
}
