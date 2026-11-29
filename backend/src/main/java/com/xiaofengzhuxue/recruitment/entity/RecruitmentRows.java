package com.xiaofengzhuxue.recruitment.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class RecruitmentRows {
    private RecruitmentRows() {}

    public record Post(long id, long unitId, String postNo, String title, long categoryId, String description,
                       String requirements, String status, Long activeTermsId, String unitName) {}

    public record Terms(long id, long postId, int revisionNo, String reviewType, long locationVersionId,
                        long locationId, Long wageRateId, BigDecimal hourlyRate, BigDecimal subsidyAmount,
                        String subsidyRule, Integer subsidyMinMinutes, boolean hardshipPriority, String status,
                        String proposalSnapshotJson, LocalDateTime submittedAt, LocalDateTime reviewedAt, String reviewNote) {}

    public record Shift(long id, long postId, long unitId, LocalDateTime startAt, LocalDateTime endAt,
                        LocalDateTime applyDeadlineAt, int capacity, int occupied, String status, String cancelReason) {}
}
