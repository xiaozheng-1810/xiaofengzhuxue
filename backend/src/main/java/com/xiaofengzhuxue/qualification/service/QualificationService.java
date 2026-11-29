package com.xiaofengzhuxue.qualification.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.qualification.dto.QualificationQuery;
import com.xiaofengzhuxue.qualification.dto.QualificationRequest;
import com.xiaofengzhuxue.qualification.dto.QualificationResponse;
import com.xiaofengzhuxue.qualification.entity.ProofFile;
import org.springframework.web.multipart.MultipartFile;

public interface QualificationService {
    QualificationResponse registerStudent(QualificationRequest.StudentRegistration request);
    QualificationResponse registerEmployer(QualificationRequest.EmployerRegistration request, MultipartFile proof);
    QualificationResponse current(SessionPrincipal actor);
    QualificationResponse resubmit(SessionPrincipal actor, JsonNode form, MultipartFile proof);
    PageResponse<QualificationResponse> list(SessionPrincipal actor, QualificationQuery query);
    QualificationResponse detail(SessionPrincipal actor, String applicationId);
    QualificationResponse review(SessionPrincipal actor, String applicationId, QualificationRequest.Decision decision);
    QualificationResponse updateHardship(SessionPrincipal actor, String applicationId, boolean recognized);
    ProofFile proof(SessionPrincipal actor, String applicationId);
    QualificationResponse.Profile profile(SessionPrincipal actor);
    QualificationResponse.Profile updateContact(SessionPrincipal actor, QualificationRequest.Contact request);
}
