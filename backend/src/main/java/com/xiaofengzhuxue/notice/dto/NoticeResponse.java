package com.xiaofengzhuxue.notice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record NoticeResponse(String messageId, String type, String title, String summary, Target target,
                             OffsetDateTime createdAt, OffsetDateTime readAt) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Target(String type, String id, String shiftId, String applicationId) {}
}
