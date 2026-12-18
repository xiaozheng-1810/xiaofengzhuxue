package com.xiaofengzhuxue.maintenance.service.impl;

import com.xiaofengzhuxue.ai.service.AiChannels;
import com.xiaofengzhuxue.audit.service.OperationAudit;
import com.xiaofengzhuxue.common.api.*;
import com.xiaofengzhuxue.common.web.TraceFilter;
import com.xiaofengzhuxue.identity.service.SessionPrincipal;
import com.xiaofengzhuxue.maintenance.dto.MaintenanceDto.*;
import com.xiaofengzhuxue.maintenance.entity.BackupRun;
import com.xiaofengzhuxue.maintenance.mapper.MaintenanceMapper;
import com.xiaofengzhuxue.maintenance.service.MaintenanceService;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MaintenanceServiceImpl implements MaintenanceService {
    private final MaintenanceMapper mapper;
    private final OperationAudit audit;
    private final AiChannels channels;
    private final SnapshotArchive archive;

    public MaintenanceServiceImpl(MaintenanceMapper mapper, OperationAudit audit, AiChannels channels,
                                  SnapshotArchive archive) {
        this.mapper = mapper;
        this.audit = audit;
        this.channels = channels;
        this.archive = archive;
    }

    @Override
    public RuntimeStatus status(SessionPrincipal actor) {
        actor.requireAdminPermission("runtime.manage");
        var settings = channels.settings();
        return new RuntimeStatus(OffsetDateTime.now(WireValues.BUSINESS_ZONE), List.of(
                new ServiceStatus("业务服务", "UP"),
                new ServiceStatus("数据库", "UP"),
                new ServiceStatus("附件存储", archive.filesAvailable() ? "UP" : "DOWN"),
                new ServiceStatus("备份存储", archive.backupsAvailable() ? "UP" : "DOWN"),
                new ServiceStatus("隔离恢复", archive.restoreConfigured() ? "UP" : "DEGRADED")), settings);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<Backup> list(SessionPrincipal actor, BackupQuery query) {
        actor.requireAdminPermission("runtime.manage");
        String status = "READY".equals(query.getStatus()) ? "SUCCEEDED" : query.getStatus();
        var items = mapper.list(status, query.getPageSize(), query.offset()).stream()
                .map(MaintenanceServiceImpl::backup).toList();
        return new PageResponse<>(items, query.getPage(), query.getPageSize(), mapper.count(status));
    }

    @Override
    @Transactional
    public Backup create(SessionPrincipal actor, CreateBackup request) {
        actor.requireAdminPermission("runtime.manage");
        return backup(enqueue(actor, "BACKUP", null, request.note()));
    }

    @Override
    @Transactional
    public FileSystemResource download(SessionPrincipal actor, String backupId) {
        actor.requireAdminPermission("runtime.manage");
        long id = WireValues.id(backupId);
        try {
            var file = new FileSystemResource(archive.verified(ready(id)));
            audit.success(actor, "BACKUP_DOWNLOAD", "BACKUP", id);
            return file;
        } catch (RuntimeException e) {
            audit.failureOnRollback(actor, "BACKUP_DOWNLOAD", "BACKUP", id, e);
            throw e;
        }
    }

    @Override
    @Transactional
    public RestoreJob restore(SessionPrincipal actor, String backupId, Restore request) {
        actor.requireAdminPermission("runtime.manage");
        long id = WireValues.id(backupId);
        try {
            ready(id);
            if (!archive.restoreConfigured()) throw ApiException.conflict("尚未配置隔离恢复环境");
        } catch (RuntimeException e) {
            audit.failureOnRollback(actor, "RESTORE_SUBMIT", "BACKUP", id, e);
            throw e;
        }
        return job(enqueue(actor, "RESTORE", id, request.reason()));
    }

    @Override
    public RestoreJob job(SessionPrincipal actor, String jobId) {
        actor.requireAdminPermission("runtime.manage");
        var run = mapper.find(WireValues.id(jobId), "RESTORE");
        if (run == null) throw ApiException.notFound();
        return job(run);
    }

    private BackupRun ready(long id) {
        var run = mapper.find(id, "BACKUP");
        if (run == null) throw ApiException.notFound();
        if (!"SUCCEEDED".equals(run.status())) throw ApiException.conflict("备份尚未就绪");
        return run;
    }

    private BackupRun enqueue(SessionPrincipal actor, String operation, Long source, String note) {
        try {
            mapper.enqueue(operation, actor.accountId(), source, note, TraceFilter.traceId());
        } catch (DuplicateKeyException duplicate) {
            var conflict = ApiException.conflict("已有同类任务待处理，请稍后再试");
            audit.failureOnRollback(actor, operation + "_SUBMIT", "BACKUP", source, conflict);
            throw conflict;
        }
        long id = mapper.insertedId();
        audit.success(actor, operation + "_SUBMIT", operation, id);
        return mapper.find(id, operation);
    }

    private static Backup backup(BackupRun run) {
        return new Backup(Long.toString(run.id()), "SUCCEEDED".equals(run.status()) ? "READY" : run.status(),
                run.requestNote(), WireValues.responseTime(run.createdAt()), WireValues.responseTime(run.finishedAt()));
    }

    private static RestoreJob job(BackupRun run) {
        return new RestoreJob(Long.toString(run.id()), Long.toString(run.sourceBackupId()), run.status(),
                WireValues.responseTime(run.createdAt()), WireValues.responseTime(run.finishedAt()), run.resultNote());
    }
}
