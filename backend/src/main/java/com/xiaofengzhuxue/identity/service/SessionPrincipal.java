package com.xiaofengzhuxue.identity.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.common.web.WebConfiguration;
import com.xiaofengzhuxue.identity.dto.SessionUserResponse;
import com.xiaofengzhuxue.identity.entity.PermissionGrant;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public record SessionPrincipal(long accountId, long sessionVersion, String displayName, List<String> roles,
                               List<PermissionGrant> grants, String qualificationStatus, Long unitId,
                               Instant expiresAt) {
    public void requireAdminPermission(String permission) {
        boolean allowed = grants.stream().anyMatch(grant -> "ADMIN".equals(grant.roleCode())
                && "ACTION".equals(grant.kind()) && permission.equals(grant.permissionCode())
                && "CAMPUS".equals(grant.dataScope()));
        if (!allowed) {
            throw ApiException.forbidden();
        }
    }

    public String auditRoleCode() {
        if (roles.contains("ADMIN")) {
            return "ADMIN";
        }
        return roles.isEmpty() ? null : roles.getFirst();
    }

    public SessionUserResponse response() {
        Set<String> adminPermissions = grants.stream()
                .filter(grant -> "ADMIN".equals(grant.roleCode()) && "ACTION".equals(grant.kind())
                        && "CAMPUS".equals(grant.dataScope()))
                .map(PermissionGrant::permissionCode)
                .collect(Collectors.toSet());
        var permissions = grants.stream()
                .filter(grant -> "ACTION".equals(grant.kind()))
                .filter(grant -> !"ADMIN".equals(grant.roleCode()) || adminPermissions.contains(grant.permissionCode()))
                .map(PermissionGrant::permissionCode)
                .distinct()
                .toList();
        var menus = grants.stream()
                .filter(grant -> "MENU".equals(grant.kind()) && Objects.nonNull(grant.menuRoute()))
                .map(grant -> new SessionUserResponse.Menu(grant.permissionCode(), grant.name(), grant.menuRoute()))
                .distinct()
                .toList();
        return new SessionUserResponse(Long.toString(accountId), displayName, roles, permissions, menus,
                qualificationStatus, unitId == null ? null : unitId.toString(),
                expiresAt.atOffset(WebConfiguration.API_OFFSET));
    }
}
