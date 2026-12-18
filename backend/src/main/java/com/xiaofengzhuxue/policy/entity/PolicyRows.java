package com.xiaofengzhuxue.policy.entity;

import com.xiaofengzhuxue.policy.dto.PolicyDto.Status;
import com.xiaofengzhuxue.policy.dto.PolicyDto.Type;
import java.time.LocalDate;

public final class PolicyRows {
    private PolicyRows() {}

    public record Version(long id, long documentId, String policyCode, String title, String versionLabel,
                          Type documentType, LocalDate effectiveOn, LocalDate expiresOn, Long fileId,
                          String sourceUrl, Status status) {}
    public record TextChunk(long id, long documentVersionId, String clauseNo, String content) {}
    public record Original(String storageKey, String originalName, String contentType) {}
}
