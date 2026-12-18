package com.xiaofengzhuxue.maintenance.service;

import com.xiaofengzhuxue.common.api.PageResponse;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.maintenance.dto.MaintenanceDto.*;
import org.springframework.core.io.FileSystemResource;

public interface MaintenanceService {
    RuntimeStatus status(SessionPrincipal actor);
    PageResponse<Backup> list(SessionPrincipal actor, BackupQuery query);
    Backup create(SessionPrincipal actor, CreateBackup request);
    FileSystemResource download(SessionPrincipal actor, String backupId);
    RestoreJob restore(SessionPrincipal actor, String backupId, Restore request);
    RestoreJob job(SessionPrincipal actor, String jobId);
}
