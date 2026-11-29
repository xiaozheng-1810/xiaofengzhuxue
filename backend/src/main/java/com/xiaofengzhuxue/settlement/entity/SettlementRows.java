package com.xiaofengzhuxue.settlement.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public final class SettlementRows {
    private SettlementRows() {}

    public record Student(long id, long userId, String realName, String studentNo) {}
    public record Bill(long id, long studentId, LocalDate workMonth, String studentName, String studentNo) {}
    public record Posting(long id, long billId, int sequenceNo, String kind, String status, String supplementReason,
                          LocalDateTime publishedAt, LocalDateTime appealDeadlineAt, LocalDateTime finalizedAt) {}
    public record Item(long id, long postingId, long unitId, long postId, String unitName, String postTitle,
                       BigDecimal hourlyRate, int payableMinutes, BigDecimal wageAmount, BigDecimal subsidyAmount) {}
    public record Assignment(long assignmentId, long studentId, long unitId, long postId, String unitName, String postTitle,
                             BigDecimal hourlyRate, BigDecimal subsidyAmount, String subsidyRule, Integer subsidyMinMinutes,
                             LocalDateTime startAt, LocalDateTime endAt, String attendanceStatus,
                             LocalDateTime verifiedInAt, LocalDateTime verifiedOutAt) {}
    public record Revision(long id, long workHoursId, long assignmentId, long studentId, LocalDate workMonth,
                           String status, int actualMinutes, Integer payableMinutes) {}
    public record Appeal(long id, long itemId, long postingId, long billId, long studentId, long unitId,
                         String requestReason, String status, LocalDateTime submittedAt, String unitReviewNote,
                         LocalDateTime unitReviewedAt, String decisionCode, String decisionNote, LocalDateTime decidedAt) {}
    public record Adjustment(long id, long appealId, long itemId, String beforeJson, String afterJson,
                             BigDecimal deltaAmount, String decisionReason, long decidedById, LocalDateTime decidedAt) {}
    public record Policy(long id, int durationHours) {}
}
