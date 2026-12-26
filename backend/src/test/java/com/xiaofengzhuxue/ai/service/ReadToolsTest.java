package com.xiaofengzhuxue.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.identity.entity.PermissionGrant;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReadToolsTest {
    private static SessionPrincipal actor(String role, String permission, String scope, String status, Long unitId) {
        var grant = new PermissionGrant(role, permission, permission, "ACTION", null, scope);
        return new SessionPrincipal(1, 1, "演示账号", List.of(role), List.of(grant),
                status, unitId, 1L, Instant.parse("2030-01-01T00:00:00Z"));
    }

    @Test
    void approvedStudentGetsOnlyAnActionAndMonthFilter() {
        var tools = new ReadTools(actor("STUDENT", "student.work-hours", "SELF", "APPROVED", null));
        tools.myHours("2026-12");
        assertEquals("MY_HOURS", tools.result().type());
        assertEquals(Map.of("month", "2026-12"), tools.result().filters());
    }

    @Test
    void studentWithoutQualificationCannotQueryHours() {
        var tools = new ReadTools(actor("STUDENT", "student.work-hours", "SELF", "PENDING", null));
        assertEquals("QUALIFICATION_REQUIRED", assertThrows(ApiException.class, () -> tools.myHours(null)).code());
    }

    @Test
    void studentCannotRequestUnitHours() {
        var tools = new ReadTools(actor("STUDENT", "student.work-hours", "SELF", "APPROVED", null));
        assertEquals("FORBIDDEN", assertThrows(ApiException.class, () -> tools.unitHours(null)).code());
    }

    @Test
    void employerMustHaveAnOwningUnit() {
        var tools = new ReadTools(actor("EMPLOYER", "employer.work-hours", "OWN_UNIT", "APPROVED", null));
        assertThrows(IllegalArgumentException.class, () -> tools.unitHours(null));
    }
}
