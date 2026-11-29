package com.xiaofengzhuxue.notice.entity;

import java.time.LocalDateTime;

public record NoticeRow(long id, String type, String title, String body, String targetType,
                        long targetId, LocalDateTime createdAt, LocalDateTime readAt) {}
