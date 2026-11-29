package com.xiaofengzhuxue.recruitment.service;

import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.qualification.mapper.QualificationMapper;
import org.springframework.stereotype.Component;

@Component
public class RecruitmentAccess {
    private final QualificationMapper qualification;

    public RecruitmentAccess(QualificationMapper qualification) {
        this.qualification = qualification;
    }

    public long student(SessionPrincipal actor, String permission) {
        actor.requirePermission("STUDENT", permission, "SELF");
        actor.requireQualification();
        Long studentId = qualification.studentId(actor.accountId());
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
