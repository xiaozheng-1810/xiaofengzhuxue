CREATE TABLE work_location (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    location_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    public_token VARBINARY(32) NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_location_code (location_code),
    UNIQUE KEY uq_location_public_token (public_token),
    CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE work_location_version (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    location_id BIGINT NOT NULL,
    revision_no INT NOT NULL,
    name VARCHAR(120) NOT NULL,
    address VARCHAR(240) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_location_revision (location_id, revision_no),
    FOREIGN KEY (location_id) REFERENCES work_location (id),
    CHECK (revision_no > 0)
);

CREATE TABLE wage_rate (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    rate_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    revision_no INT NOT NULL,
    label VARCHAR(80) NOT NULL,
    hourly_rate DECIMAL(12,2) NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    configured_by_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_wage_rate_revision (rate_code, revision_no),
    FOREIGN KEY (configured_by_id) REFERENCES sys_user (id),
    CHECK (revision_no > 0 AND hourly_rate > 0),
    CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE job_post (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    unit_id BIGINT NOT NULL,
    post_no VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    title VARCHAR(160) NOT NULL,
    category_id BIGINT NOT NULL,
    description TEXT NOT NULL,
    requirements TEXT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    active_terms_id BIGINT NULL,
    published_at DATETIME(3) NULL,
    row_version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_job_post_number (post_no),
    KEY idx_job_post_public (status, category_id, id),
    KEY idx_job_post_unit (unit_id, status, id),
    FOREIGN KEY (unit_id) REFERENCES employer_unit (id),
    FOREIGN KEY (category_id) REFERENCES sys_dict_item (id),
    CHECK (status IN ('DRAFT', 'PENDING_REVIEW', 'RETURNED', 'PUBLISHED', 'UNPUBLISHED')),
    CHECK (status NOT IN ('PUBLISHED', 'UNPUBLISHED') OR active_terms_id IS NOT NULL)
);

CREATE TABLE job_terms (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id BIGINT NOT NULL,
    revision_no INT NOT NULL,
    review_type VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    location_version_id BIGINT NOT NULL,
    wage_rate_id BIGINT NULL,
    hourly_rate DECIMAL(12,2) NOT NULL,
    subsidy_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
    subsidy_rule VARCHAR(24) COLLATE utf8mb4_bin NULL,
    subsidy_min_minutes INT NULL,
    is_hardship_priority BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    proposal_snapshot_json JSON NULL,
    submitted_by_id BIGINT NULL,
    submitted_at DATETIME(3) NULL,
    reviewed_by_id BIGINT NULL,
    reviewed_at DATETIME(3) NULL,
    review_note VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'PENDING', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_job_terms_revision (post_id, revision_no),
    UNIQUE KEY uq_job_terms_owner (post_id, id),
    UNIQUE KEY uq_job_terms_open (post_id, open_key),
    KEY idx_job_terms_location (location_version_id, status, post_id),
    KEY idx_job_terms_queue (status, submitted_at, id),
    FOREIGN KEY (post_id) REFERENCES job_post (id),
    FOREIGN KEY (location_version_id) REFERENCES work_location_version (id),
    FOREIGN KEY (wage_rate_id) REFERENCES wage_rate (id),
    FOREIGN KEY (submitted_by_id) REFERENCES sys_user (id),
    FOREIGN KEY (reviewed_by_id) REFERENCES sys_user (id),
    CHECK (revision_no > 0 AND hourly_rate > 0 AND subsidy_amount >= 0),
    CHECK (review_type IN ('INITIAL', 'CHANGE')),
    CHECK (status IN ('DRAFT', 'PENDING', 'APPROVED', 'RETURNED')),
    CHECK (
        (subsidy_amount = 0 AND subsidy_rule IS NULL AND subsidy_min_minutes IS NULL)
        OR (subsidy_amount > 0 AND subsidy_rule IS NOT NULL AND (
            (subsidy_rule IN ('FULL_SHIFT', 'HAS_APPROVED_MINUTES') AND subsidy_min_minutes IS NULL)
            OR (subsidy_rule = 'MIN_APPROVED_MINUTES' AND subsidy_min_minutes IS NOT NULL AND subsidy_min_minutes > 0)
        ))
    )
);

ALTER TABLE job_post ADD FOREIGN KEY (id, active_terms_id) REFERENCES job_terms (post_id, id);

CREATE TABLE job_shift (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id BIGINT NOT NULL,
    start_at DATETIME(3) NOT NULL,
    end_at DATETIME(3) NOT NULL,
    apply_deadline_at DATETIME(3) NOT NULL,
    capacity INT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'SCHEDULED',
    cancelled_by_id BIGINT NULL,
    cancelled_at DATETIME(3) NULL,
    cancel_reason VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    KEY idx_job_shift_post_schedule (post_id, status, start_at, id),
    KEY idx_job_shift_end (status, end_at, id),
    FOREIGN KEY (post_id) REFERENCES job_post (id),
    FOREIGN KEY (cancelled_by_id) REFERENCES sys_user (id),
    CHECK (end_at > start_at AND apply_deadline_at <= start_at AND capacity > 0),
    CHECK (status IN ('SCHEDULED', 'CANCELLED'))
);

CREATE TABLE shift_application (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    shift_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    kind VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    apply_note VARCHAR(1000) NULL,
    reviewed_by_id BIGINT NULL,
    reviewed_at DATETIME(3) NULL,
    close_reason VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status IN ('PENDING', 'WAITLISTED'), 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_shift_application_open (shift_id, student_id, open_key),
    KEY idx_shift_application_queue (shift_id, status, created_at, id),
    FOREIGN KEY (shift_id) REFERENCES job_shift (id),
    FOREIGN KEY (student_id) REFERENCES student (id),
    FOREIGN KEY (reviewed_by_id) REFERENCES sys_user (id),
    CHECK (kind IN ('REGULAR', 'WAITLIST', 'TRANSFER')),
    CHECK (status IN ('PENDING', 'WAITLISTED', 'HIRED', 'REJECTED', 'WITHDRAWN', 'CLOSED'))
);

CREATE TABLE waitlist_invitation (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_id BIGINT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    invited_by_id BIGINT NOT NULL,
    invited_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    responded_at DATETIME(3) NULL,
    close_reason VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'PENDING', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_waitlist_invitation_open (application_id, open_key),
    FOREIGN KEY (application_id) REFERENCES shift_application (id),
    FOREIGN KEY (invited_by_id) REFERENCES sys_user (id),
    CHECK (expires_at > invited_at),
    CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'EXPIRED', 'CLOSED'))
);

CREATE TABLE shift_assignment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    shift_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    application_id BIGINT NOT NULL,
    terms_id BIGINT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    source_kind VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    hired_by_id BIGINT NOT NULL,
    hired_at DATETIME(3) NOT NULL,
    released_at DATETIME(3) NULL,
    release_reason VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'ACTIVE', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_shift_assignment_application (application_id),
    UNIQUE KEY uq_shift_assignment_open (shift_id, student_id, open_key),
    KEY idx_shift_assignment_capacity (shift_id, status, id),
    KEY idx_shift_assignment_conflict (student_id, status, shift_id),
    FOREIGN KEY (shift_id) REFERENCES job_shift (id),
    FOREIGN KEY (student_id) REFERENCES student (id),
    FOREIGN KEY (application_id) REFERENCES shift_application (id),
    FOREIGN KEY (terms_id) REFERENCES job_terms (id),
    FOREIGN KEY (hired_by_id) REFERENCES sys_user (id),
    CHECK (status IN ('ACTIVE', 'LEAVE_APPROVED', 'MOVED', 'CANCELLED')),
    CHECK (source_kind IN ('REGULAR', 'WAITLIST', 'TRANSFER'))
);

CREATE TABLE shift_leave_request (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    assignment_id BIGINT NOT NULL,
    request_reason VARCHAR(1000) NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    submitted_at DATETIME(3) NOT NULL,
    reviewed_by_id BIGINT NULL,
    reviewed_at DATETIME(3) NULL,
    review_note VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'PENDING', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_shift_leave_open (assignment_id, open_key),
    FOREIGN KEY (assignment_id) REFERENCES shift_assignment (id),
    FOREIGN KEY (reviewed_by_id) REFERENCES sys_user (id),
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CLOSED'))
);

CREATE TABLE shift_change_request (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    source_assignment_id BIGINT NOT NULL,
    target_shift_id BIGINT NOT NULL,
    target_assignment_id BIGINT NULL,
    requested_by_id BIGINT NOT NULL,
    request_reason VARCHAR(1000) NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    responded_at DATETIME(3) NULL,
    response_note VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status = 'PENDING', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_shift_change_open (source_assignment_id, open_key),
    UNIQUE KEY uq_shift_change_target (target_assignment_id),
    KEY idx_shift_change_target (target_shift_id, status),
    FOREIGN KEY (source_assignment_id) REFERENCES shift_assignment (id),
    FOREIGN KEY (target_shift_id) REFERENCES job_shift (id),
    FOREIGN KEY (target_assignment_id) REFERENCES shift_assignment (id),
    FOREIGN KEY (requested_by_id) REFERENCES sys_user (id),
    CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'EXPIRED', 'CLOSED'))
);

INSERT INTO sys_permission (permission_code, name, kind, menu_route) VALUES
    ('student.qualification', '维护本人在校认证', 'ACTION', NULL),
    ('employer.qualification', '维护本单位入驻申请', 'ACTION', NULL),
    ('center.qualification', '审核资格申请', 'ACTION', NULL),
    ('center.qualification.menu', '资格审核', 'MENU', '/qualifications'),
    ('employer.qualification.menu', '入驻进度', 'MENU', '/qualification'),
    ('employer.recruitment', '办理本单位招聘排班', 'ACTION', NULL),
    ('student.recruitment', '办理本人岗位报名与排班', 'ACTION', NULL),
    ('center.recruitment', '审核招聘岗位', 'ACTION', NULL),
    ('employer.posts.menu', '岗位管理', 'MENU', '/posts'),
    ('center.post-reviews.menu', '岗位审批', 'MENU', '/post-reviews'),
    ('center.rules', '维护业务规则', 'ACTION', NULL),
    ('center.rules.menu', '业务规则', 'MENU', '/business-rules'),
    ('admin.locations.menu', '工作地点', 'MENU', '/locations');

INSERT INTO sys_role_permission (role_id, permission_id, data_scope)
SELECT r.id, p.id, CASE r.role_code WHEN 'STUDENT' THEN 'SELF' WHEN 'EMPLOYER' THEN 'OWN_UNIT' ELSE 'CAMPUS' END
FROM sys_role r JOIN sys_permission p ON (
       (r.role_code = 'STUDENT' AND p.permission_code IN ('student.qualification', 'student.recruitment'))
    OR (r.role_code = 'EMPLOYER' AND p.permission_code IN (
        'employer.qualification', 'employer.qualification.menu', 'employer.recruitment', 'employer.posts.menu'))
    OR (r.role_code = 'CENTER' AND p.permission_code IN (
        'center.qualification', 'center.qualification.menu', 'center.recruitment', 'center.post-reviews.menu',
        'center.rules', 'center.rules.menu'))
    OR (r.role_code = 'ADMIN' AND p.permission_code = 'admin.locations.menu')
);
