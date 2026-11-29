package com.xiaofengzhuxue.qualification.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record QualificationResponse(String applicationId, String type, String status, OffsetDateTime submittedAt,
                                    String reviewReason, Student student, Employer employer, List<History> history,
                                    String reviewerId, Boolean hardshipRecognized) {
    public record Student(String fullName, String studentNo, String collegeId, String collegeName) {}

    public record Employer(String unitName, String unitTypeCode, String contactName, String contactPhone,
                           boolean hasProof) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record History(String status, OffsetDateTime at, String reason) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Profile(String accountId, String displayName, String studentNo, String collegeId,
                          String contactPhone) {}
}
