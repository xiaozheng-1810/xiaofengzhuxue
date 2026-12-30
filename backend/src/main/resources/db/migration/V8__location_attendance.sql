ALTER TABLE attendance_punch
    MODIFY location_id BIGINT NULL,
    ADD COLUMN location_status VARCHAR(16) COLLATE utf8mb4_bin NULL AFTER location_id;

UPDATE attendance_punch
SET location_status = 'LOCATED'
WHERE location_status IS NULL;

ALTER TABLE attendance_punch
    MODIFY location_status VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    ADD CONSTRAINT chk_attendance_punch_location_status
        CHECK (location_status IN ('LOCATED', 'DENIED', 'TIMEOUT', 'UNAVAILABLE')),
    ADD CONSTRAINT chk_attendance_punch_non_qr_location
        CHECK (location_id IS NULL OR location_status = 'LOCATED');

CREATE TABLE attendance_location_review (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    attendance_id BIGINT NOT NULL,
    reviewed_by_id BIGINT NOT NULL,
    reviewed_at DATETIME(3) NOT NULL,
    opinion VARCHAR(1000) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_location_review_attendance (attendance_id),
    FOREIGN KEY (attendance_id) REFERENCES attendance_case (id),
    FOREIGN KEY (reviewed_by_id) REFERENCES sys_user (id)
);
