package com.xiaofengzhuxue.identity.security;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.identity.service.AccountService;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

final class SessionAuthenticationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(SessionAuthenticationFilter.class);
    private final AccountService accounts;
    private final SecurityResponses responses;

    SessionAuthenticationFilter(AccountService accounts, SecurityResponses responses) {
        this.accounts = accounts;
        this.responses = responses;
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        // Spring MVC dispatches the completed SSE response through the security chain again.
        return false;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            restoreIdentity(request.getSession(false));
        } catch (RuntimeException failure) {
            log.error("读取会话身份失败，类型 {}", failure.getClass().getSimpleName());
            responses.write(response, ApiException.internalError());
            return;
        }
        chain.doFilter(request, response);
    }

    private void restoreIdentity(HttpSession session) {
        if (session == null || !(session.getAttribute(SessionIdentity.ATTRIBUTE) instanceof SessionIdentity identity)) {
            return;
        }
        SessionPrincipal actor = accounts.current(identity.accountId(), identity.sessionVersion(), identity.expiresAt());
        if (actor == null) {
            session.invalidate();
            return;
        }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of()));
        SecurityContextHolder.setContext(context);
    }
}
