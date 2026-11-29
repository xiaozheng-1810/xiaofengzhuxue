package com.xiaofengzhuxue.recruitment.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

public final class ApplicationDto {
    private ApplicationDto() {}

    public record Apply(@NotBlank String postId, @NotEmpty @Size(max = 100) List<@NotBlank String> shiftIds,
                        @Size(max = 1000) String note) {}
    public record Note(@Size(max = 1000) String note) {}
    public record Hire(@NotBlank @Pattern(regexp = "HIRE|REJECT") String decision, @Size(max = 1000) String reason) {}
    public record Invite(@NotEmpty @Size(max = 100) List<@NotBlank String> applicationIds) {}
    public record Respond(@NotBlank @Pattern(regexp = "ACCEPT|DECLINE") String decision) {}
    public record Leave(@NotBlank @Size(max = 1000) String reason) {}
    public record ReviewLeave(@NotBlank @Pattern(regexp = "APPROVE|REJECT") String decision, @Size(max = 1000) String reason) {}
    public record Change(@NotBlank String targetShiftId, @Size(max = 1000) String reason) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Student(String studentId, String displayName, String studentNoMasked, Boolean hardshipPriorityEligible) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Application(String applicationId, String shiftId, String postId, String kind, String status,
                              String note, String reason, boolean hasTimeConflict, OffsetDateTime submittedAt, Student student) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Assignment(String assignmentId, String applicationId, String shiftId, String studentId, String status,
                             int termsVersion, String locationId, String hourlyRate, RecruitmentDto.Subsidy subsidy,
                             String displayName) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Invitation(String invitationId, String applicationId, String shiftId, String status,
                             OffsetDateTime expiresAt, OffsetDateTime respondedAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LeaveRequest(String requestId, String assignmentId, String shiftId, String reason, String status,
                               String reviewReason, OffsetDateTime submittedAt, OffsetDateTime reviewedAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ShiftChange(String requestId, String assignmentId, RecruitmentDto.Shift fromShift,
                              RecruitmentDto.Shift toShift, String reason, String status, OffsetDateTime submittedAt,
                              OffsetDateTime expiresAt, OffsetDateTime respondedAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record HireResult(Application application, Assignment assignment, List<Warning> warnings) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record InvitationResult(Invitation invitation, Assignment assignment, List<Warning> warnings) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ShiftChangeResult(ShiftChange request, Assignment assignment, List<Warning> warnings) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MyShift(String postTitle, LocationDto.Location location, Application application, RecruitmentDto.Shift shift,
                          Assignment assignment, List<Invitation> invitations, List<LeaveRequest> leaveRequests,
                          List<ShiftChange> shiftChangeRequests) {}

    public record Warning(String code, String month, int limitMinutes, long projectedMinutes) {}
}
