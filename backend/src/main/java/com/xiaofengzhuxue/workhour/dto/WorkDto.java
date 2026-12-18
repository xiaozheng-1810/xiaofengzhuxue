package com.xiaofengzhuxue.workhour.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public final class WorkDto {
    public record ConfirmedSummary(String month, long confirmedMinutes) {}

    private WorkDto() {}

    public record Interval(@NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt) {}
    public record ExtraRequest(@NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt,
                               @NotBlank @Size(max=1000) String reason) {}
    public record Reason(@NotBlank @Size(max=1000) String reason) {}
    public record Resolve(@NotBlank @Size(max=1000) String opinion, List<@NotNull @Valid Interval> correctedIntervals) {}
    public record ExtraReview(@NotBlank String extraId, @NotBlank @Pattern(regexp="APPROVE|REJECT") String decision,
                              List<@NotNull @Valid Interval> approvedIntervals, @Size(max=1000) String reason) {}
    public record UnitAudit(@NotNull List<@NotNull @Valid ExtraReview> extraReviews, @Size(max=1000) String opinion) {}
    public record CenterItem(@NotBlank String workHoursId, @NotBlank @Pattern(regexp="LOCK|RETURN") String decision,
                             @Size(max=1000) String reason, @NotNull List<@NotNull @Valid ExtraReview> extraReviews) {}
    public record CenterBatch(@NotBlank String month, @NotBlank String unitId,
                               @NotEmpty @Size(max=100) List<@NotNull @Valid CenterItem> items) {}
    public record Correction(@NotEmpty List<@NotNull @Valid Interval> correctedIntervals, @NotBlank @Size(max=1000) String reason) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WorkHours(String workHoursId, String revisionId, String assignmentId, String shiftId,
                            String studentId, String unitId, String month, String status, int inShiftMinutes,
                            int extraMinutes, int confirmedMinutes, Integer verifiedMinutes, Integer finalPayableMinutes,
                            String lockType, List<Extra> extras, Dispute dispute, List<History> history) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Extra(String extraId, OffsetDateTime startAt, OffsetDateTime endAt, String reason,
                        String employerDecision, String centerDecision, List<Interval> approvedIntervals) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Dispute(String disputeId, String reason, String status, OffsetDateTime submittedAt,
                          String opinion, OffsetDateTime resolvedAt) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record History(String action, OffsetDateTime at, String operatorId, String conclusion, String reason) {}
}
