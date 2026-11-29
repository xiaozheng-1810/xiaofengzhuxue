package com.xiaofengzhuxue.notice.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.notice.dto.NoticeQuery;
import com.xiaofengzhuxue.notice.dto.NoticeResponse;
import com.xiaofengzhuxue.notice.service.NoticeService;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/messages")
public class NoticeController {
    private final NoticeService notices;

    public NoticeController(NoticeService notices) { this.notices = notices; }

    @GetMapping
    public ApiResponse<PageResponse<NoticeResponse>> list(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute NoticeQuery query) {
        return ApiResponse.ok(notices.list(actor, query));
    }

    @PatchMapping("/{messageId}/read")
    public ApiResponse<NoticeResponse> read(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String messageId) {
        return ApiResponse.ok(notices.read(actor, messageId));
    }
}
