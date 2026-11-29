package com.xiaofengzhuxue.qualification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class QualificationRequest {
    private QualificationRequest() {}

    public record StudentRegistration(
            @NotBlank @Size(max = 80) String username,
            @NotBlank @Size(max = 72) String password,
            @NotBlank @Size(max = 80) String fullName,
            @NotBlank @Size(max = 64) String studentNo,
            @NotBlank String collegeId) {}

    public record EmployerRegistration(
            @NotBlank @Size(max = 80) String username,
            @NotBlank @Size(max = 72) String password,
            @NotBlank @Size(max = 160) String unitName,
            @NotBlank @Size(max = 64) String unitTypeCode,
            @NotBlank @Size(max = 80) String contactName,
            @NotBlank @Size(max = 80) String contactPhone) {}

    public record StudentForm(@NotBlank @Size(max = 80) String fullName,
                              @NotBlank @Size(max = 64) String studentNo, @NotBlank String collegeId) {}

    public record EmployerForm(@NotBlank @Size(max = 160) String unitName,
                               @NotBlank @Size(max = 64) String unitTypeCode,
                               @NotBlank @Size(max = 80) String contactName,
                               @NotBlank @Size(max = 80) String contactPhone) {}

    public record Decision(@NotBlank @Pattern(regexp = "APPROVE|RETURN") String decision,
                           @Size(max = 1000) String reason) {}

    public record Contact(@jakarta.validation.constraints.NotNull @Size(max = 80) String contactPhone) {}

    public record Hardship(@jakarta.validation.constraints.NotNull Boolean recognized) {}
}
