package com.xiaofengzhuxue.recruitment.entity;

import java.time.LocalDateTime;

public final class ApplicationRows {
    private ApplicationRows() {}

    public record Application(long id, long shiftId, long postId, long studentId, long unitId, long userId,
                              String kind, String status, String applyNote, String closeReason,
                              LocalDateTime createdAt, String realName, String studentNo, boolean hardship,
                              boolean timeConflict) {}

    public record Assignment(long id, long applicationId, long shiftId, long postId, long studentId,
                             long unitId, long userId, long termsId, String status, String realName,
                             LocalDateTime startAt, LocalDateTime endAt) {}

    public record Invitation(long id, long applicationId, long shiftId, long studentId, long unitId,
                             long invitedById, String status, LocalDateTime expiresAt, LocalDateTime respondedAt) {}

    public record Leave(long id, long assignmentId, long shiftId, long unitId, long studentId,
                        String reason, String status, String reviewNote, LocalDateTime submittedAt, LocalDateTime reviewedAt) {}

    public record Change(long id, long sourceAssignmentId, long targetShiftId, Long targetAssignmentId,
                         long unitId, long studentId, long requestedById, String reason, String status,
                         LocalDateTime createdAt, LocalDateTime expiresAt, LocalDateTime respondedAt) {}
}
