CREATE TABLE publication_policy (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    duration_hours INT NOT NULL,
    configured_by_id BIGINT NULL,
    configured_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (configured_by_id) REFERENCES sys_user (id),
    CHECK (duration_hours > 0)
);

INSERT INTO publication_policy (duration_hours, configured_at) VALUES (72, UTC_TIMESTAMP(3));

CREATE TABLE settlement_bill (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    bill_no VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    student_id BIGINT NOT NULL,
    work_month DATE NOT NULL,
    student_name_snapshot VARCHAR(80) NOT NULL,
    student_no_snapshot VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    generated_by_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_settlement_bill_no (bill_no),
    UNIQUE KEY uq_settlement_student_month (student_id, work_month),
    KEY idx_settlement_month (work_month, id),
    FOREIGN KEY (student_id, work_month) REFERENCES student_month (student_id, work_month),
    FOREIGN KEY (generated_by_id) REFERENCES sys_user (id)
);

CREATE TABLE settlement_posting (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    bill_id BIGINT NOT NULL,
    sequence_no INT NOT NULL,
    kind VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    created_by_id BIGINT NOT NULL,
    supplement_reason VARCHAR(1000) NULL,
    publication_policy_id BIGINT NULL,
    duration_hours INT NULL,
    published_by_id BIGINT NULL,
    published_at DATETIME(3) NULL,
    appeal_deadline_at DATETIME(3) NULL,
    finalized_by_id BIGINT NULL,
    finalized_at DATETIME(3) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status <> 'FINALIZED', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_settlement_posting_number (bill_id, sequence_no),
    UNIQUE KEY uq_settlement_posting_open (bill_id, open_key),
    KEY idx_settlement_posting_deadline (status, appeal_deadline_at, id),
    FOREIGN KEY (bill_id) REFERENCES settlement_bill (id),
    FOREIGN KEY (created_by_id) REFERENCES sys_user (id),
    FOREIGN KEY (publication_policy_id) REFERENCES publication_policy (id),
    FOREIGN KEY (published_by_id) REFERENCES sys_user (id),
    FOREIGN KEY (finalized_by_id) REFERENCES sys_user (id),
    CHECK ((kind = 'ORIGINAL' AND sequence_no = 1) OR
           (kind = 'SUPPLEMENT' AND sequence_no > 1 AND supplement_reason IS NOT NULL)),
    CHECK (status IN ('DRAFT', 'PUBLISHED', 'FINALIZED')),
    CHECK (status = 'DRAFT' OR (duration_hours > 0 AND published_at IS NOT NULL AND published_by_id IS NOT NULL
                              AND appeal_deadline_at > published_at)),
    CHECK (status <> 'FINALIZED' OR (finalized_at IS NOT NULL AND finalized_by_id IS NOT NULL))
);

CREATE TABLE settlement_item (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    posting_id BIGINT NOT NULL,
    unit_id BIGINT NOT NULL,
    post_id BIGINT NOT NULL,
    unit_name_snapshot VARCHAR(160) NOT NULL,
    post_title_snapshot VARCHAR(160) NOT NULL,
    hourly_rate DECIMAL(12,2) NOT NULL,
    payable_minutes INT NOT NULL,
    wage_amount DECIMAL(12,2) NOT NULL,
    subsidy_amount DECIMAL(12,2) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_settlement_item_post_rate (posting_id, post_id, hourly_rate),
    KEY idx_settlement_item_unit (unit_id, posting_id, id),
    FOREIGN KEY (posting_id) REFERENCES settlement_posting (id),
    FOREIGN KEY (unit_id) REFERENCES employer_unit (id),
    FOREIGN KEY (post_id) REFERENCES job_post (id),
    CHECK (hourly_rate > 0)
);

CREATE TABLE settlement_appeal (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    request_reason VARCHAR(1000) NOT NULL,
    submitted_at DATETIME(3) NOT NULL,
    unit_reviewed_by_id BIGINT NULL,
    unit_reviewed_at DATETIME(3) NULL,
    unit_review_note VARCHAR(1000) NULL,
    decided_by_id BIGINT NULL,
    decided_at DATETIME(3) NULL,
    decision_code VARCHAR(64) COLLATE utf8mb4_bin NULL,
    decision_note VARCHAR(1000) NULL,
    open_key TINYINT GENERATED ALWAYS AS (IF(status <> 'DECIDED', 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_settlement_appeal_open (item_id, open_key),
    FOREIGN KEY (item_id) REFERENCES settlement_item (id),
    FOREIGN KEY (student_id) REFERENCES student (id),
    FOREIGN KEY (unit_reviewed_by_id) REFERENCES sys_user (id),
    FOREIGN KEY (decided_by_id) REFERENCES sys_user (id),
    CHECK (status IN ('PENDING_UNIT', 'PENDING_CENTER', 'DECIDED')),
    CHECK (decision_code IS NULL OR decision_code IN ('UPHOLD', 'ADJUST'))
);

CREATE TABLE settlement_adjustment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    appeal_id BIGINT NOT NULL,
    before_json JSON NOT NULL,
    after_json JSON NOT NULL,
    delta_amount DECIMAL(12,2) NOT NULL,
    decision_reason VARCHAR(1000) NOT NULL,
    decided_by_id BIGINT NOT NULL,
    decided_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_settlement_adjustment_appeal (appeal_id),
    FOREIGN KEY (appeal_id) REFERENCES settlement_appeal (id),
    FOREIGN KEY (decided_by_id) REFERENCES sys_user (id)
);

CREATE TABLE settlement_work_source (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL,
    work_revision_id BIGINT NOT NULL,
    adjustment_id BIGINT NULL,
    previous_source_id BIGINT NULL,
    included_minutes INT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_settlement_work_revision (work_revision_id),
    FOREIGN KEY (item_id) REFERENCES settlement_item (id),
    FOREIGN KEY (work_revision_id) REFERENCES work_hour_revision (id),
    FOREIGN KEY (adjustment_id) REFERENCES settlement_adjustment (id),
    FOREIGN KEY (previous_source_id) REFERENCES settlement_work_source (id)
);

CREATE TABLE settlement_subsidy_source (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL,
    assignment_id BIGINT NOT NULL,
    entry_no INT NOT NULL,
    adjustment_id BIGINT NULL,
    subsidy_rule VARCHAR(24) COLLATE utf8mb4_bin NOT NULL,
    subsidy_min_minutes INT NULL,
    subsidy_delta_amount DECIMAL(12,2) NOT NULL,
    base_key TINYINT GENERATED ALWAYS AS (IF(adjustment_id IS NULL, 1, NULL)) STORED,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_subsidy_source_number (assignment_id, entry_no),
    UNIQUE KEY uq_subsidy_adjustment (assignment_id, adjustment_id),
    UNIQUE KEY uq_subsidy_base (assignment_id, base_key),
    FOREIGN KEY (item_id) REFERENCES settlement_item (id),
    FOREIGN KEY (assignment_id) REFERENCES shift_assignment (id),
    FOREIGN KEY (adjustment_id) REFERENCES settlement_adjustment (id),
    CHECK (entry_no > 0),
    CHECK ((subsidy_rule IN ('FULL_SHIFT', 'HAS_APPROVED_MINUTES') AND subsidy_min_minutes IS NULL)
        OR (subsidy_rule = 'MIN_APPROVED_MINUTES' AND subsidy_min_minutes IS NOT NULL AND subsidy_min_minutes > 0))
);

CREATE TABLE backup_run (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    operation_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    status VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    requested_by_id BIGINT NOT NULL,
    source_backup_id BIGINT NULL,
    artifact_key VARCHAR(255) NULL,
    started_at DATETIME(3) NULL,
    finished_at DATETIME(3) NULL,
    result_note VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (requested_by_id) REFERENCES sys_user (id),
    FOREIGN KEY (source_backup_id) REFERENCES backup_run (id),
    CHECK (status IN ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED'))
);

INSERT INTO sys_permission (permission_code, name, kind, menu_route) VALUES
    ('student.settlement', '查看本人结算与提交申诉', 'ACTION', NULL),
    ('employer.settlement', '核实和导出本单位结算', 'ACTION', NULL),
    ('employer.settlement.menu', '本单位结算', 'MENU', '/settlements'),
    ('center.settlement', '办理结算、公示、申诉与定稿', 'ACTION', NULL),
    ('center.settlement.menu', '结算与公示', 'MENU', '/settlements');

INSERT INTO sys_role_permission (role_id, permission_id, data_scope)
SELECT r.id, p.id, CASE r.role_code WHEN 'STUDENT' THEN 'SELF' WHEN 'EMPLOYER' THEN 'OWN_UNIT' ELSE 'CAMPUS' END
FROM sys_role r JOIN sys_permission p ON (
       (r.role_code = 'STUDENT' AND p.permission_code = 'student.settlement')
    OR (r.role_code = 'EMPLOYER' AND p.permission_code IN ('employer.settlement', 'employer.settlement.menu'))
    OR (r.role_code = 'CENTER' AND p.permission_code IN ('center.settlement', 'center.settlement.menu'))
);

DELIMITER //

CREATE TRIGGER trg_work_hour_revision_update_freeze BEFORE UPDATE ON work_hour_revision
FOR EACH ROW
BEGIN
    IF OLD.status = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work hours are immutable';
    END IF;
END//
CREATE TRIGGER trg_settlement_item_update_freeze BEFORE UPDATE ON settlement_item
FOR EACH ROW
BEGIN
    IF (SELECT status FROM settlement_posting WHERE id = OLD.posting_id) <> 'DRAFT' OR (SELECT status FROM settlement_posting WHERE id = NEW.posting_id) <> 'DRAFT' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Published settlement items are immutable';
    END IF;
END//
CREATE TRIGGER trg_settlement_work_source_update_freeze BEFORE UPDATE ON settlement_work_source
FOR EACH ROW
BEGIN
    IF (SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=OLD.item_id) <> 'DRAFT' OR (SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=NEW.item_id) <> 'DRAFT' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Published settlement sources are immutable';
    END IF;
END//
CREATE TRIGGER trg_settlement_subsidy_source_update_freeze BEFORE UPDATE ON settlement_subsidy_source
FOR EACH ROW
BEGIN
    IF (SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=OLD.item_id) <> 'DRAFT' OR (SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=NEW.item_id) <> 'DRAFT' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Published settlement sources are immutable';
    END IF;
END//
CREATE TRIGGER trg_work_base_segment_update_freeze BEFORE UPDATE ON work_base_segment
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=OLD.work_revision_id) = 'LOCKED' OR (SELECT status FROM work_hour_revision WHERE id=NEW.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
CREATE TRIGGER trg_work_extra_segment_update_freeze BEFORE UPDATE ON work_extra_segment
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=OLD.work_revision_id) = 'LOCKED' OR (SELECT status FROM work_hour_revision WHERE id=NEW.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
CREATE TRIGGER trg_work_extra_review_update_freeze BEFORE UPDATE ON work_extra_review
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=OLD.work_revision_id) = 'LOCKED' OR (SELECT status FROM work_hour_revision WHERE id=NEW.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
CREATE TRIGGER trg_work_hour_revision_delete_freeze BEFORE DELETE ON work_hour_revision
FOR EACH ROW
BEGIN
    IF OLD.status = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work hours are immutable';
    END IF;
END//
CREATE TRIGGER trg_settlement_item_delete_freeze BEFORE DELETE ON settlement_item
FOR EACH ROW
BEGIN
    IF (SELECT status FROM settlement_posting WHERE id = OLD.posting_id) <> 'DRAFT' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Published settlement items are immutable';
    END IF;
END//
CREATE TRIGGER trg_settlement_work_source_delete_freeze BEFORE DELETE ON settlement_work_source
FOR EACH ROW
BEGIN
    IF (SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=OLD.item_id) <> 'DRAFT' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Published settlement sources are immutable';
    END IF;
END//
CREATE TRIGGER trg_settlement_subsidy_source_delete_freeze BEFORE DELETE ON settlement_subsidy_source
FOR EACH ROW
BEGIN
    IF (SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=OLD.item_id) <> 'DRAFT' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Published settlement sources are immutable';
    END IF;
END//
CREATE TRIGGER trg_work_base_segment_delete_freeze BEFORE DELETE ON work_base_segment
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=OLD.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
CREATE TRIGGER trg_work_extra_segment_delete_freeze BEFORE DELETE ON work_extra_segment
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=OLD.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
CREATE TRIGGER trg_work_extra_review_delete_freeze BEFORE DELETE ON work_extra_review
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=OLD.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
CREATE TRIGGER trg_settlement_item_insert_freeze BEFORE INSERT ON settlement_item
FOR EACH ROW
BEGIN
    IF (SELECT status FROM settlement_posting WHERE id = NEW.posting_id) <> 'DRAFT' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Published settlement items are immutable';
    END IF;
END//
CREATE TRIGGER trg_settlement_work_source_insert_freeze BEFORE INSERT ON settlement_work_source
FOR EACH ROW
BEGIN
    IF (SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=NEW.item_id) <> 'DRAFT' AND ((SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=NEW.item_id) <> 'PUBLISHED' OR NEW.adjustment_id IS NULL) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only adjustments may extend published settlement sources';
    END IF;
END//
CREATE TRIGGER trg_settlement_subsidy_source_insert_freeze BEFORE INSERT ON settlement_subsidy_source
FOR EACH ROW
BEGIN
    IF (SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=NEW.item_id) <> 'DRAFT' AND ((SELECT p.status FROM settlement_item i JOIN settlement_posting p ON p.id=i.posting_id WHERE i.id=NEW.item_id) <> 'PUBLISHED' OR NEW.adjustment_id IS NULL) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only adjustments may extend published settlement sources';
    END IF;
END//
CREATE TRIGGER trg_work_base_segment_insert_freeze BEFORE INSERT ON work_base_segment
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=NEW.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
CREATE TRIGGER trg_work_extra_segment_insert_freeze BEFORE INSERT ON work_extra_segment
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=NEW.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
CREATE TRIGGER trg_work_extra_review_insert_freeze BEFORE INSERT ON work_extra_review
FOR EACH ROW
BEGIN
    IF (SELECT status FROM work_hour_revision WHERE id=NEW.work_revision_id) = 'LOCKED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locked work evidence is immutable';
    END IF;
END//
DELIMITER ;
