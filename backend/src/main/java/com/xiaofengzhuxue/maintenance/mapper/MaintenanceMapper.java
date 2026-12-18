package com.xiaofengzhuxue.maintenance.mapper;

import com.xiaofengzhuxue.maintenance.entity.BackupRun;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface MaintenanceMapper {
    String COLUMNS = """
            SELECT id, operation_code, status, requested_by_id, source_backup_id, artifact_key,
                   artifact_sha256, request_note, trace_id, result_note, created_at, finished_at
            FROM backup_run
            """;
    String FILTER = " WHERE operation_code='BACKUP' AND (#{status} IS NULL OR status=#{status}) ";

    @Select(COLUMNS + FILTER + " ORDER BY created_at DESC, id DESC LIMIT #{size} OFFSET #{offset}")
    List<BackupRun> list(String status, int size, long offset);

    @Select("SELECT COUNT(*) FROM backup_run" + FILTER)
    long count(String status);

    @Select(COLUMNS + " WHERE id=#{id} AND operation_code=#{operation}")
    BackupRun find(long id, String operation);

    @Insert("""
            INSERT INTO backup_run(operation_code, status, requested_by_id, source_backup_id, request_note, trace_id)
            VALUES(#{operation}, 'QUEUED', #{actor}, #{sourceId}, #{note}, #{traceId})
            """)
    void enqueue(String operation, long actor, Long sourceId, String note, String traceId);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Select(COLUMNS + " WHERE status IN ('RUNNING','QUEUED') ORDER BY id LIMIT 1")
    BackupRun next();

    @Update("UPDATE backup_run SET status='RUNNING', started_at=UTC_TIMESTAMP(3) WHERE id=#{id} AND status='QUEUED'")
    int start(long id);

    @Update("""
            UPDATE backup_run SET status=#{status}, finished_at=UTC_TIMESTAMP(3), artifact_key=#{key},
                artifact_sha256=#{sha}, result_note=#{message} WHERE id=#{id} AND status='RUNNING'
            """)
    int finish(long id, String status, String key, String sha, String message);
}
