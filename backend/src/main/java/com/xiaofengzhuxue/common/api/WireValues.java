package com.xiaofengzhuxue.common.api;

import com.xiaofengzhuxue.common.web.WebConfiguration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

public final class WireValues {
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private WireValues() {}

    public static long id(String value) {
        try {
            long id = Long.parseLong(value);
            if (id > 0 && Long.toString(id).equals(value)) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // All unresolved resource identifiers use the same response.
        }
        throw ApiException.notFound();
    }

    public static LocalDateTime utc(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    public static OffsetDateTime responseTime(LocalDateTime utcTime) {
        return utcTime == null ? null : utcTime.atOffset(ZoneOffset.UTC)
                .withOffsetSameInstant(WebConfiguration.API_OFFSET);
    }
}
