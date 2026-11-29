CREATE TABLE monthly_hour_limit (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    effective_month DATE NOT NULL,
    limit_minutes INT NOT NULL,
    configured_by_id BIGINT NOT NULL,
    change_reason VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_hour_limit_month (effective_month),
    FOREIGN KEY (configured_by_id) REFERENCES sys_user (id),
    CHECK (DAYOFMONTH(effective_month) = 1 AND limit_minutes > 0)
);

CREATE TABLE student_month (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id BIGINT NOT NULL,
    work_month DATE NOT NULL,
    limit_rule_id BIGINT NULL,
    limit_minutes INT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_student_month (student_id, work_month),
    FOREIGN KEY (student_id) REFERENCES student (id),
    FOREIGN KEY (limit_rule_id) REFERENCES monthly_hour_limit (id),
    CHECK (DAYOFMONTH(work_month) = 1),
    CHECK ((limit_rule_id IS NULL AND limit_minutes IS NULL) OR (limit_rule_id IS NOT NULL AND limit_minutes > 0))
);

CREATE TABLE attendance_case (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    assignment_id BIGINT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'PENDING',
    verified_in_at DATETIME(3) NULL,
    verified_out_at DATETIME(3) NULL,
    is_late BOOLEAN NOT NULL DEFAULT FALSE,
    is_early_leave BOOLEAN NOT NULL DEFAULT FALSE,
    is_missing_in BOOLEAN NOT NULL DEFAULT FALSE,
    is_missing_out BOOLEAN NOT NULL DEFAULT FALSE,
    resolved_by_id BIGINT NULL,
    resolved_at DATETIME(3) NULL,
    resolution_reason VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_attendance_assignment (assignment_id),
    FOREIGN KEY (assignment_id) REFERENCES shift_assignment (id),
    FOREIGN KEY (resolved_by_id) REFERENCES sys_user (id),
    CHECK (status IN ('PENDING', 'PARTIAL', 'NEEDS_REVIEW', 'VERIFIED', 'NO_SHOW', 'VOID')),
    CHECK (verified_in_at IS NULL OR verified_out_at IS NULL OR verified_in_at < verified_out_at),
    CHECK (status <> 'VERIFIED' OR (verified_in_at IS NOT NULL AND verified_out_at IS NOT NULL)),
    CHECK (status <> 'NO_SHOW' OR (resolved_by_id IS NOT NULL AND resolved_at IS NOT NULL)),
    CHECK (is_late IN (0, 1) AND is_early_leave IN (0, 1) AND is_missing_in IN (0, 1) AND is_missing_out IN (0, 1))
);

CREATE TABLE attendance_punch (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    attendance_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    action VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    punched_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_punch_action (attendance_id, action),
    FOREIGN KEY (attendance_id) REFERENCES attendance_case (id),
    FOREIGN KEY (location_id) REFERENCES work_location (id),
    CHECK (action IN ('CHECK_IN', 'CHECK_OUT'))
);

CREATE TABLE attendance_request (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_id BIGINT NOT NULL,
    request_uuid BINARY(16) NOT NULL,
    request_sha256 BINARY(32) NOT NULL,
    punch_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_attendance_request (student_id, request_uuid),
    FOREIGN KEY (student_id) REFERENCES student (id),
    FOREIGN KEY (punch_id) REFERENCES attendance_punch (id)
);

CREATE TABLE attendance_correction (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    attendance_id BIGINT NOT NULL,
    submitted_by_id BIGINT NOT NULL,
    action VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    occurred_at DATETIME(3) NOT NULL,
    request_reason VARCHAR(1000) NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    submitted_at DATETIME(3) NOT NULL,
    reviewed_by_id BIGINT NULL,
    reviewed_at DATETIME(3) NULL,
    review_note VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'PENDING', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_attendance_correction_open (attendance_id, action, open_key),
    KEY idx_attendance_correction_queue (status, created_at, id),
    FOREIGN KEY (attendance_id) REFERENCES attendance_case (id),
    FOREIGN KEY (submitted_by_id) REFERENCES sys_user (id),
    FOREIGN KEY (reviewed_by_id) REFERENCES sys_user (id),
    CHECK (action IN ('CHECK_IN', 'CHECK_OUT')),
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);

CREATE TABLE work_hour (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    assignment_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    unit_id BIGINT NOT NULL,
    work_month DATE NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_work_hour_assignment_month (assignment_id, work_month),
    KEY idx_work_hour_student_month (student_id, work_month, id),
    KEY idx_work_hour_unit_month (unit_id, work_month, id),
    FOREIGN KEY (assignment_id) REFERENCES shift_assignment (id),
    FOREIGN KEY (unit_id) REFERENCES employer_unit (id),
    FOREIGN KEY (student_id, work_month) REFERENCES student_month (student_id, work_month)
);

CREATE TABLE work_hour_revision (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    work_hour_id BIGINT NOT NULL,
    revision_no INT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    verified_in_at DATETIME(3) NULL,
    verified_out_at DATETIME(3) NULL,
    base_minutes INT NOT NULL DEFAULT 0,
    requested_extra_minutes INT NOT NULL DEFAULT 0,
    verified_extra_minutes INT NOT NULL DEFAULT 0,
    student_confirmed_minutes INT NULL,
    unit_audited_minutes INT NULL,
    actual_minutes INT NOT NULL DEFAULT 0,
    payable_minutes INT NULL,
    verified_at DATETIME(3) NULL,
    locked_by_id BIGINT NULL,
    locked_at DATETIME(3) NULL,
    lock_type VARCHAR(16) COLLATE utf8mb4_bin NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status <> 'LOCKED', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_work_revision_number (work_hour_id, revision_no),
    UNIQUE KEY uq_work_revision_open (work_hour_id, open_key),
    KEY idx_work_revision_queue (status, work_hour_id, revision_no),
    FOREIGN KEY (work_hour_id) REFERENCES work_hour (id),
    FOREIGN KEY (locked_by_id) REFERENCES sys_user (id),
    CHECK (status IN ('PENDING_STUDENT', 'PENDING_UNIT', 'PENDING_CENTER', 'DISPUTED', 'OVERTIME_PENDING', 'LOCKED')),
    CHECK (revision_no > 0 AND base_minutes >= 0 AND requested_extra_minutes >= 0 AND verified_extra_minutes >= 0),
    CHECK (actual_minutes = base_minutes + verified_extra_minutes),
    CHECK (student_confirmed_minutes IS NULL OR student_confirmed_minutes >= 0),
    CHECK (unit_audited_minutes IS NULL OR unit_audited_minutes >= 0),
    CHECK (payable_minutes IS NULL OR payable_minutes BETWEEN 0 AND actual_minutes),
    CHECK (status <> 'LOCKED' OR (
        locked_by_id IS NOT NULL AND locked_at IS NOT NULL AND payable_minutes IS NOT NULL
        AND lock_type IS NOT NULL AND lock_type IN ('NORMAL', 'OVERTIME')
    ))
);

CREATE TABLE work_hour_objection (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    work_revision_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    request_reason VARCHAR(1000) NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    submitted_at DATETIME(3) NOT NULL,
    handled_by_id BIGINT NULL,
    handled_at DATETIME(3) NULL,
    handle_note VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'PENDING', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_work_objection_open (work_revision_id, open_key),
    FOREIGN KEY (work_revision_id) REFERENCES work_hour_revision (id),
    FOREIGN KEY (student_id) REFERENCES student (id),
    FOREIGN KEY (handled_by_id) REFERENCES sys_user (id),
    CHECK (status IN ('PENDING', 'RESOLVED'))
);

CREATE TABLE work_base_segment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    work_revision_id BIGINT NOT NULL,
    start_at DATETIME(3) NOT NULL,
    end_at DATETIME(3) NOT NULL,
    source_kind VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    objection_id BIGINT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_work_base_segment (work_revision_id, start_at, end_at),
    FOREIGN KEY (work_revision_id) REFERENCES work_hour_revision (id),
    FOREIGN KEY (objection_id) REFERENCES work_hour_objection (id),
    CHECK (end_at > start_at)
);

CREATE TABLE work_review_event (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    work_revision_id BIGINT NOT NULL,
    action_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    actor_user_id BIGINT NOT NULL,
    result_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    event_at DATETIME(3) NOT NULL,
    review_note VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY idx_work_review_history (work_revision_id, event_at, id),
    FOREIGN KEY (work_revision_id) REFERENCES work_hour_revision (id),
    FOREIGN KEY (actor_user_id) REFERENCES sys_user (id)
);

CREATE TABLE work_extra_request (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    assignment_id BIGINT NOT NULL,
    submitted_by_id BIGINT NOT NULL,
    start_at DATETIME(3) NOT NULL,
    end_at DATETIME(3) NOT NULL,
    request_reason VARCHAR(1000) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (assignment_id) REFERENCES shift_assignment (id),
    FOREIGN KEY (submitted_by_id) REFERENCES sys_user (id),
    CHECK (end_at > start_at)
);

CREATE TABLE work_extra_review (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    extra_request_id BIGINT NOT NULL,
    work_revision_id BIGINT NOT NULL,
    reviewer_user_id BIGINT NOT NULL,
    review_stage VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    result_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    reviewed_at DATETIME(3) NOT NULL,
    review_note VARCHAR(1000) NULL,
    reviewed_intervals_json JSON NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (extra_request_id) REFERENCES work_extra_request (id),
    FOREIGN KEY (work_revision_id) REFERENCES work_hour_revision (id),
    FOREIGN KEY (reviewer_user_id) REFERENCES sys_user (id),
    CHECK (review_stage IN ('UNIT', 'CENTER'))
);

CREATE TABLE work_extra_segment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    extra_request_id BIGINT NOT NULL,
    work_revision_id BIGINT NOT NULL,
    start_at DATETIME(3) NOT NULL,
    end_at DATETIME(3) NOT NULL,
    requested_minutes INT NOT NULL,
    verified_minutes INT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_work_extra_segment (extra_request_id, work_revision_id, start_at, end_at),
    FOREIGN KEY (extra_request_id) REFERENCES work_extra_request (id),
    FOREIGN KEY (work_revision_id) REFERENCES work_hour_revision (id),
    CHECK (end_at > start_at AND requested_minutes >= 0),
    CHECK (verified_minutes IS NULL OR verified_minutes BETWEEN 0 AND requested_minutes)
);

CREATE TABLE overtime_case (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    student_month_id BIGINT NOT NULL,
    unit_id BIGINT NOT NULL,
    round_no INT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    submitted_by_id BIGINT NULL,
    submitted_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_overtime_case_round (student_month_id, unit_id, round_no),
    FOREIGN KEY (student_month_id) REFERENCES student_month (id),
    FOREIGN KEY (unit_id) REFERENCES employer_unit (id),
    FOREIGN KEY (submitted_by_id) REFERENCES sys_user (id),
    CHECK (round_no > 0 AND status IN ('PENDING', 'SUBMITTED'))
);

CREATE TABLE overtime_decision (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    case_id BIGINT NOT NULL,
    work_revision_id BIGINT NOT NULL,
    decided_by_id BIGINT NOT NULL,
    decided_at DATETIME(3) NOT NULL,
    actual_minutes INT NOT NULL,
    final_payable_minutes INT NOT NULL,
    approved_excess_minutes INT NOT NULL,
    policy_note VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_overtime_decision_revision (work_revision_id),
    FOREIGN KEY (case_id) REFERENCES overtime_case (id),
    FOREIGN KEY (work_revision_id) REFERENCES work_hour_revision (id),
    FOREIGN KEY (decided_by_id) REFERENCES sys_user (id),
    CHECK (approved_excess_minutes BETWEEN 0 AND final_payable_minutes AND final_payable_minutes <= actual_minutes),
    CHECK (approved_excess_minutes = 0 OR (policy_note IS NOT NULL AND CHAR_LENGTH(TRIM(policy_note)) > 0))
);

INSERT INTO sys_permission (permission_code, name, kind, menu_route) VALUES
    ('student.attendance', '办理本人考勤', 'ACTION', NULL),
    ('student.work-hours', '确认本人工时', 'ACTION', NULL),
    ('employer.attendance', '核实本单位考勤', 'ACTION', NULL),
    ('employer.work-hours', '审核本单位工时', 'ACTION', NULL),
    ('employer.attendance.menu', '现场考勤', 'MENU', '/attendance'),
    ('employer.work-hours.menu', '工时审核', 'MENU', '/work-hours'),
    ('center.work-hours', '复核工时', 'ACTION', NULL),
    ('center.work-hours.menu', '工时复核', 'MENU', '/work-hours');

INSERT INTO sys_role_permission (role_id, permission_id, data_scope)
SELECT r.id, p.id, CASE r.role_code WHEN 'STUDENT' THEN 'SELF' WHEN 'EMPLOYER' THEN 'OWN_UNIT' ELSE 'CAMPUS' END
FROM sys_role r JOIN sys_permission p ON (
       (r.role_code = 'STUDENT' AND p.permission_code IN ('student.attendance', 'student.work-hours'))
    OR (r.role_code = 'EMPLOYER' AND p.permission_code IN ('employer.attendance', 'employer.work-hours',
         'employer.attendance.menu', 'employer.work-hours.menu'))
    OR (r.role_code = 'CENTER' AND p.permission_code IN ('center.work-hours', 'center.work-hours.menu'))
);
