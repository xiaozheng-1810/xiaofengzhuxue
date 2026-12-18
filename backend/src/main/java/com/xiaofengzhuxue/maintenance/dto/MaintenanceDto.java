package com.xiaofengzhuxue.maintenance.dto;

import com.xiaofengzhuxue.ai.dto.AiDto;
import com.xiaofengzhuxue.common.api.PageQuery;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public final class MaintenanceDto {
    private MaintenanceDto() {}

    public record RuntimeStatus(OffsetDateTime checkedAt, List<ServiceStatus> services, AiDto.Settings ai) {}
    public record ServiceStatus(String name, String status) {}
    public record CreateBackup(@Size(max = 500) String note) {}
    public record Restore(@NotBlank @Size(max = 500) String reason) {}
    public record Backup(String backupId, String status, String note, OffsetDateTime createdAt,
                         OffsetDateTime finishedAt) {}
    public record RestoreJob(String jobId, String backupId, String status, OffsetDateTime submittedAt,
                             OffsetDateTime finishedAt, String message) {}

    public static class BackupQuery extends PageQuery {
        @Pattern(regexp = "QUEUED|RUNNING|READY|FAILED", message = "备份状态无效")
        private String status;
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }
}
