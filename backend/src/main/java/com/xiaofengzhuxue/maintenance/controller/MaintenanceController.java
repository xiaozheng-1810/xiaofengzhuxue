package com.xiaofengzhuxue.maintenance.controller;

import com.xiaofengzhuxue.common.api.*;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.maintenance.dto.MaintenanceDto.*;
import com.xiaofengzhuxue.maintenance.service.MaintenanceService;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class MaintenanceController {
    private final MaintenanceService service;

    public MaintenanceController(MaintenanceService service) {
        this.service = service;
    }

    @GetMapping("/runtime/status")
    public ApiResponse<RuntimeStatus> status(@AuthenticationPrincipal SessionPrincipal actor) {
        return ApiResponse.ok(service.status(actor));
    }

    @GetMapping("/backups")
    public ApiResponse<PageResponse<Backup>> list(@AuthenticationPrincipal SessionPrincipal actor,
                                                  @Valid @ParameterObject @ModelAttribute BackupQuery query) {
        return ApiResponse.ok(service.list(actor, query));
    }

    @PostMapping("/backups")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Backup> create(@AuthenticationPrincipal SessionPrincipal actor,
                                      @Valid @RequestBody CreateBackup request) {
        return ApiResponse.ok(service.create(actor, request));
    }

    @GetMapping(value = "/backups/{backupId}/file", produces = "application/zip")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal SessionPrincipal actor,
                                              @PathVariable String backupId) {
        var file = service.download(actor, backupId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''backup-" + backupId + ".zip")
                .cacheControl(CacheControl.noStore()).body(file);
    }

    @PostMapping("/backups/{backupId}/restore")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<RestoreJob> restore(@AuthenticationPrincipal SessionPrincipal actor,
                                           @PathVariable String backupId, @Valid @RequestBody Restore request) {
        return ApiResponse.ok(service.restore(actor, backupId, request));
    }

    @GetMapping("/restore-jobs/{jobId}")
    public ApiResponse<RestoreJob> job(@AuthenticationPrincipal SessionPrincipal actor, @PathVariable String jobId) {
        return ApiResponse.ok(service.job(actor, jobId));
    }
}
