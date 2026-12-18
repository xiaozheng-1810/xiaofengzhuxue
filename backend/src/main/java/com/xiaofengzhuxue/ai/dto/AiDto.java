package com.xiaofengzhuxue.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class AiDto {
    private AiDto() {}

    public enum Channel { REMOTE, LOCAL }
    public enum Rating { HELPFUL, UNHELPFUL }
    public record Question(@NotBlank @Size(max=1000) String question, @Size(max=20) String conversationId) {}
    public record Feedback(@NotNull Rating rating, @Size(max=500) String comment) {}
    public record Vote(String answerId, Rating rating, String comment, OffsetDateTime updatedAt) {}
    public record Config(@NotNull Boolean enabled, @NotNull Channel preferredChannel) {}
    public record Settings(boolean enabled, Channel preferredChannel, List<Availability> channels) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Availability(Channel channel, boolean enabled, boolean available, String reason) {}
    public record Rebuild(@NotEmpty @Size(max=2) List<@NotNull Channel> channels) {}
    public record Progress(Channel channel, String status) {}
    public record Job(String jobId, String status, List<Progress> channels, OffsetDateTime submittedAt,
                      OffsetDateTime finishedAt, String message) {}
    public record Action(String type, Map<String,String> filters) {}
    public record Log(String answerId, String accountId, String questionMasked, String answerMasked,
                      List<String> chunkIds, String outcome, Integer firstTokenMs, int durationMs,
                      Rating rating, OffsetDateTime createdAt) {}
}
