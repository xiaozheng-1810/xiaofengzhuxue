INSERT INTO sys_permission (permission_code, name, kind, menu_route) VALUES
    ('runtime.manage', '运行状态与备份恢复', 'ACTION', NULL),
    ('runtime.menu', '运行维护', 'MENU', '/runtime');

INSERT INTO sys_role_permission (role_id, permission_id, data_scope)
SELECT r.id, p.id, 'CAMPUS'
FROM sys_role r JOIN sys_permission p ON p.permission_code IN ('runtime.manage', 'runtime.menu')
WHERE r.role_code = 'ADMIN';

ALTER TABLE backup_run
    ADD COLUMN request_note VARCHAR(500) NULL,
    ADD COLUMN trace_id VARCHAR(64) NULL,
    ADD COLUMN artifact_sha256 CHAR(64) NULL,
    ADD COLUMN active_operation VARCHAR(64) GENERATED ALWAYS AS
        (IF(status IN ('QUEUED', 'RUNNING'), operation_code, NULL)) STORED,
    ADD UNIQUE KEY uq_backup_active_operation (active_operation),
    ADD KEY idx_backup_list (operation_code, created_at, id);
