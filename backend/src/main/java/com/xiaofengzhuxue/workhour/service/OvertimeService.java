package com.xiaofengzhuxue.workhour.service;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.mapper.NoticeMapper;
import com.xiaofengzhuxue.recruitment.mapper.PlacementMapper;
import com.xiaofengzhuxue.recruitment.mapper.RecruitmentMapper;
import com.xiaofengzhuxue.recruitment.service.JobPostService;
import com.xiaofengzhuxue.recruitment.service.RecruitmentAccess;
import com.xiaofengzhuxue.rules.service.BusinessRulesService;
import com.xiaofengzhuxue.workhour.dto.OvertimeDto;
import com.xiaofengzhuxue.workhour.dto.WorkQuery;
import com.xiaofengzhuxue.workhour.entity.MonthRow;
import com.xiaofengzhuxue.workhour.entity.OvertimeRows.Case;
import com.xiaofengzhuxue.workhour.entity.OvertimeRows.Decision;
import com.xiaofengzhuxue.workhour.entity.WorkRows.Work;
import com.xiaofengzhuxue.workhour.mapper.OvertimeMapper;
import com.xiaofengzhuxue.workhour.mapper.WorkMapper;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OvertimeService {
    private final OvertimeMapper mapper;
    private final WorkMapper work;
    private final StudentMonthLock months;
    private final PlacementMapper placement;
    private final RecruitmentMapper recruitment;
    private final JobPostService posts;
    private final OperationAudit audit;
    private final NoticeMapper notices;

    public OvertimeService(OvertimeMapper mapper, WorkMapper work, StudentMonthLock months, PlacementMapper placement,
                           RecruitmentMapper recruitment, JobPostService posts, OperationAudit audit, NoticeMapper notices) {
        this.mapper = mapper;
        this.work = work;
        this.months = months;
        this.placement = placement;
        this.recruitment = recruitment;
        this.posts = posts;
        this.audit = audit;
        this.notices = notices;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean deferIfOverLimit(Work revision, MonthRow locked, SessionPrincipal actor) {
        var month = months.freezeLimit(locked);
        var all = work.studentMonth(revision.studentId(), revision.workMonth());
        long total = 0;
        for (var row : all) {
            if (row.revisionId() == revision.revisionId() || "LOCKED".equals(row.status())
                    || "OVERTIME_PENDING".equals(row.status())) {
                total += row.actualMinutes();
            } else {
                Work lockedVersion = work.latestLocked(row.id());
                if (lockedVersion != null) total += lockedVersion.actualMinutes();
            }
        }
        int round = mapper.latestRound(month.id());
        var existing = mapper.round(month.id(), round);
        boolean pending = existing.stream().anyMatch(item -> "PENDING".equals(item.status()));
        if (!pending && total <= month.limitMinutes()) return false;
        if (!pending) {
            round++;
            existing = List.of();
        }
        var affected = new LinkedHashMap<Long, Long>();
        affected.put(revision.unitId(), revision.id());
        var earlier = all.stream().filter(item -> "LOCKED".equals(item.status())
                && !work.alreadyPublished(item.revisionId())).toList();
        if (pending && existing.stream().anyMatch(item ->
                item.unitId() == revision.unitId() && "SUBMITTED".equals(item.status()))) {
            throw ApiException.conflict("该单位已提交本轮裁定，待本轮办结后复核此条工时");
        }
        if (!pending) {
            for (var row : earlier) {
                if (work.reopenForOvertime(row.revisionId()) != 1) throw ApiException.conflict("工时版本已变化");
                long next = work.generated();
                work.copyBase(row.revisionId(), next);
                work.copyExtraSegments(row.revisionId(), next);
                work.copyExtraReviews(row.revisionId(), next);
                work.record(next, "OVERTIME_REOPEN", actor.accountId(), "OVERTIME_PENDING", posts.now(),
                        "月度实绩超额，原核定版本已保留");
                affected.putIfAbsent(row.unitId(), row.id());
            }
        }
        for (var unit : affected.entrySet()) {
            if (existing.stream().noneMatch(item -> item.unitId() == unit.getKey())) {
                mapper.addCase(month.id(), unit.getKey(), round);
                long caseId = work.generated();
                for (long recipient : recruitment.activeUnitMembers(unit.getKey())) {
                    notices.send(recipient, "overtime:" + caseId, "OVERTIME", "待裁定计薪工时",
                            "本单位有学生月工时需要裁定", "WORK_HOURS", unit.getValue());
                }
            }
        }
        if (work.transition(revision.revisionId(), "PENDING_CENTER", "OVERTIME_PENDING",
                revision.studentConfirmedMinutes(), revision.unitAuditedMinutes(), revision.verifiedExtraMinutes(),
                revision.baseMinutes(), revision.actualMinutes()) != 1) throw ApiException.conflict("工时版本已变化");
        audit.success(actor, "OVERTIME_OPEN", "WORK_HOURS", revision.id());
        return true;
    }

    @Transactional(readOnly=true)
    public PageResponse<OvertimeDto.Case> list(SessionPrincipal actor, WorkQuery query, boolean center) {
        Long unit;
        if (center) {
            RecruitmentAccess.center(actor, "center.work-hours");
            unit = query.getUnitId() == null ? null : WireValues.id(query.getUnitId());
        } else {
            unit = RecruitmentAccess.employer(actor, "employer.work-hours");
        }
        var month = query.getMonth() == null ? null : BusinessRulesService.parseMonth(query.getMonth()).atDay(1);
        var rows = mapper.list(unit, month, query.getStatus(), query.getPageSize(), query.offset()).stream().map(this::view).toList();
        return new PageResponse<>(rows, query.getPage(), query.getPageSize(), mapper.count(unit, month, query.getStatus()));
    }

    @Transactional(readOnly=true)
    public OvertimeDto.Case detail(SessionPrincipal actor, String id) {
        long unit = RecruitmentAccess.employer(actor, "employer.work-hours");
        return view(required(mapper.find(WireValues.id(id), unit)));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public OvertimeDto.Case submit(SessionPrincipal actor, String key, OvertimeDto.Submit input) {
        long unit = RecruitmentAccess.employer(actor, "employer.work-hours");
        var initial = required(mapper.find(WireValues.id(key), unit));
        placement.lockStudent(initial.studentId());
        var period = YearMonth.from(initial.workMonth());
        var month = months.lock(initial.studentId(), List.of(period)).get(period);
        var current = required(mapper.find(initial.id(), unit));
        if ("SUBMITTED".equals(current.status())) return view(current);
        List<Work> units = pendingWork(current);
        if (units.isEmpty()) throw ApiException.conflict("当前没有待裁定工时");
        Map<Long, OvertimeDto.Input> inputs = new HashMap<>();
        for (var item : input.items()) {
            if (inputs.put(WireValues.id(item.workHoursId()), item) != null) throw ApiException.invalid("items", "工时编号不能重复");
        }
        if (inputs.size() != units.size() || units.stream().anyMatch(row -> !inputs.containsKey(row.id()))) {
            throw ApiException.invalid("items", "须提交本单位本轮全部待裁定工时");
        }
        var now = posts.now();
        for (var row : units) {
            work.lock(row.revisionId());
            var item = inputs.get(row.id());
            if (item.payableMinutes() > row.actualMinutes() || item.approvedOverLimitMinutes() > item.payableMinutes())
                throw ApiException.invalid("items", "计薪分钟不得超过核实实绩，超额批准分钟不得超过最终计薪分钟");
            String basis = item.basis() == null || item.basis().isBlank() ? null : item.basis().strip();
            if (item.approvedOverLimitMinutes() > 0 && basis == null)
                throw ApiException.invalid("items.basis", "批准超额计薪须填写制度依据");
            mapper.decide(current.id(), row.revisionId(), actor.accountId(), now, row.actualMinutes(),
                    item.payableMinutes(), item.approvedOverLimitMinutes(), basis);
        }
        if (mapper.submit(current.id(), unit, actor.accountId(), now) != 1) throw ApiException.conflict("裁定状态已变化");
        var cases = mapper.round(month.id(), current.roundNo());
        var decisions = cases.stream().flatMap(item -> mapper.decisions(item.id()).stream()).toList();
        assertAggregate(current, decisions);
        if (cases.stream().allMatch(item -> "SUBMITTED".equals(item.status()))) {
            for (var decision : decisions) {
                if (work.finalizeRevision(decision.workRevisionId(), "OVERTIME_PENDING", decision.finalPayableMinutes(),
                        "OVERTIME", actor.accountId(), now) != 1) throw ApiException.conflict("裁定关联工时已变化");
                work.record(decision.workRevisionId(), "OVERTIME_LOCK", actor.accountId(), "LOCKED", now, null);
            }
        }
        audit.success(actor, "OVERTIME_SUBMIT", "OVERTIME", current.id());
        return view(required(mapper.find(current.id(), unit)));
    }

    private void assertAggregate(Case current, List<Decision> decisions) {
        long paid = decisions.stream().mapToLong(Decision::finalPayableMinutes).sum();
        long approved = decisions.stream().mapToLong(Decision::approvedExcessMinutes).sum();
        for (var row : work.studentMonth(current.studentId(), current.workMonth())) {
            if (!"OVERTIME_PENDING".equals(row.status())) {
                var effective = "LOCKED".equals(row.status()) ? row : work.latestLocked(row.id());
                if (effective == null) continue;
                paid += effective.payableMinutes();
                Integer historical = mapper.approved(effective.revisionId());
                if (historical != null) approved += historical;
            }
        }
        if (paid > current.limitMinutes() + approved) throw ApiException.conflict("跨单位最终计薪分钟超过月上限和有据批准的超额分钟");
    }

    private List<Work> pendingWork(Case item) {
        return work.studentMonth(item.studentId(), item.workMonth()).stream()
                .filter(row -> item.unitId() == row.unitId() && "OVERTIME_PENDING".equals(row.status())).toList();
    }

    private OvertimeDto.Case view(Case row) {
        List<OvertimeDto.Item> items = "SUBMITTED".equals(row.status())
                ? mapper.decisions(row.id()).stream().map(item -> new OvertimeDto.Item(Long.toString(item.workHoursId()),
                        Long.toString(item.shiftId()), item.actualMinutes(), item.finalPayableMinutes(), item.approvedExcessMinutes(), item.policyNote())).toList()
                : pendingWork(row).stream().map(item -> new OvertimeDto.Item(Long.toString(item.id()),
                        Long.toString(item.shiftId()), item.actualMinutes(), null, null, null)).toList();
        return new OvertimeDto.Case(Long.toString(row.id()), Long.toString(row.studentId()), Long.toString(row.unitId()),
                YearMonth.from(row.workMonth()).toString(), row.limitMinutes(), row.status(), items,
                WireValues.responseTime(row.submittedAt()), row.submittedById() == null ? null : row.submittedById().toString());
    }

    private static Case required(Case value) {
        if (value == null) throw ApiException.notFound();
        return value;
    }
}
