package com.xiaofengzhuxue.identity.service;

import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.identity.dto.LoginRequest;
import com.xiaofengzhuxue.identity.entity.AccountCredentials;
import com.xiaofengzhuxue.identity.mapper.AccountMapper;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private static final Duration SESSION_LIFETIME = Duration.ofHours(2);

    private final AccountMapper mapper;
    private final PasswordEncoder encoder;
    private final OperationAudit audit;
    private final Clock clock;
    private final String dummyHash;

    public AccountService(AccountMapper mapper, PasswordEncoder encoder, OperationAudit audit, Clock clock) {
        this.mapper = mapper;
        this.encoder = encoder;
        this.audit = audit;
        this.clock = clock;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    public SessionPrincipal login(LoginRequest request) {
        AccountCredentials account = mapper.findByUsername(normalize(request.username()));
        String hash = account == null ? dummyHash : account.passwordHash();
        boolean matches = passwordFitsBcrypt(request.password()) && encoder.matches(request.password(), hash);
        if (!matches || account == null || !account.active()) {
            var error = new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "账号或密码不可用");
            audit.failure(null, "LOGIN", "ACCOUNT", null, error);
            throw error;
        }
        SessionPrincipal actor = principal(account, clock.instant().plus(SESSION_LIFETIME));
        audit.success(actor, "LOGIN", "ACCOUNT", actor.accountId());
        return actor;
    }

    @Transactional(readOnly = true)
    public SessionPrincipal current(long accountId, long sessionVersion, Instant expiresAt) {
        if (!clock.instant().isBefore(expiresAt)) {
            return null;
        }
        AccountCredentials account = mapper.findById(accountId);
        if (account == null || !account.active() || account.sessionVersion() != sessionVersion) {
            return null;
        }
        return principal(account, expiresAt);
    }

    private SessionPrincipal principal(AccountCredentials account, Instant expiresAt) {
        return new SessionPrincipal(account.id(), account.sessionVersion(), account.displayName(),
                mapper.roles(account.id()), mapper.permissions(account.id()),
                account.qualificationStatus(), account.unitId(), expiresAt);
    }

    public static String normalize(String username) {
        return username.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean passwordFitsBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
