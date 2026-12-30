package com.xiaofengzhuxue.attendance.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

public final class AttendanceDto {
    private AttendanceDto() {}

    public record Punch(@NotBlank @Pattern(regexp = "CHECK_IN|CHECK_OUT") String action,
                        @NotBlank @Pattern(regexp = "LOCATED|DENIED|TIMEOUT|UNAVAILABLE") String locationStatus,
                        @NotBlank String requestId) {}
    public record LocationReviewInput(@NotBlank @Size(max = 1000) String opinion) {}
    public record Makeup(@NotBlank @Pattern(regexp = "CHECK_IN|CHECK_OUT") String action,
                         @NotNull OffsetDateTime occurredAt, @NotBlank @Size(max = 1000) String reason) {}
    public record Decision(@NotBlank @Pattern(regexp = "APPROVE|REJECT") String decision,
                           @Size(max = 1000) String reason) {}
    public record Checked(Attendance attendance, String action, OffsetDateTime recordedAt) {}
    public record MakeupResult(MakeupRequest request, Attendance attendance) {}
    public record LocationReview(OffsetDateTime reviewedAt, String opinion) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Attendance(String assignmentId, String shiftId, String studentId, OffsetDateTime startAt,
                             OffsetDateTime endAt, OffsetDateTime checkInAt, OffsetDateTime checkOutAt,
                             OffsetDateTime effectiveCheckInAt, OffsetDateTime effectiveCheckOutAt,
                             OffsetDateTime makeupDeadlineAt, String status, List<String> flags,
                             String checkInLocationStatus, String checkOutLocationStatus,
                             LocationReview locationReview, List<MakeupRequest> makeupRequests, String displayName) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MakeupRequest(String makeupId, String assignmentId, String action, OffsetDateTime occurredAt,
                                String reason, String status, OffsetDateTime submittedAt, String reviewReason,
                                OffsetDateTime reviewedAt) {}
}
