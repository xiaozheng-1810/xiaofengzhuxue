package com.xiaofengzhuxue.settlement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public final class SettlementDto {
    private SettlementDto() {}

    public record Generate(@NotEmpty @Size(max = 200) List<@NotBlank String> studentIds) {}
    public record SupplementInput(@NotEmpty @Size(max = 1000) List<@NotBlank String> workHourRevisionIds,
                                  @NotBlank @Size(max = 1000) String reason) {}
    public record Target(@NotBlank @Pattern(regexp="STATEMENT|SUPPLEMENT") String kind, @NotBlank String id) {}
    public record Publish(@NotEmpty @Size(max=200) List<@NotNull @Valid Target> targets,
                          @Positive @Max(89478485) Integer appealPeriodDays) {}
    public record Finalize(@NotEmpty @Size(max=200) List<@NotNull @Valid Target> targets) {}
    public record SubmitAppeal(@NotBlank String publicationId, @NotBlank String lineId, @NotBlank @Size(max=1000) String reason) {}
    public record UnitReview(@NotBlank @Size(max=1000) String opinion) {}
    public record Decide(@NotBlank @Pattern(regexp="UPHOLD|ADJUST") String decision, @NotBlank @Size(max=1000) String reason,
                         @Size(max=1000) List<@NotBlank String> workHourRevisionIds) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Statement(String statementId, String studentId, String month, String status, List<Line> lines,
                             Totals totals, Publication publication, List<Supplement> supplements,
                             List<Adjustment> adjustments, OffsetDateTime finalizedAt) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Supplement(String supplementId, String statementId, String status, String reason, List<Line> lines,
                              Totals totals, Publication publication, OffsetDateTime finalizedAt) {}
    public record Line(String lineId, String unitId, String postId, String postTitle,
                       String hourlyRate, long payableMinutes, String wages, String subsidyAmount, String amount) {}
    public record Totals(long payableMinutes, String wages, String subsidyAmount, String amount) {}
    public record Publication(String publicationId, String kind, String id, OffsetDateTime publishedAt,
                              OffsetDateTime appealDeadlineAt) {}
    public record Finalized(String kind, String id, String status, OffsetDateTime finalizedAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Appeal(String appealId, String statementId, String publicationId, String lineId, String unitId,
                          String reason, String status, OffsetDateTime submittedAt, String unitOpinion,
                          OffsetDateTime unitReviewedAt, String decision, String decisionReason, OffsetDateTime decidedAt,
                          Adjustment adjustment) {}
    public record Adjustment(String adjustmentId, String appealId, String lineId, String reason, String operatorId,
                             OffsetDateTime adjustedAt, String deltaAmount, Line before, Line after) {}

    public record Batch<T>(String key, String code, String message, Object data) {}
}
