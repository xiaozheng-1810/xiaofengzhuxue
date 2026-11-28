package com.xiaofengzhuxue.audit.controller;

import com.xiaofengzhuxue.audit.dto.AuditLogResponse;
import com.xiaofengzhuxue.audit.dto.AuditQuery;
import com.xiaofengzhuxue.audit.service.AuditLogService;
import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/audit-logs")
public class AuditLogController {
    private final AuditLogService audit;

    public AuditLogController(AuditLogService audit) {
        this.audit = audit;
    }

    @GetMapping
    @Operation(summary = "查询操作日志", description = "需要系统管理员角色和查询操作日志权限")
    public ApiResponse<PageResponse<AuditLogResponse>> list(@AuthenticationPrincipal SessionPrincipal actor,
                                                            @Valid @ParameterObject @ModelAttribute AuditQuery query) {
        return ApiResponse.ok(audit.search(actor, query));
    }
}
