package com.xiaofengzhuxue.settlement.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.settlement.dto.SettlementDto;
import com.xiaofengzhuxue.settlement.dto.SettlementQuery;
import com.xiaofengzhuxue.settlement.service.SettlementService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class SettlementController {
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private final SettlementService service;

    public SettlementController(SettlementService service) { this.service = service; }

    @GetMapping("/center/settlements")
    public ApiResponse<PageResponse<SettlementDto.Statement>> center(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute SettlementQuery query) {
        return ApiResponse.ok(service.list(actor, query, "CENTER"));
    }

    @PostMapping("/settlements/{month}/generate")
    public ApiResponse<List<SettlementDto.Batch<SettlementDto.Statement>>> generate(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String month, @Valid @RequestBody SettlementDto.Generate input) {
        return ApiResponse.ok(service.generate(actor, month, input));
    }

    @PostMapping("/center/settlements/{statementId}/supplements")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SettlementDto.Supplement> supplement(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String statementId, @Valid @RequestBody SettlementDto.SupplementInput input) {
        return ApiResponse.ok(service.supplement(actor, statementId, input));
    }

    @PostMapping("/settlements/{month}/publish")
    public ApiResponse<List<SettlementDto.Batch<SettlementDto.Publication>>> publish(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String month, @Valid @RequestBody SettlementDto.Publish input) {
        return ApiResponse.ok(service.publish(actor, month, input));
    }

    @PostMapping("/settlements/{month}/finalize")
    public ApiResponse<List<SettlementDto.Batch<SettlementDto.Finalized>>> finish(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String month, @Valid @RequestBody SettlementDto.Finalize input) {
        return ApiResponse.ok(service.finalize(actor, month, input));
    }

    @GetMapping("/me/settlements")
    public ApiResponse<PageResponse<SettlementDto.Statement>> mine(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute SettlementQuery query) {
        return ApiResponse.ok(service.list(actor, query, "STUDENT"));
    }

    @GetMapping("/employer/settlements")
    public ApiResponse<PageResponse<SettlementDto.Statement>> employer(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute SettlementQuery query) {
        return ApiResponse.ok(service.list(actor, query, "EMPLOYER"));
    }

    @GetMapping("/settlement-statements/{statementId}")
    public ApiResponse<SettlementDto.Statement> statement(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String statementId) {
        return ApiResponse.ok(service.statement(actor, statementId));
    }

    @PostMapping("/appeals")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SettlementDto.Appeal> submitAppeal(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @RequestBody SettlementDto.SubmitAppeal input) {
        return ApiResponse.ok(service.submitAppeal(actor, input));
    }

    @GetMapping("/appeals")
    public ApiResponse<PageResponse<SettlementDto.Appeal>> appeals(@AuthenticationPrincipal SessionPrincipal actor,
            @Valid @ParameterObject @ModelAttribute SettlementQuery query) {
        return ApiResponse.ok(service.appeals(actor, query));
    }

    @GetMapping("/appeals/{appealId}")
    public ApiResponse<SettlementDto.Appeal> appeal(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String appealId) {
        return ApiResponse.ok(service.appeal(actor, appealId));
    }

    @PostMapping("/appeals/{appealId}/unit-review")
    public ApiResponse<SettlementDto.Appeal> review(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String appealId, @Valid @RequestBody SettlementDto.UnitReview input) {
        return ApiResponse.ok(service.unitReview(actor, appealId, input));
    }

    @PostMapping("/appeals/{appealId}/decision")
    public ApiResponse<SettlementDto.Appeal> decision(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String appealId, @Valid @RequestBody SettlementDto.Decide input) {
        return ApiResponse.ok(service.decide(actor, appealId, input));
    }

    @GetMapping(path = "/settlements/{month}/export", produces = XLSX)
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal SessionPrincipal actor,
            @PathVariable String month, @RequestParam(required=false) String unitId) {
        byte[] bytes = service.export(actor, month, unitId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(XLSX)).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("定稿清单-" + month + ".xlsx", StandardCharsets.UTF_8).build().toString())
                .body(bytes);
    }
}
