package com.xiaofengzhuxue.identity.security;

import java.time.Instant;

public record SessionIdentity(long accountId, long sessionVersion, Instant expiresAt) {
    public static final String ATTRIBUTE = SessionIdentity.class.getName();
}
