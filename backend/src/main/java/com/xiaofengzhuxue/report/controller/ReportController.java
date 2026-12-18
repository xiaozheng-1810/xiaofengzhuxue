package com.xiaofengzhuxue.report.controller;

import com.xiaofengzhuxue.common.api.ApiResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.report.dto.ReportDto.Report;
import com.xiaofengzhuxue.report.dto.ReportQuery;
import com.xiaofengzhuxue.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports/{reportType}")
public class ReportController {
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping
    @Operation(summary = "查询业务报表", description = "限具备结算权限的资助管理中心经办人。")
    public ApiResponse<Report> query(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String reportType,
            @Valid @ModelAttribute @ParameterObject ReportQuery query) {
        return ApiResponse.ok(reports.query(actor, reportType, query));
    }

    @GetMapping(value = "/export", produces = XLSX)
    @Operation(summary = "导出业务报表", description = "按中心当前筛选范围导出 XLSX，并写入审计。")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String reportType,
            @Valid @ModelAttribute @ParameterObject ReportQuery query) {
        byte[] file = reports.export(actor, reportType, query);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(XLSX))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(reportType + ".xlsx", java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(file);
    }
}
