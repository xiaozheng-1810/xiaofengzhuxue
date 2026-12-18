package com.xiaofengzhuxue.ai.controller;

import com.xiaofengzhuxue.ai.dto.AiDto.*;
import com.xiaofengzhuxue.ai.service.*;
import com.xiaofengzhuxue.common.api.*;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.OffsetDateTime;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api")
public class AiController {
    private final AiChannels channels;
    private final ChatRecords records;
    private final AssistantService assistant;

    public AiController(AiChannels channels, ChatRecords records, AssistantService assistant) {
        this.channels = channels;
        this.records = records;
        this.assistant = assistant;
    }

    @PostMapping(value="/ai/chat", produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary="小蜂制度咨询与只读查询", description="登录会话。meta 后返回 delta、sources 或 action，降级返回 fallback，结束为 done 或 error。")
    public SseEmitter chat(@AuthenticationPrincipal SessionPrincipal actor, @Valid @RequestBody Question input,
                           HttpServletResponse response) throws IOException {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-store");
        return assistant.ask(actor, input);
    }

    @PostMapping("/ai/answers/{answerId}/feedback")
    public ApiResponse<Vote> feedback(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String answerId,
                                      @Valid @RequestBody Feedback input) {
        return ApiResponse.ok(records.feedback(actor, answerId, input));
    }

    @PostMapping("/admin/kb/index-rebuilds")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Job> rebuild(@AuthenticationPrincipal SessionPrincipal actor, @Valid @RequestBody Rebuild input) {
        return ApiResponse.ok(channels.rebuild(actor, input));
    }

    @GetMapping("/admin/kb/index-rebuilds/{jobId}")
    public ApiResponse<Job> progress(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String jobId) {
        return ApiResponse.ok(channels.progress(actor, jobId));
    }

    @GetMapping("/admin/kb/qa-logs")
    public ApiResponse<PageResponse<Log>> logs(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute PageQuery page,
            @RequestParam(required=false) OffsetDateTime from, @RequestParam(required=false) OffsetDateTime to,
            @RequestParam(required=false) String outcome, @RequestParam(required=false) Rating rating) {
        return ApiResponse.ok(records.logs(actor, page, from, to, outcome, rating));
    }

    @GetMapping("/admin/ai/settings")
    public ApiResponse<Settings> settings(@AuthenticationPrincipal SessionPrincipal actor) {
        actor.requireAdminPermission("ai.manage");
        return ApiResponse.ok(channels.settings());
    }

    @PutMapping("/admin/ai/settings")
    public ApiResponse<Settings> configure(@AuthenticationPrincipal SessionPrincipal actor, @Valid @RequestBody Config input) {
        return ApiResponse.ok(channels.configure(actor, input));
    }
}
