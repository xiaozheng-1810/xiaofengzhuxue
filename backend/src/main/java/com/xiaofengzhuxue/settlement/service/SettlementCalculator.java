package com.xiaofengzhuxue.settlement.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.web.BusinessTime;
import com.xiaofengzhuxue.settlement.entity.SettlementRows.*;
import com.xiaofengzhuxue.settlement.mapper.SettlementMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

@Component
public class SettlementCalculator {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);
    private final SettlementMapper mapper;

    public SettlementCalculator(SettlementMapper mapper) {
        this.mapper = mapper;
    }

    public List<Source> eligible(long student, YearMonth period) {
        var reasons = new TreeSet<String>();
        var sources = new ArrayList<Source>();
        for (var assignment : mapper.eligibleAssignments(student, period.atDay(1), BusinessTime.beginning(period),
                BusinessTime.beginning(period.plusMonths(1)))) {
            if (!List.of("VERIFIED", "NO_SHOW").contains(assignment.attendanceStatus() == null ? "" : assignment.attendanceStatus())) {
                reasons.add("ATTENDANCE_PENDING");
                continue;
            }
            var revision = mapper.current(assignment.assignmentId(), period.atDay(1));
            if (revision != null && "OVERTIME_PENDING".equals(revision.status())) {
                reasons.add("OVERTIME_PENDING");
            } else if (revision == null || !"LOCKED".equals(revision.status())) {
                reasons.add("WORK_HOURS_NOT_LOCKED");
            } else {
                if (subsidyMonth(assignment).equals(period) && assignment.subsidyRule() != null
                        && mapper.assignmentWork(assignment.assignmentId()).stream().anyMatch(row -> !"LOCKED".equals(row.status()))) {
                    reasons.add("WORK_HOURS_NOT_LOCKED");
                    continue;
                }
                sources.add(new Source(assignment, revision, null, revision.payableMinutes()));
            }
        }
        if (!reasons.isEmpty()) throw ApiException.conflict("SETTLEMENT_DEFERRED", "该学生当月仍有待核定记录",
                Map.of("reasons", List.copyOf(reasons)));
        return sources;
    }

    public List<Source> additional(Bill bill, List<Long> revisionIds, boolean positiveOnly) {
        var result = new ArrayList<Source>();
        var seenWork = new HashSet<Long>();
        for (long id : revisionIds) {
            var rev = mapper.version(id, bill.studentId(), bill.workMonth());
            if (rev == null) throw ApiException.notFound();
            if (!"LOCKED".equals(rev.status())) throw ApiException.conflict("只有当前已锁定的工时版本可以入账");
            if (!seenWork.add(rev.workHoursId()) || mapper.source(rev.id()) != null)
                throw ApiException.duplicate("该工时版本已经入账");
            var assignment = mapper.assignment(rev.assignmentId(), bill.studentId());
            if (assignment == null) throw ApiException.notFound();
            Long previous = mapper.previousSource(rev.workHoursId());
            int minutes = rev.payableMinutes() - mapper.existingMinutes(rev.workHoursId());
            if (positiveOnly && minutes < 0) throw ApiException.conflict("减少计薪分钟须按申诉调整流程办理");
            result.add(new Source(assignment, rev, previous, minutes));
        }
        return result;
    }

    public void rebuildOriginal(Bill bill, Posting draft, List<Source> sources) {
        clearDraft(draft.id());
        write(bill, draft.id(), sources, false);
    }

    public void clearDraft(long postingId) {
        mapper.clearWorkSources(postingId);
        mapper.clearSubsidySources(postingId);
        mapper.clearItems(postingId);
    }

    public void write(Bill bill, long posting, List<Source> sources, boolean supplement) {
        Map<Group, List<Source>> groups = new LinkedHashMap<>();
        for (var item : sources) {
            groups.computeIfAbsent(new Group(item.assignment().postId(), item.assignment().hourlyRate()), key -> new ArrayList<>())
                    .add(item);
        }
        for (var group : groups.entrySet()) {
            var first = group.getValue().getFirst().assignment();
            long increment = group.getValue().stream().mapToLong(Source::minutes).sum();
            long already = supplement ? mapper.groupMinutes(bill.id(), first.postId(), first.hourlyRate()) : 0;
            BigDecimal wages = wages(already + increment, first.hourlyRate()).subtract(wages(already, first.hourlyRate()));
            List<Subsidy> subsidies = subsidies(bill, group.getValue(), true);
            BigDecimal sum = subsidies.stream().map(Subsidy::amount).reduce(ZERO, BigDecimal::add);
            if (supplement && increment == 0 && sum.signum() == 0)
                throw ApiException.conflict("本组没有尚未入账的新增计薪分钟或班次补贴");
            mapper.addItem(posting, first.unitId(), first.postId(), first.unitName(), first.postTitle(),
                    first.hourlyRate(), increment, wages, sum);
            long line = mapper.generated();
            addSources(line, null, group.getValue(), subsidies);
        }
    }

    public BigDecimal adjustmentWages(Bill bill, Item item, long minutes) {
        long existing = mapper.groupMinutes(bill.id(), item.postId(), item.hourlyRate());
        return wages(existing + minutes, item.hourlyRate()).subtract(wages(existing, item.hourlyRate()));
    }

    public List<Subsidy> subsidies(Bill bill, List<Source> sources, boolean positiveOnly) {
        var result = new ArrayList<Subsidy>();
        var visited = new HashSet<Long>();
        for (var source : sources) {
            var item = source.assignment();
            if (!visited.add(item.assignmentId()) || item.subsidyRule() == null
                    || !subsidyMonth(item).equals(YearMonth.from(bill.workMonth()))) continue;
            var work = mapper.assignmentWork(item.assignmentId());
            if (work.isEmpty() || work.stream().anyMatch(row -> !"LOCKED".equals(row.status())))
                throw ApiException.conflict("班次涉及的全部月份核定后才能结算班次补贴");
            long minutes = work.stream().mapToLong(Revision::payableMinutes).sum();
            boolean qualifies = switch (item.subsidyRule()) {
                case "FULL_SHIFT" -> item.verifiedInAt() != null && item.verifiedOutAt() != null
                        && !item.verifiedInAt().isAfter(item.startAt()) && !item.verifiedOutAt().isBefore(item.endAt());
                case "HAS_APPROVED_MINUTES" -> minutes > 0;
                case "MIN_APPROVED_MINUTES" -> minutes >= item.subsidyMinMinutes();
                default -> throw new IllegalStateException("无法识别获批的班次补贴条件");
            };
            BigDecimal previous = mapper.appliedSubsidy(item.assignmentId());
            BigDecimal expected = qualifies ? item.subsidyAmount() : ZERO;
            BigDecimal delta = expected.subtract(previous);
            if (positiveOnly && delta.signum() < 0) throw ApiException.conflict("减少已入账的班次补贴须办理申诉调整");
            if (delta.signum() != 0) result.add(new Subsidy(item, delta));
        }
        return result;
    }

    public void addSources(long line, Long adjustment, List<Source> works, List<Subsidy> subsidies) {
        for (var item : works) {
            mapper.addWorkSource(line, item.revision().id(), adjustment, item.previousSource(), item.minutes());
        }
        for (var item : subsidies) {
            var assignment = item.assignment();
            mapper.addSubsidySource(line, assignment.assignmentId(), mapper.lastSubsidyNumber(assignment.assignmentId()) + 1,
                    adjustment, assignment.subsidyRule(), assignment.subsidyMinMinutes(), item.amount());
        }
    }

    private static YearMonth subsidyMonth(Assignment item) {
        return BusinessTime.month(item.endAt().minusNanos(1));
    }

    public static BigDecimal wages(long minutes, BigDecimal rate) {
        return rate.multiply(BigDecimal.valueOf(minutes)).divide(MINUTES_PER_HOUR, 2, RoundingMode.HALF_UP);
    }

    public record Source(Assignment assignment, Revision revision, Long previousSource, int minutes) {}
    public record Subsidy(Assignment assignment, BigDecimal amount) {}
    private record Group(long postId, BigDecimal hourlyRate) {}
}
