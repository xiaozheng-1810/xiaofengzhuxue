package com.xiaofengzhuxue.identity.entity;

public record AccountCredentials(long id, String passwordHash, String displayName, String status, long sessionVersion,
                                 String qualificationStatus, Long unitId) {
    public boolean active() {
        return "ACTIVE".equals(status);
    }
}
