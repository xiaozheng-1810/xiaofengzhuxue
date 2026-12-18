package com.xiaofengzhuxue.policy.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageQuery;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.policy.dto.PolicyDto;
import com.xiaofengzhuxue.policy.service.PolicyService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class PolicyController {
    private final PolicyService policies;

    public PolicyController(PolicyService policies) {
        this.policies = policies;
    }

    @GetMapping("/help/documents")
    public ApiResponse<PageResponse<PolicyDto.Document>> available(
            @Valid @ParameterObject @ModelAttribute PageQuery page,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(policies.available(page, keyword));
    }

    @GetMapping("/help/documents/{documentId}/original")
    public ResponseEntity<Resource> original(@PathVariable String documentId) {
        var original = policies.original(documentId);
        if (original.redirect() != null) return ResponseEntity.status(302).location(original.redirect()).build();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(original.media()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(original.filename(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(original.file());
    }

    @GetMapping("/ai/sources/{chunkId}")
    public ApiResponse<PolicyDto.Chunk> source(@AuthenticationPrincipal SessionPrincipal actor,
                                               @PathVariable String chunkId) {
        return ApiResponse.ok(policies.source(chunkId));
    }

    @GetMapping("/admin/kb/documents")
    public ApiResponse<PageResponse<PolicyDto.Document>> list(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute PageQuery page,
            @RequestParam(required = false) PolicyDto.Status status, @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(policies.list(actor, page, status, keyword));
    }

    @PostMapping(value = "/admin/kb/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<PolicyDto.Document> create(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @RequestPart("metadata") PolicyDto.Input input,
            @RequestPart(value = "file", required = false) MultipartFile file) {
        return ApiResponse.ok(policies.create(actor, input, file));
    }

    @PatchMapping("/admin/kb/documents/{documentId}")
    public ApiResponse<PolicyDto.Document> update(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String documentId, @Valid @RequestBody PolicyDto.Update input) {
        return ApiResponse.ok(policies.update(actor, documentId, input));
    }

    @GetMapping("/admin/kb/documents/{documentId}/chunks")
    public ApiResponse<PageResponse<PolicyDto.Chunk>> chunks(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String documentId, @Valid @ParameterObject @ModelAttribute PageQuery page) {
        return ApiResponse.ok(policies.chunks(actor, documentId, page));
    }
}
