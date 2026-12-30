package com.xiaofengzhuxue.attendance.entity;

import java.time.LocalDateTime;

public final class AttendanceRows {
    private AttendanceRows() {}

    public record Case(long id, long assignmentId, long shiftId, long studentId, long userId, long unitId,
                       long postId, long locationId, String locationName, String postTitle, String realName,
                       LocalDateTime startAt, LocalDateTime endAt, String assignmentStatus, String status,
                       LocalDateTime checkInAt, LocalDateTime checkOutAt, LocalDateTime verifiedInAt, LocalDateTime verifiedOutAt,
                       boolean late, boolean earlyLeave, boolean missingIn, boolean missingOut,
                       String checkInLocationStatus, String checkOutLocationStatus,
                       LocalDateTime locationReviewedAt, String locationReviewOpinion) {}

    public record Punch(long id, long attendanceId, long assignmentId, String action, LocalDateTime punchedAt) {}
    public record Replay(byte[] requestSha256, long assignmentId, String action, LocalDateTime punchedAt) {}
    public record Makeup(long id, long attendanceId, long assignmentId, long studentId, long unitId,
                         String action, LocalDateTime occurredAt, String reason, String status,
                         LocalDateTime submittedAt, String reviewNote, LocalDateTime reviewedAt) {}
}
