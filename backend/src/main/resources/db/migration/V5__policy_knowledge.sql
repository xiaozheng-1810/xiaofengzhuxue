CREATE TABLE kb_document (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    document_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    title VARCHAR(200) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    UNIQUE KEY uq_kb_document_code (document_code),
    CHECK (status IN ('ACTIVE', 'RETIRED'))
);

CREATE TABLE kb_document_version (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    document_id BIGINT NOT NULL,
    version_label VARCHAR(40) COLLATE utf8mb4_bin NOT NULL,
    title_snapshot VARCHAR(200) NOT NULL,
    document_type_code VARCHAR(16) NOT NULL,
    effective_on DATE NOT NULL,
    expires_on DATE NULL,
    file_id BIGINT NULL,
    source_url VARCHAR(1000) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    published_by_id BIGINT NULL,
    published_at DATETIME(3) NULL,
    UNIQUE KEY uq_kb_version_label (document_id, version_label),
    KEY idx_kb_version_effective (document_id, status, effective_on),
    FOREIGN KEY (document_id) REFERENCES kb_document (id),
    FOREIGN KEY (file_id) REFERENCES stored_file (id),
    FOREIGN KEY (published_by_id) REFERENCES sys_user (id),
    CHECK (document_type_code IN ('PDF', 'WORD', 'MARKDOWN')),
    CHECK (status IN ('DRAFT', 'ACTIVE', 'RETIRED')),
    CHECK (file_id IS NOT NULL OR source_url IS NOT NULL),
    CHECK (expires_on IS NULL OR expires_on > effective_on),
    CHECK (status <> 'ACTIVE' OR (published_by_id IS NOT NULL AND published_at IS NOT NULL))
);

CREATE TABLE kb_chunk (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    document_version_id BIGINT NOT NULL,
    chunk_no INT NOT NULL,
    clause_no VARCHAR(64) NOT NULL,
    content MEDIUMTEXT NOT NULL,
    UNIQUE KEY uq_kb_chunk_position (document_version_id, chunk_no),
    FOREIGN KEY (document_version_id) REFERENCES kb_document_version (id),
    CHECK (chunk_no > 0)
);

INSERT INTO sys_permission (permission_code, name, kind, menu_route) VALUES
    ('center.knowledge', '维护公开制度资料', 'ACTION', NULL),
    ('center.knowledge.menu', '制度资料', 'MENU', '/policy-documents');

INSERT INTO sys_role_permission (role_id, permission_id, data_scope)
SELECT r.id, p.id, 'CAMPUS'
FROM sys_role r JOIN sys_permission p ON p.permission_code IN ('center.knowledge', 'center.knowledge.menu')
WHERE r.role_code = 'CENTER';
