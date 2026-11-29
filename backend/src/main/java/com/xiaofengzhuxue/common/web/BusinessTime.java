package com.xiaofengzhuxue.common.web;

import com.xiaofengzhuxue.common.api.WireValues;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

public final class BusinessTime {
    private BusinessTime() {}

    public static YearMonth month(LocalDateTime utc) {
        return YearMonth.from(utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(WireValues.BUSINESS_ZONE));
    }

    public static LocalDateTime beginning(YearMonth month) {
        return month.atDay(1).atStartOfDay(WireValues.BUSINESS_ZONE)
                .withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    public static List<YearMonth> months(LocalDateTime start, LocalDateTime end) {
        var result = new ArrayList<YearMonth>();
        if (!end.isAfter(start)) return result;
        YearMonth last = month(end.minusNanos(1));
        for (YearMonth current = month(start); !current.isAfter(last); current = current.plusMonths(1)) {
            result.add(current);
        }
        return result;
    }

    public static long overlapMillis(LocalDateTime firstStart, LocalDateTime firstEnd,
                                    LocalDateTime secondStart, LocalDateTime secondEnd) {
        var start = firstStart.isAfter(secondStart) ? firstStart : secondStart;
        var end = firstEnd.isBefore(secondEnd) ? firstEnd : secondEnd;
        return end.isAfter(start) ? ChronoUnit.MILLIS.between(start, end) : 0;
    }

    public record Interval(LocalDateTime startAt, LocalDateTime endAt) {}
}
