package com.xiaofengzhuxue.rules.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BusinessRules(String month, MonthLimit monthlyHourLimit,
                            @JsonInclude(JsonInclude.Include.NON_NULL) MonthLimit nextMonthlyHourLimit,
                            List<Rate> hourlyRateTiers, int defaultAppealPeriodDays) {
    public record MonthLimit(int limitMinutes, String effectiveMonth) {}
    public record Rate(@NotBlank @Size(max = 64) String code, @NotBlank @Size(max = 80) String label,
                       @NotBlank String hourlyRate) {}
    public record SetLimit(@NotNull @Positive Integer limitMinutes) {}
    public record SetRates(@NotNull @Size(max = 100) List<@NotNull @Valid Rate> rates) {}
    public record SetAppealDays(@NotNull @Positive @Max(89478485) Integer days) {}
}
