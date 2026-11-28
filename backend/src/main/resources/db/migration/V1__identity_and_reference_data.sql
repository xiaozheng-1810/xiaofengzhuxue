ALTER DATABASE CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE sys_user (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(80) COLLATE utf8mb4_bin NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'ACTIVE',
    session_version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_sys_user_username (username),
    CHECK (status IN ('ACTIVE', 'DISABLED')),
    CHECK (session_version >= 0)
);

CREATE TABLE sys_role (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    role_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    name VARCHAR(80) NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_sys_role_code (role_code),
    CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE sys_permission (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    permission_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    name VARCHAR(100) NOT NULL,
    kind VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    menu_route VARCHAR(200) NULL,
    parent_id BIGINT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_sys_permission_code (permission_code),
    FOREIGN KEY (parent_id) REFERENCES sys_permission (id),
    CHECK ((kind = 'MENU' AND menu_route IS NOT NULL) OR (kind = 'ACTION' AND menu_route IS NULL))
);

CREATE TABLE sys_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    granted_by_id BIGINT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id, role_id),
    KEY idx_sys_user_role_role_user (role_id, user_id),
    FOREIGN KEY (user_id) REFERENCES sys_user (id),
    FOREIGN KEY (role_id) REFERENCES sys_role (id),
    FOREIGN KEY (granted_by_id) REFERENCES sys_user (id)
);

CREATE TABLE sys_role_permission (
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    data_scope VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (role_id, permission_id),
    FOREIGN KEY (role_id) REFERENCES sys_role (id),
    FOREIGN KEY (permission_id) REFERENCES sys_permission (id),
    CHECK (data_scope IN ('SELF', 'OWN_UNIT', 'CAMPUS', 'NONE'))
);

CREATE TABLE sys_dict_item (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    dict_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    item_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    label VARCHAR(100) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_sys_dict_item_code (dict_code, item_code),
    KEY idx_sys_dict_item_active (dict_code, status, sort_order, id),
    CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE stored_file (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    storage_key VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
    original_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(127) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 BINARY(32) NOT NULL,
    purpose VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    uploaded_by_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_stored_file_key (storage_key),
    FOREIGN KEY (uploaded_by_id) REFERENCES sys_user (id),
    CHECK (size_bytes >= 0)
);

CREATE TABLE student (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    student_no VARCHAR(64) COLLATE utf8mb4_bin NULL,
    real_name VARCHAR(80) NOT NULL,
    college_id BIGINT NULL,
    contact VARCHAR(80) NULL,
    qualification_status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    is_hardship BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_student_user (user_id),
    UNIQUE KEY uq_student_no (student_no),
    FOREIGN KEY (user_id) REFERENCES sys_user (id),
    FOREIGN KEY (college_id) REFERENCES sys_dict_item (id),
    CHECK (qualification_status IN ('PENDING', 'APPROVED', 'RETURNED')),
    CHECK (qualification_status <> 'APPROVED' OR (student_no IS NOT NULL AND college_id IS NOT NULL)),
    CHECK (is_hardship IN (0, 1))
);

CREATE TABLE student_verification (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id BIGINT NOT NULL,
    revision_no INT NOT NULL,
    submitted_name VARCHAR(80) NOT NULL,
    submitted_student_no VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    submitted_college_id BIGINT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    submitted_at DATETIME(3) NOT NULL,
    reviewed_by_id BIGINT NULL,
    reviewed_at DATETIME(3) NULL,
    review_note VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'PENDING', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_student_verification_revision (student_id, revision_no),
    UNIQUE KEY uq_student_verification_open (student_id, open_key),
    KEY idx_student_verification_queue (status, submitted_at, id),
    FOREIGN KEY (student_id) REFERENCES student (id),
    FOREIGN KEY (submitted_college_id) REFERENCES sys_dict_item (id),
    FOREIGN KEY (reviewed_by_id) REFERENCES sys_user (id),
    CHECK (revision_no > 0),
    CHECK (status IN ('PENDING', 'APPROVED', 'RETURNED')),
    CHECK ((status = 'PENDING' AND reviewed_at IS NULL AND reviewed_by_id IS NULL)
        OR (status <> 'PENDING' AND reviewed_at IS NOT NULL AND reviewed_by_id IS NOT NULL)),
    CHECK (status <> 'RETURNED' OR (review_note IS NOT NULL AND CHAR_LENGTH(TRIM(review_note)) > 0))
);

CREATE TABLE employer_unit (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    unit_type_id BIGINT NOT NULL,
    contact_name VARCHAR(80) NOT NULL,
    contact VARCHAR(80) NOT NULL,
    qualification_status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    FOREIGN KEY (unit_type_id) REFERENCES sys_dict_item (id),
    CHECK (qualification_status IN ('PENDING', 'APPROVED', 'RETURNED'))
);

CREATE TABLE employer_member (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    unit_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_employer_member_user (user_id),
    KEY idx_employer_member_unit (unit_id, status),
    FOREIGN KEY (unit_id) REFERENCES employer_unit (id),
    FOREIGN KEY (user_id) REFERENCES sys_user (id),
    CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE unit_verification (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    unit_id BIGINT NOT NULL,
    revision_no INT NOT NULL,
    submitted_name VARCHAR(160) NOT NULL,
    submitted_unit_type_id BIGINT NOT NULL,
    submitted_contact_name VARCHAR(80) NOT NULL,
    submitted_contact VARCHAR(80) NOT NULL,
    proof_file_id BIGINT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    submitted_by_id BIGINT NOT NULL,
    submitted_at DATETIME(3) NOT NULL,
    reviewed_by_id BIGINT NULL,
    reviewed_at DATETIME(3) NULL,
    review_note VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'PENDING', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_unit_verification_revision (unit_id, revision_no),
    UNIQUE KEY uq_unit_verification_open (unit_id, open_key),
    KEY idx_unit_verification_queue (status, submitted_at, id),
    FOREIGN KEY (unit_id) REFERENCES employer_unit (id),
    FOREIGN KEY (submitted_unit_type_id) REFERENCES sys_dict_item (id),
    FOREIGN KEY (proof_file_id) REFERENCES stored_file (id),
    FOREIGN KEY (submitted_by_id) REFERENCES sys_user (id),
    FOREIGN KEY (reviewed_by_id) REFERENCES sys_user (id),
    CHECK (revision_no > 0),
    CHECK (status IN ('PENDING', 'APPROVED', 'RETURNED')),
    CHECK ((status = 'PENDING' AND reviewed_at IS NULL AND reviewed_by_id IS NULL)
        OR (status <> 'PENDING' AND reviewed_at IS NOT NULL AND reviewed_by_id IS NOT NULL)),
    CHECK (status <> 'RETURNED' OR (review_note IS NOT NULL AND CHAR_LENGTH(TRIM(review_note)) > 0))
);

CREATE TABLE user_notice (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    recipient_user_id BIGINT NOT NULL,
    event_key VARCHAR(160) COLLATE utf8mb4_bin NOT NULL,
    notice_type_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    title VARCHAR(160) NOT NULL,
    body VARCHAR(1000) NOT NULL,
    target_type_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    target_id BIGINT NOT NULL,
    read_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_user_notice_event (recipient_user_id, event_key),
    KEY idx_user_notice_inbox (recipient_user_id, created_at, id),
    KEY idx_user_notice_unread (recipient_user_id, read_at),
    FOREIGN KEY (recipient_user_id) REFERENCES sys_user (id)
);

CREATE TABLE operation_log (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    actor_user_id BIGINT NULL,
    actor_role_code VARCHAR(64) COLLATE utf8mb4_bin NULL,
    unit_id BIGINT NULL,
    action_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    target_type_code VARCHAR(64) COLLATE utf8mb4_bin NULL,
    target_id BIGINT NULL,
    trace_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    result_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    summary VARCHAR(1000) NULL,
    details_json JSON NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY idx_operation_log_actor (actor_user_id, created_at, id),
    KEY idx_operation_log_action (action_code, created_at, id),
    KEY idx_operation_log_target (target_type_code, target_id, created_at),
    KEY idx_operation_log_trace (trace_id),
    FOREIGN KEY (actor_user_id) REFERENCES sys_user (id),
    FOREIGN KEY (unit_id) REFERENCES employer_unit (id)
);

INSERT INTO sys_role (role_code, name) VALUES
    ('STUDENT', '学生'), ('EMPLOYER', '用工方'), ('CENTER', '资助管理中心'), ('ADMIN', '系统管理员');

INSERT INTO sys_permission (permission_code, name, kind, menu_route) VALUES
    ('dictionary.menu', '基础数据', 'MENU', '/dictionaries/colleges'),
    ('dictionary.read', '查询基础数据', 'ACTION', NULL),
    ('dictionary.write', '维护基础数据', 'ACTION', NULL),
    ('audit.menu', '操作日志', 'MENU', '/audit-logs'),
    ('audit.read', '查询操作日志', 'ACTION', NULL);

UPDATE sys_permission action
JOIN sys_permission menu ON action.permission_code LIKE CONCAT(SUBSTRING_INDEX(menu.permission_code, '.', 1), '.%')
SET action.parent_id = menu.id
WHERE action.kind = 'ACTION' AND menu.kind = 'MENU';

INSERT INTO sys_role_permission (role_id, permission_id, data_scope)
SELECT role.id, permission.id, 'CAMPUS'
FROM sys_role role CROSS JOIN sys_permission permission
WHERE role.role_code = 'ADMIN';

INSERT INTO sys_dict_item (dict_code, item_code, label, sort_order) VALUES
    ('UNIT_TYPE', 'SCHOOL_DEPARTMENT', '学校用工部门', 10),
    ('UNIT_TYPE', 'CAMPUS_MERCHANT', '校内商户', 20);
