package com.xiaofengzhuxue.recruitment.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import org.springframework.stereotype.Component;

@Component
public class RecruitmentAccess {
    public long student(SessionPrincipal actor, String permission) {
        actor.requirePermission("STUDENT", permission, "SELF");
        actor.requireQualification();
        Long studentId = actor.studentId();
        if (studentId == null) throw ApiException.forbidden();
        return studentId;
    }

    public static long employer(SessionPrincipal actor, String permission) {
        actor.requirePermission("EMPLOYER", permission, "OWN_UNIT");
        actor.requireQualification();
        if (actor.unitId() == null) throw ApiException.forbidden();
        return actor.unitId();
    }

    public static void center(SessionPrincipal actor, String permission) {
        actor.requirePermission("CENTER", permission, "CAMPUS");
    }
}
