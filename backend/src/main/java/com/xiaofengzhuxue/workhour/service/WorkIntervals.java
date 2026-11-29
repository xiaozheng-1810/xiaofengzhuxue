package com.xiaofengzhuxue.workhour.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.api.WireValues;
import com.xiaofengzhuxue.common.web.BusinessTime.Interval;
import com.xiaofengzhuxue.workhour.dto.WorkDto;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class WorkIntervals {
    private WorkIntervals() {}

    public static Interval read(WorkDto.Interval input) {
        var start = WireValues.utc(input.startAt()).truncatedTo(ChronoUnit.MILLIS);
        var end = WireValues.utc(input.endAt()).truncatedTo(ChronoUnit.MILLIS);
        if (!start.isBefore(end)) throw ApiException.invalid("endAt", "结束时间须晚于开始");
        return new Interval(start, end);
    }

    public static Interval clip(Interval range, LocalDateTime from, LocalDateTime to) {
        var start = range.startAt().isAfter(from) ? range.startAt() : from;
        var end = range.endAt().isBefore(to) ? range.endAt() : to;
        return end.isAfter(start) ? new Interval(start, end) : null;
    }

    public static List<Interval> merge(List<Interval> values) {
        var sorted = values.stream().filter(Objects::nonNull).sorted(Comparator.comparing(Interval::startAt)
                .thenComparing(Interval::endAt)).toList();
        var result = new ArrayList<Interval>();
        for (var next : sorted) {
            if (result.isEmpty() || result.getLast().endAt().isBefore(next.startAt())) {
                result.add(next);
            } else if (next.endAt().isAfter(result.getLast().endAt())) {
                result.set(result.size() - 1, new Interval(result.getLast().startAt(), next.endAt()));
            }
        }
        return result;
    }

    public static int minutes(List<Interval> intervals) {
        return Math.toIntExact(merge(intervals).stream()
                .mapToLong(item -> ChronoUnit.MILLIS.between(item.startAt(), item.endAt())).sum() / 60000);
    }

    public static int extraMinutes(List<Interval> extra, List<Interval> base) {
        var excluded = merge(base);
        long millis = 0;
        for (var interval : merge(extra)) {
            long duration = ChronoUnit.MILLIS.between(interval.startAt(), interval.endAt());
            for (var covered : excluded) {
                var overlap = clip(interval, covered.startAt(), covered.endAt());
                if (overlap != null) duration -= ChronoUnit.MILLIS.between(overlap.startAt(), overlap.endAt());
            }
            millis += duration;
        }
        return Math.toIntExact(millis / 60000);
    }

    public static List<WorkDto.Interval> response(List<Interval> intervals) {
        return intervals.stream().map(item -> new WorkDto.Interval(
                WireValues.responseTime(item.startAt()), WireValues.responseTime(item.endAt()))).toList();
    }
}
