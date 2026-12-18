package com.xiaofengzhuxue.maintenance.service.impl;

import com.xiaofengzhuxue.audit.mapper.OperationLogMapper;
import com.xiaofengzhuxue.common.api.ApiException;
import com.xiaofengzhuxue.maintenance.entity.BackupRun;
import com.xiaofengzhuxue.maintenance.mapper.MaintenanceMapper;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class MaintenanceWorker {
    private static final Logger log = LoggerFactory.getLogger(MaintenanceWorker.class);
    private final AtomicBoolean busy = new AtomicBoolean();
    private final DataSource source;
    private final MaintenanceMapper mapper;
    private final OperationLogMapper audit;
    private final SnapshotArchive archive;
    private final TransactionTemplate write;

    MaintenanceWorker(DataSource source, MaintenanceMapper mapper, OperationLogMapper audit,
                      SnapshotArchive archive, PlatformTransactionManager transactions) {
        this.source = source;
        this.mapper = mapper;
        this.audit = audit;
        this.archive = archive;
        this.write = new TransactionTemplate(transactions);
    }

    @Scheduled(fixedDelay = 2000)
    void poll() {
        // Keep the shared scheduler free for attendance and other time-sensitive jobs.
        if (busy.get() || mapper.next() == null || !busy.compareAndSet(false, true)) return;
        Thread.startVirtualThread(() -> {
            try {
                processNext();
            } catch (Exception e) {
                log.error("运行维护队列处理失败，错误类型 {}", e.getClass().getSimpleName());
            } finally {
                busy.set(false);
            }
        });
    }

    private void processNext() throws Exception {
        // A session lock spans the file I/O without locking any business rows. Re-read
        // the queue after acquiring it to handle multiple service instances.
        try (var db = source.getConnection(); var sql = db.createStatement()) {
            try (var lock = sql.executeQuery("SELECT GET_LOCK(CONCAT('xf:queue:',MD5(DATABASE())),0)")) {
                if (!lock.next() || lock.getInt(1) != 1) return;
            }
            try {
                BackupRun run = mapper.next();
                if (run == null) return;
                if ("RUNNING".equals(run.status())) {
                    // A previous worker lost its session. Never replay a partial restore.
                    finish(run, "FAILED", new SnapshotArchive.Result(null, null, "任务中断，请核对隔离环境后重新提交"));
                } else if (mapper.start(run.id()) == 1) {
                    execute(run);
                }
            } finally {
                sql.execute("SELECT RELEASE_LOCK(CONCAT('xf:queue:',MD5(DATABASE())))");
            }
        }
    }

    private void execute(BackupRun run) {
        SnapshotArchive.Result result;
        try {
            result = switch (run.operationCode()) {
                case "BACKUP" -> archive.create();
                case "RESTORE" -> archive.restore(run, mapper.find(run.sourceBackupId(), "BACKUP"));
                default -> throw new IllegalStateException();
            };
        } catch (Exception e) {
            log.warn("运行维护任务 {} 失败，追踪编号 {}，错误类型 {}",
                    run.id(), run.traceId(), e.getClass().getSimpleName());
            String message = e instanceof ApiException api ? api.getMessage() : "任务失败，请检查数据库、文件及校验结果";
            finish(run, "FAILED", new SnapshotArchive.Result(null, null, message));
            return;
        }
        finish(run, "SUCCEEDED", result);
    }

    private void finish(BackupRun run, String status, SnapshotArchive.Result result) {
        write.executeWithoutResult(tx -> {
            if (mapper.finish(run.id(), status, result.key(), result.sha(), result.message()) != 1) {
                throw new IllegalStateException("Maintenance task status changed");
            }
            audit.insert(run.requestedById(), "ADMIN", null, run.operationCode() + "_FINISH",
                    run.operationCode(), run.id(), run.traceId(),
                    "SUCCEEDED".equals(status) ? "OK" : "FAILED", result.message());
        });
        try {
            archive.journal(run, status);
        } catch (IOException e) {
            log.error("维护任务 {} 已写入数据库，备份目录运行记录写入失败", run.id());
        }
    }
}
