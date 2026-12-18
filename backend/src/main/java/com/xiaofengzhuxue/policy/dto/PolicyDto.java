package com.xiaofengzhuxue.policy.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public final class PolicyDto {
    private PolicyDto() {}

    public record Input(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String policyCode,
                        @NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 40) String version,
                        @NotNull Type documentType, @NotNull LocalDate effectiveDate,
                        @Size(max = 1000) String originalUrl) {}

    public record Update(LocalDate effectiveDate, Status status) {}

    public enum Type { PDF, WORD, MARKDOWN }
    public enum Status { DRAFT, ACTIVE, RETIRED }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Document(String documentId, String policyCode, String title, String version, Type documentType,
                           LocalDate effectiveDate, Status status, String originalPath, String originalUrl) {}

    public record Chunk(String chunkId, String documentId, String title, String version, String articleNo,
                        LocalDate effectiveDate, Type documentType, String excerpt, String originalPath) {}
}
