package com.xiaofengzhuxue.workhour.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.BatchItem;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.common.web.BusinessTime;
import com.xiaofengzhuxue.common.web.BusinessTime.Interval;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.recruitment.mapper.PlacementMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import com.xiaofengzhuxue.recruitment.service.JobPostService;
import com.xiaofengzhuxue.recruitment.service.RecruitmentAccess;
import com.xiaofengzhuxue.rules.service.BusinessRulesService;
import com.xiaofengzhuxue.workhour.dto.WorkDto;
import com.xiaofengzhuxue.workhour.dto.WorkQuery;
import com.xiaofengzhuxue.workhour.entity.MonthRow;
import com.xiaofengzhuxue.workhour.entity.WorkRows.*;
import com.xiaofengzhuxue.workhour.mapper.InShiftWorkMapper;
import com.xiaofengzhuxue.workhour.mapper.WorkMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WorkHourService {
    private static final String STUDENT = "PENDING_STUDENT";
    private static final String UNIT = "PENDING_UNIT";
    private static final String CENTER = "PENDING_CENTER";
    private static final String LOCKED = "LOCKED";

    private final WorkMapper work;
    private final InShiftWorkMapper generator;
    private final StudentMonthLock months;
    private final OvertimeService overtime;
    private final PlacementMapper placement;
    private final RecruitmentAccess access;
    private final RecruitmentMapper recruitment;
    private final JobPostService posts;
    private final OperationAudit audit;
    private final NoticeMapper notices;
    private final ObjectMapper json;
    private final TransactionTemplate write;

    public WorkHourService(WorkMapper work, InShiftWorkMapper generator, StudentMonthLock months,
                           OvertimeService overtime, PlacementMapper placement, RecruitmentAccess access,
                           RecruitmentMapper recruitment, JobPostService posts, OperationAudit audit,
                           NoticeMapper notices, ObjectMapper json, PlatformTransactionManager transactions) {
        this.work = work;
        this.generator = generator;
        this.months = months;
        this.overtime = overtime;
        this.placement = placement;
        this.access = access;
        this.recruitment = recruitment;
        this.posts = posts;
        this.audit = audit;
        this.notices = notices;
        this.json = json;
        this.write = new TransactionTemplate(transactions);
        write.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        write.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public WorkDto.ConfirmedSummary confirmedSummary(SessionPrincipal actor, String month) {
        long student = access.student(actor, "student.work-hours");
        LocalDate day = parseMonth(month);
        if (day == null) day = BusinessTime.month(posts.now()).atDay(1);
        return new WorkDto.ConfirmedSummary(YearMonth.from(day).toString(), work.confirmedMinutes(student, day));
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkDto.WorkHours> list(SessionPrincipal actor, WorkQuery query, String role) {
        Scope scope = scope(actor, role);
        Long unit = "CENTER".equals(role) ? optionalId(query.getUnitId()) : scope.unit();
        Long shift = optionalId(query.getShiftId());
        LocalDate month = parseMonth(query.getMonth());
        String status = text(query.getStatus());
        var items = work.list(scope.student(), unit, shift, month, status, query.getPageSize(), query.offset())
                .stream().map(this::view).toList();
        return new PageResponse<>(items, query.getPage(), query.getPageSize(), work.count(scope.student(), unit, shift, month, status));
    }

    @Transactional(readOnly = true)
    public WorkDto.WorkHours detail(SessionPrincipal actor, String id, String revision) {
        return view(find(scope(actor, null), WireValues.id(id), optionalId(revision)));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WorkDto.Extra addExtra(SessionPrincipal actor, String id, WorkDto.ExtraRequest input) {
        Scope scope = scope(actor, "STUDENT");
        var initial = find(scope, WireValues.id(id), null);
        var interval = WorkIntervals.read(new WorkDto.Interval(input.startAt(), input.endAt()));
        if (interval.endAt().isAfter(posts.now())) throw ApiException.invalid("endAt", "请填写已经发生的额外工时时段");
        var allMonths = new TreeSet<>(BusinessTime.months(interval.startAt(), interval.endAt()));
        allMonths.add(YearMonth.from(initial.workMonth()));
        placement.lockStudent(initial.studentId());
        months.lock(initial.studentId(), allMonths);
        var source = find(scope, initial.id(), null);
        assertStatus(source, STUDENT);
        work.addExtra(source.assignmentId(), actor.accountId(), interval.startAt(), interval.endAt(), input.reason().strip());
        long extra = work.generated();
        for (var month : BusinessTime.months(interval.startAt(), interval.endAt())) {
            var current = work.forAssignment(source.assignmentId(), month.atDay(1));
            if (current == null) {
                generator.work(source.assignmentId(), source.studentId(), source.unitId(), month.atDay(1));
                long workId = generator.generated();
                generator.initialize(workId, source.verifiedInAt(), source.verifiedOutAt(), 0, posts.now());
                current = work.forAssignment(source.assignmentId(), month.atDay(1));
            }
            assertStatus(current, STUDENT);
            work.lock(current.revisionId());
            var part = WorkIntervals.clip(interval, BusinessTime.beginning(month), BusinessTime.beginning(month.plusMonths(1)));
            work.addExtraSegment(extra, current.revisionId(), part.startAt(), part.endAt(), WorkIntervals.minutes(List.of(part)));
            updateRequested(current);
        }
        audit.success(actor, "EXTRA_WORK_REQUEST", "WORK_HOURS", source.id());
        return new WorkDto.Extra(Long.toString(extra), WireValues.responseTime(interval.startAt()),
                WireValues.responseTime(interval.endAt()), input.reason().strip(), null, null, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WorkDto.WorkHours confirm(SessionPrincipal actor, String id) {
        Scope scope = scope(actor, "STUDENT");
        Work row = lock(scope, id).work();
        if (UNIT.equals(row.status())) return view(row);
        assertStatus(row, STUDENT);
        int confirmed = row.baseMinutes() + row.requestedExtraMinutes();
        transition(row, UNIT, confirmed, null, 0, row.baseMinutes());
        event(row, actor, "STUDENT_CONFIRM", "CONFIRMED", null);
        notifyUnit(row, "work-audit", "WORK_HOURS_AUDIT", "工时待审核", "学生已确认工时，可在单位后台审核");
        return view(find(scope, row.id(), null));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WorkDto.Dispute dispute(SessionPrincipal actor, String id, WorkDto.Reason input) {
        Scope scope = scope(actor, "STUDENT");
        var row = lock(scope, id).work();
        assertStatus(row, STUDENT);
        work.dispute(row.revisionId(), row.studentId(), input.reason().strip(), posts.now());
        transition(row, "DISPUTED", null, null, 0, row.baseMinutes());
        event(row, actor, "WORK_DISPUTE", "OPEN", input.reason().strip());
        notifyUnit(row, "work-dispute:" + work.latestDispute(row.revisionId()).id(), "WORK_HOURS_DISPUTE",
                "工时异议待处理", "学生对本班工时提出异议");
        return disputeView(work.latestDispute(row.revisionId()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WorkDto.WorkHours resolve(SessionPrincipal actor, String id, String disputeId, WorkDto.Resolve input) {
        Scope scope = scope(actor, "EMPLOYER");
        var row = lock(scope, id).work();
        assertStatus(row, "DISPUTED");
        long dispute = WireValues.id(disputeId);
        if (work.resolve(dispute, row.revisionId(), actor.accountId(), posts.now(), input.opinion().strip()) != 1)
            throw ApiException.notFound();
        int base = row.baseMinutes();
        if (input.correctedIntervals() != null) {
            var corrected = baseIntervals(row, input.correctedIntervals());
            work.clearBase(row.revisionId());
            corrected.forEach(item -> generator.segment(row.revisionId(), item.startAt(), item.endAt(), "OBJECTION", dispute));
            base = WorkIntervals.minutes(corrected);
        }
        transition(row, STUDENT, null, null, 0, base);
        updateRequested(find(scope, row.id(), null));
        event(row, actor, "WORK_DISPUTE_RESOLVE", "RESOLVED", input.opinion().strip());
        notices.send(row.userId(), "work-dispute-resolved:" + dispute, "WORK_HOURS_CONFIRM", "工时异议已处理",
                "可查看核实意见并重新确认工时", "WORK_HOURS", row.id());
        return view(find(scope, row.id(), null));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WorkDto.WorkHours audit(SessionPrincipal actor, String id, WorkDto.UnitAudit input) {
        Scope scope = scope(actor, "EMPLOYER");
        var row = lock(scope, id).work();
        assertStatus(row, UNIT);
        int extras = reviewExtras(row, actor, input.extraReviews(), "UNIT");
        transition(row, CENTER, row.studentConfirmedMinutes(), row.baseMinutes() + extras, extras, row.baseMinutes());
        event(row, actor, "UNIT_AUDIT", "SUBMITTED", text(input.opinion()));
        return view(find(scope, row.id(), null));
    }

    public List<BatchItem<WorkDto.WorkHours>> centerReview(SessionPrincipal actor, WorkDto.CenterBatch input) {
        scope(actor, "CENTER");
        var date = BusinessRulesService.parseMonth(input.month()).atDay(1);
        Long unit = WireValues.id(input.unitId());
        var items = new ArrayList<BatchItem<WorkDto.WorkHours>>();
        if (input.items().stream().map(WorkDto.CenterItem::workHoursId).distinct().count() != input.items().size())
            throw ApiException.invalid("items", "工时编号不能重复");
        Scope reviewScope = new Scope(null, unit);
        for (var item : input.items()) {
            try {
                var result = write.execute(status -> centerReviewOne(actor, reviewScope, date, item));
                items.add(BatchItem.success(item.workHoursId(), result));
            } catch (ApiException error) {
                items.add(BatchItem.failure(item.workHoursId(), error));
            }
        }
        return items;
    }

    private WorkDto.WorkHours centerReviewOne(SessionPrincipal actor, Scope scope, LocalDate date, WorkDto.CenterItem item) {
        var locked = lock(scope, item.workHoursId());
        var row = locked.work();
        if (!date.equals(row.workMonth())) throw ApiException.notFound();
        boolean lock = "LOCK".equals(item.decision());
        if (lock && (LOCKED.equals(row.status()) || "OVERTIME_PENDING".equals(row.status()))) return view(row);
        assertStatus(row, CENTER);
        String reason = text(item.reason());
        if (!lock) {
            if (reason == null) throw ApiException.invalid("reason", "请填写退回原因");
            transition(row, UNIT, row.studentConfirmedMinutes(), null, 0, row.baseMinutes());
            event(row, actor, "CENTER_REVIEW", "RETURNED", reason);
            notifyUnit(row, "work-return", "WORK_HOURS_AUDIT", "工时已退回", "请查看中心复核意见");
        } else {
            int extras = reviewExtras(row, actor, item.extraReviews(), "CENTER");
            transition(row, CENTER, row.studentConfirmedMinutes(), row.unitAuditedMinutes(), extras, row.baseMinutes());
            row = find(scope, row.id(), null);
            if (!overtime.deferIfOverLimit(row, locked.month(), actor)) {
                if (work.finalizeRevision(row.revisionId(), CENTER, row.actualMinutes(), "NORMAL", actor.accountId(), posts.now()) != 1)
                    throw ApiException.conflict("工时版本已变化");
            }
            var updated = find(scope, row.id(), null);
            event(updated, actor, "CENTER_REVIEW", updated.status(), reason);
        }
        return view(find(scope, row.id(), null));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public WorkDto.WorkHours correct(SessionPrincipal actor, String id, WorkDto.Correction input) {
        Scope scope = scope(actor, "CENTER");
        var prior = lock(scope, id).work();
        assertStatus(prior, LOCKED);
        var intervals = baseIntervals(prior, input.correctedIntervals());
        LocalDateTime earliest = intervals.getFirst().startAt();
        LocalDateTime latest = intervals.getLast().endAt();
        work.correction(prior.id(), prior.revisionNo() + 1, earliest, latest, WorkIntervals.minutes(intervals));
        long revision = work.generated();
        intervals.forEach(item -> generator.segment(revision, item.startAt(), item.endAt(), "CORRECTION", null));
        work.copyExtraSegments(prior.revisionId(), revision);
        var updated = find(scope, prior.id(), null);
        updateRequested(updated);
        event(updated, actor, "WORK_CORRECTION", STUDENT, input.reason().strip());
        notices.send(prior.userId(), "work-correction:" + revision, "WORK_HOURS_CONFIRM", "工时修正版待确认",
                "中心新增了工时修正版，请确认", "WORK_HOURS", prior.id());
        return view(find(scope, prior.id(), null));
    }

    private Locked lock(Scope scope, String raw) {
        var initial = find(scope, WireValues.id(raw), null);
        placement.lockStudent(initial.studentId());
        var month = YearMonth.from(initial.workMonth());
        MonthRow record = months.lock(initial.studentId(), List.of(month)).get(month);
        var current = find(scope, initial.id(), null);
        work.lock(current.revisionId());
        return new Locked(current, record);
    }

    private void updateRequested(Work row) {
        var range = YearMonth.from(row.workMonth());
        var entries = work.extras(row.revisionId()).stream()
                .map(item -> WorkIntervals.clip(new Interval(item.startAt(), item.endAt()),
                        BusinessTime.beginning(range), BusinessTime.beginning(range.plusMonths(1)))).toList();
        work.requested(row.revisionId(), WorkIntervals.extraMinutes(entries, work.base(row.revisionId())));
    }

    private int reviewExtras(Work row, SessionPrincipal actor, List<WorkDto.ExtraReview> input, String stage) {
        var requested = work.extras(row.revisionId());
        Map<Long, WorkDto.ExtraReview> byId = new HashMap<>();
        for (var review : input) {
            if (byId.put(WireValues.id(review.extraId()), review) != null)
                throw ApiException.invalid("extraReviews", "额外工时编号不能重复");
        }
        if (byId.size() != requested.size() || requested.stream().anyMatch(item -> !byId.containsKey(item.id())))
            throw ApiException.invalid("extraReviews", "请逐项核实本记录的额外工时");
        var month = YearMonth.from(row.workMonth());
        var from = BusinessTime.beginning(month);
        var to = BusinessTime.beginning(month.plusMonths(1));
        var accepted = new ArrayList<Interval>();
        for (var extra : requested) {
            var decision = byId.get(extra.id());
            String reason = text(decision.reason());
            var approved = new ArrayList<Interval>();
            if ("REJECT".equals(decision.decision())) {
                if (reason == null) throw ApiException.invalid("extraReviews.reason", "驳回额外工时须填写理由");
            } else {
                if (decision.approvedIntervals() == null || decision.approvedIntervals().isEmpty())
                    throw ApiException.invalid("extraReviews.approvedIntervals", "请填写核定的实际时段");
                for (var interval : decision.approvedIntervals()) {
                    var entry = WorkIntervals.read(interval);
                    if (entry.startAt().isBefore(extra.startAt()) || entry.endAt().isAfter(extra.endAt()))
                        throw ApiException.invalid("extraReviews.approvedIntervals", "核定时段超出原申报");
                    var clipped = WorkIntervals.clip(entry, from, to);
                    if (clipped != null) approved.add(clipped);
                }
            }
            accepted.addAll(approved);
            work.addExtraReview(extra.id(), row.revisionId(), actor.accountId(), stage, decision.decision(), posts.now(),
                    reason, serialize(WorkIntervals.response(WorkIntervals.merge(approved))));
        }
        return WorkIntervals.extraMinutes(accepted, work.base(row.revisionId()));
    }

    private static List<Interval> baseIntervals(Work row, List<WorkDto.Interval> values) {
        var month = YearMonth.from(row.workMonth());
        var from = BusinessTime.beginning(month);
        var to = BusinessTime.beginning(month.plusMonths(1));
        return WorkIntervals.merge(values.stream().map(value -> {
            var interval = WorkIntervals.read(value);
            if (interval.startAt().isBefore(from) || interval.endAt().isAfter(to)
                    || interval.startAt().isBefore(row.startAt()) || interval.endAt().isAfter(row.endAt()))
                throw ApiException.invalid("correctedIntervals", "修正班内时段须在排班及当前月份范围内");
            return interval;
        }).toList());
    }

    private void transition(Work row, String next, Integer student, Integer unit, int extras, int base) {
        if (work.transition(row.revisionId(), row.status(), next, student, unit, extras, base, base + extras) != 1)
            throw ApiException.conflict("工时状态已变化");
    }

    private WorkDto.WorkHours view(Work row) {
        var extras = work.extras(row.revisionId()).stream().map(extra -> {
            var unit = work.extraReview(row.revisionId(), extra.id(), "UNIT");
            var center = work.extraReview(row.revisionId(), extra.id(), "CENTER");
            var selected = center == null ? unit : center;
            return new WorkDto.Extra(Long.toString(extra.id()), WireValues.responseTime(extra.startAt()),
                    WireValues.responseTime(extra.endAt()), extra.reason(), unit == null ? null : unit.resultCode(),
                    center == null ? null : center.resultCode(), selected == null ? null : deserialize(selected.reviewedIntervalsJson()));
        }).toList();
        var history = work.history(row.revisionId()).stream()
                .map(event -> new WorkDto.History(event.actionCode(), WireValues.responseTime(event.eventAt()),
                        Long.toString(event.actorUserId()), event.resultCode(), event.reviewNote())).toList();
        boolean done = LOCKED.equals(row.status()) || "OVERTIME_PENDING".equals(row.status());
        Integer confirmed = row.payableMinutes() != null ? row.payableMinutes() : row.unitAuditedMinutes() != null
                ? row.unitAuditedMinutes() : row.studentConfirmedMinutes();
        return new WorkDto.WorkHours(Long.toString(row.id()), Long.toString(row.revisionId()),
                Long.toString(row.assignmentId()), Long.toString(row.shiftId()), Long.toString(row.studentId()),
                Long.toString(row.unitId()), YearMonth.from(row.workMonth()).toString(), row.status(), row.baseMinutes(),
                done || CENTER.equals(row.status()) ? row.verifiedExtraMinutes() : row.requestedExtraMinutes(),
                confirmed == null ? 0 : confirmed, done ? row.actualMinutes() : null, row.payableMinutes(), row.lockType(),
                extras, disputeView(work.latestDispute(row.revisionId())), history);
    }

    private static WorkDto.Dispute disputeView(Dispute item) {
        return item == null ? null : new WorkDto.Dispute(Long.toString(item.id()), item.reason(),
                "PENDING".equals(item.status()) ? "OPEN" : item.status(), WireValues.responseTime(item.submittedAt()),
                item.handleNote(), WireValues.responseTime(item.handledAt()));
    }

    private Work find(Scope scope, long id, Long revision) {
        Work row = work.find(id, revision, scope.student(), scope.unit(), null, null, null);
        if (row == null) throw ApiException.notFound();
        return row;
    }

    private Scope scope(SessionPrincipal actor, String requestedRole) {
        String role = requestedRole;
        if (role == null) {
            role = actor.roles().contains("CENTER") ? "CENTER" : actor.roles().contains("EMPLOYER") ? "EMPLOYER" : "STUDENT";
        }
        return switch (role) {
            case "STUDENT" -> new Scope(access.student(actor, "student.work-hours"), null);
            case "EMPLOYER" -> new Scope(null, RecruitmentAccess.employer(actor, "employer.work-hours"));
            case "CENTER" -> {
                RecruitmentAccess.center(actor, "center.work-hours");
                yield new Scope(null, null);
            }
            default -> throw ApiException.forbidden();
        };
    }

    private void event(Work row, SessionPrincipal actor, String action, String result, String reason) {
        work.record(row.revisionId(), action, actor.accountId(), result, posts.now(), reason);
        audit.success(actor, action, "WORK_HOURS", row.id());
    }

    private void notifyUnit(Work row, String key, String type, String title, String body) {
        // The transaction's last audit ID distinguishes repeated review cycles.
        long event = work.generated();
        for (long recipient : recruitment.activeUnitMembers(row.unitId()))
            notices.send(recipient, key + ":" + row.revisionId() + ":" + event, type, title, body, "WORK_HOURS", row.id());
    }

    private String serialize(List<WorkDto.Interval> intervals) {
        try { return json.writeValueAsString(intervals); }
        catch (JsonProcessingException failure) { throw new IllegalStateException("核定时段无法保存", failure); }
    }

    private List<WorkDto.Interval> deserialize(String value) {
        if (value == null) return List.of();
        try {
            return json.readValue(value, new TypeReference<List<WorkDto.Interval>>() {}).stream()
                    .map(interval -> new WorkDto.Interval(WireValues.responseTime(WireValues.utc(interval.startAt())),
                            WireValues.responseTime(WireValues.utc(interval.endAt()))))
                    .toList();
        }
        catch (JsonProcessingException failure) { throw new IllegalStateException("核定时段无法读取", failure); }
    }

    private static void assertStatus(Work row, String status) {
        if (!status.equals(row.status())) throw ApiException.conflict("当前工时状态不支持该操作");
    }

    private static Long optionalId(String input) { return input == null ? null : WireValues.id(input); }
    private static LocalDate parseMonth(String value) {
        return value == null || value.isBlank() ? null : BusinessRulesService.parseMonth(value).atDay(1);
    }
    private static String text(String value) { return value == null || value.isBlank() ? null : value.strip(); }
    private record Scope(Long student, Long unit) {}
    private record Locked(Work work, MonthRow month) {}
}
