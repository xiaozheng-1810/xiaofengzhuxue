package com.xiaofengzhuxue.qualification.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.qualification.dto.QualificationQuery;
import com.xiaofengzhuxue.qualification.dto.QualificationRequest;
import com.xiaofengzhuxue.qualification.dto.QualificationResponse;
import com.xiaofengzhuxue.qualification.service.ProofStorage;
import com.xiaofengzhuxue.qualification.service.QualificationService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class QualificationController {
    private final QualificationService qualifications;
    private final ProofStorage storage;

    public QualificationController(QualificationService qualifications, ProofStorage storage) {
        this.qualifications = qualifications;
        this.storage = storage;
    }

    @PostMapping(path = "/auth/registrations/student", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<QualificationResponse> studentRegistration(
            @Valid @RequestBody QualificationRequest.StudentRegistration request) {
        return ApiResponse.ok(qualifications.registerStudent(request));
    }

    @PostMapping(path = "/auth/registrations/employer", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<QualificationResponse> employerRegistration(
            @Valid @RequestPart("form") QualificationRequest.EmployerRegistration request,
            @RequestPart(value = "proof", required = false) MultipartFile proof) {
        return ApiResponse.ok(qualifications.registerEmployer(request, proof));
    }

    @GetMapping("/me/qualification")
    public ApiResponse<QualificationResponse> current(@AuthenticationPrincipal SessionPrincipal actor) {
        return ApiResponse.ok(qualifications.current(actor));
    }

    @PostMapping(path = "/me/qualification/resubmit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<QualificationResponse> resubmit(@AuthenticationPrincipal SessionPrincipal actor,
                                                        @RequestPart("form") JsonNode form,
                                                        @RequestPart(value = "proof", required = false) MultipartFile proof) {
        return ApiResponse.ok(qualifications.resubmit(actor, form, proof));
    }

    @GetMapping("/qualification-applications")
    public ApiResponse<PageResponse<QualificationResponse>> list(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute QualificationQuery query) {
        return ApiResponse.ok(qualifications.list(actor, query));
    }

    @GetMapping("/qualification-applications/{applicationId}")
    public ApiResponse<QualificationResponse> detail(@AuthenticationPrincipal SessionPrincipal actor,
                                                      @PathVariable String applicationId) {
        return ApiResponse.ok(qualifications.detail(actor, applicationId));
    }

    @GetMapping("/qualification-applications/{applicationId}/proof")
    public ResponseEntity<Resource> proof(@AuthenticationPrincipal SessionPrincipal actor,
                                          @PathVariable String applicationId) {
        var proof = qualifications.proof(actor, applicationId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(proof.contentType())).contentLength(proof.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(proof.originalName(), StandardCharsets.UTF_8)
                                .build().toString())
                .body(storage.resource(proof));
    }

    @PostMapping(path = "/qualification-applications/{applicationId}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<QualificationResponse> review(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String applicationId, @Valid @RequestBody QualificationRequest.Decision decision) {
        return ApiResponse.ok(qualifications.review(actor, applicationId, decision));
    }

    @PatchMapping(path = "/qualification-applications/{applicationId}/hardship", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<QualificationResponse> updateHardship(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String applicationId, @Valid @RequestBody QualificationRequest.Hardship input) {
        return ApiResponse.ok(qualifications.updateHardship(actor, applicationId, input.recognized()));
    }

    @GetMapping("/me/profile")
    public ApiResponse<QualificationResponse.Profile> profile(@AuthenticationPrincipal SessionPrincipal actor) {
        return ApiResponse.ok(qualifications.profile(actor));
    }

    @PatchMapping(path = "/me/profile", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<QualificationResponse.Profile> updateContact(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @RequestBody QualificationRequest.Contact request) {
        return ApiResponse.ok(qualifications.updateContact(actor, request));
    }
}
