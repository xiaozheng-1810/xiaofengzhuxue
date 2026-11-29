package com.xiaofengzhuxue.qualification.entity;

import java.time.LocalDateTime;

public record QualificationApplication(long id, long subjectId, long userId, int revisionNo, String type,
                                       String status, LocalDateTime submittedAt, LocalDateTime reviewedAt,
                                       Long reviewedById, String reviewNote, String submittedName,
                                       String submittedStudentNo, Long submittedCollegeId, Long unitTypeId,
                                       String unitTypeCode, String contactName, String contactPhone, Long proofId) {}
