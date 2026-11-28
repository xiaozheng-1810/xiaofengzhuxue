package com.xiaofengzhuxue.identity.entity;

public record PermissionGrant(String roleCode, String permissionCode, String name, String kind, String menuRoute,
                              String dataScope) {}
