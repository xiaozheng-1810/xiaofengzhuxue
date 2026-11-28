package com.xiaofengzhuxue.audit.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

public record AuditLogResponse(
        String logId, String operatorId, String action, String targetType,
        @JsonInclude(JsonInclude.Include.NON_NULL) String targetId, String result,
        @JsonInclude(JsonInclude.Include.NON_NULL) String reason, OffsetDateTime occurredAt, String traceId) {}
