package com.xiaofengzhuxue.identity.controller;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.identity.dto.LoginRequest;
import com.xiaofengzhuxue.identity.dto.SessionUserResponse;
import com.xiaofengzhuxue.identity.security.SessionIdentity;
import com.xiaofengzhuxue.identity.service.AccountService;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/auth", produces = MediaType.APPLICATION_JSON_VALUE)
public class AuthController {
    private final AccountService accounts;
    private final CsrfTokenRepository csrfTokens;
    private final OperationAudit audit;

    public AuthController(AccountService accounts, CsrfTokenRepository csrfTokens, OperationAudit audit) {
        this.accounts = accounts;
        this.csrfTokens = csrfTokens;
        this.audit = audit;
    }

    @GetMapping("/csrf")
    @Operation(summary = "获取当前会话的 CSRF 令牌")
    public ApiResponse<CsrfResponse> csrf(CsrfToken token) {
        return ApiResponse.ok(new CsrfResponse(token.getHeaderName(), token.getToken()));
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "登录", description = "需提交 X-CSRF-TOKEN，登录成功后重新获取令牌")
    public ApiResponse<SessionUserResponse> login(@Valid @RequestBody LoginRequest login,
                                                  HttpServletRequest request, HttpServletResponse response) {
        SessionPrincipal actor = accounts.login(login);
        var session = request.getSession(true);
        request.changeSessionId();
        csrfTokens.saveToken(null, request, response);
        session.setAttribute(SessionIdentity.ATTRIBUTE,
                new SessionIdentity(actor.accountId(), actor.sessionVersion(), actor.expiresAt()));
        return ApiResponse.ok(actor.response());
    }

    @GetMapping("/me")
    @Operation(summary = "读取当前会话的身份和权限")
    public ApiResponse<SessionUserResponse> me(@AuthenticationPrincipal SessionPrincipal actor) {
        return ApiResponse.ok(actor.response());
    }

    @PostMapping("/logout")
    @Operation(summary = "退出登录", description = "需提交 X-CSRF-TOKEN")
    public ApiResponse<Void> logout(@AuthenticationPrincipal SessionPrincipal actor, HttpServletRequest request) {
        request.getSession(false).invalidate();
        audit.success(actor, "LOGOUT", "ACCOUNT", actor.accountId());
        return ApiResponse.ok(null);
    }

    public record CsrfResponse(String headerName, String token) {}
}
