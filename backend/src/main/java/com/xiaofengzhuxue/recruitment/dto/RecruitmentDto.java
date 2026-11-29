package com.xiaofengzhuxue.recruitment.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

public final class RecruitmentDto {
    private RecruitmentDto() {}

    public record Subsidy(@NotBlank String amount,
                         @NotBlank @Pattern(regexp = "FULL_SHIFT|HAS_APPROVED_MINUTES|MIN_APPROVED_MINUTES") String condition,
                         @Positive Integer thresholdMinutes) {}

    public record PostInput(@NotBlank @Size(max = 160) String title, @NotBlank String categoryId,
                            @NotBlank @Size(max = 16000) String description, @Size(max = 16000) String eligibility,
                            @NotBlank String locationId, @NotBlank String hourlyRate, @Valid Subsidy subsidy) {}

    public record ShiftInput(@NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt,
                             @NotNull @Positive Integer capacity, @NotNull OffsetDateTime applicationDeadlineAt) {}

    public record ShiftBatch(@NotEmpty @Size(max = 200) List<@NotNull @Valid ShiftInput> shifts) {}

    public record ReviewInput(@NotBlank @Pattern(regexp = "APPROVE|RETURN") String decision,
                              @Size(max = 1000) String reason, Boolean hardshipPriority) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Terms(int version, String locationId, String hourlyRate, Subsidy subsidy) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Post(String postId, String postNo, String unitId, String status, PostInput draft,
                       Terms approvedTerms, String currentReviewId, boolean hardshipPriority) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PublicPost(String postId, String postNo, String title, String categoryId, String description,
                             String eligibility, String unitName, LocationDto.Location location, String hourlyRate,
                             Subsidy subsidy, boolean hardshipPriority, List<Shift> shifts) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Review(String reviewId, String postId, String unitId, String type, PostInput proposed,
                         String status, String reason, Boolean hardshipPriority, OffsetDateTime submittedAt,
                         OffsetDateTime reviewedAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Shift(String shiftId, String postId, OffsetDateTime startAt, OffsetDateTime endAt,
                        OffsetDateTime applicationDeadlineAt, int capacity, int remainingSeats,
                        String status, String admission, String cancelReason) {}
}
