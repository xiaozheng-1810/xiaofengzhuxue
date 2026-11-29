package com.xiaofengzhuxue.workhour.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public final class OvertimeDto {
    private OvertimeDto() {}

    public record Submit(@NotEmpty List<@NotNull @Valid Input> items) {}
    public record Input(@NotBlank String workHoursId, @NotNull @PositiveOrZero Integer payableMinutes,
                        @NotNull @PositiveOrZero Integer approvedOverLimitMinutes, @Size(max=1000) String basis) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Case(String caseId, String studentId, String unitId, String month, int limitMinutes, String status,
                       List<Item> items, OffsetDateTime submittedAt, String submittedBy) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Item(String workHoursId, String shiftId, int verifiedMinutes, Integer payableMinutes,
                       Integer approvedOverLimitMinutes, String basis) {}
}
