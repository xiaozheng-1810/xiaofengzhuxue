package com.xiaofengzhuxue.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SessionUserResponse(String accountId, String displayName, List<String> roles, List<String> permissions,
                                  List<Menu> menus, String qualificationStatus, String unitId, OffsetDateTime expiresAt) {
    public record Menu(String code, String label, String path) {}
}
