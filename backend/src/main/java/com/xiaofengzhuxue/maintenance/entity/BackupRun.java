package com.xiaofengzhuxue.maintenance.entity;

import java.time.LocalDateTime;

public record BackupRun(long id, String operationCode, String status, long requestedById,
                        Long sourceBackupId, String artifactKey, String artifactSha256,
                        String requestNote, String traceId, String resultNote,
                        LocalDateTime createdAt, LocalDateTime finishedAt) {}
