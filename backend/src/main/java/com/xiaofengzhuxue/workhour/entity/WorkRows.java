package com.xiaofengzhuxue.workhour.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

public final class WorkRows {
    private WorkRows() {}

    public record Work(long id, long revisionId, int revisionNo, long assignmentId, long shiftId, long studentId,
                       long userId, long unitId, LocalDate workMonth, String status, LocalDateTime startAt,
                       LocalDateTime endAt, LocalDateTime verifiedInAt, LocalDateTime verifiedOutAt,
                       int baseMinutes, int requestedExtraMinutes, int verifiedExtraMinutes,
                       Integer studentConfirmedMinutes, Integer unitAuditedMinutes,
                       int actualMinutes, Integer payableMinutes, String lockType) {}
    public record Extra(long id, LocalDateTime startAt, LocalDateTime endAt, String reason) {}
    public record Review(String resultCode, String reviewedIntervalsJson) {}
    public record Dispute(long id, long workRevisionId, String reason, String status,
                          LocalDateTime submittedAt, String handleNote, LocalDateTime handledAt) {}
    public record History(String actionCode, LocalDateTime eventAt, long actorUserId, String resultCode, String reviewNote) {}
}
