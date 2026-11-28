package com.xiaofengzhuxue.audit.entity;

import java.time.LocalDateTime;

public record OperationLog(long id, Long actorUserId, String actionCode, String targetTypeCode, Long targetId,
                           String resultCode, String summary, LocalDateTime createdAt, String traceId) {}
