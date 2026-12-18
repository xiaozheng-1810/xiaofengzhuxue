CREATE TABLE qa_config (
    id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL,
    primary_channel_code VARCHAR(10) NOT NULL,
    configured_by_id BIGINT,
    FOREIGN KEY (configured_by_id) REFERENCES sys_user(id),
    CHECK (id=1 AND primary_channel_code IN ('REMOTE','LOCAL'))
);
INSERT INTO qa_config VALUES (1, TRUE, 'REMOTE', NULL);

CREATE TABLE qa_channel (
    id BIGINT PRIMARY KEY,
    channel_code VARCHAR(10) NOT NULL UNIQUE,
    enabled BOOLEAN NOT NULL,
    chat_model VARCHAR(120) NOT NULL,
    embedding_model VARCHAR(120) NOT NULL,
    embedding_dimension INT NOT NULL,
    active_index_id BIGINT,
    CHECK (channel_code IN ('REMOTE','LOCAL') AND embedding_dimension > 0)
);
INSERT INTO qa_channel VALUES
    (1,'REMOTE',TRUE,'deepseek-flash','qwen3-embedding:0.6b',1024,NULL),
    (2,'LOCAL',FALSE,'qwen3.5:4b','qwen3-embedding:0.6b',1024,NULL);

CREATE TABLE kb_rebuild_job (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    submitted_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    finished_at DATETIME(3),
    status VARCHAR(16) NOT NULL,
    CHECK (status IN ('QUEUED','RUNNING','SUCCEEDED','FAILED'))
);

CREATE TABLE kb_index_build (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    channel_id BIGINT NOT NULL,
    generation_no INT NOT NULL,
    embedding_model VARCHAR(120) NOT NULL,
    embedding_dimension INT NOT NULL,
    corpus_sha256 BINARY(32) NOT NULL,
    artifact_key VARCHAR(255),
    artifact_sha256 BINARY(32),
    status VARCHAR(16) NOT NULL,
    finished_at DATETIME(3),
    failure_note VARCHAR(255),
    UNIQUE (channel_id,generation_no),
    UNIQUE (job_id,channel_id),
    UNIQUE (channel_id,id),
    FOREIGN KEY (job_id) REFERENCES kb_rebuild_job(id),
    FOREIGN KEY (channel_id) REFERENCES qa_channel(id),
    CHECK (status IN ('QUEUED','RUNNING','SUCCEEDED','FAILED'))
);
ALTER TABLE qa_channel ADD CONSTRAINT fk_active_build FOREIGN KEY (id,active_index_id)
    REFERENCES kb_index_build(channel_id,id);

CREATE TABLE qa_conversation (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    UNIQUE (id,user_id),
    FOREIGN KEY (user_id) REFERENCES sys_user(id)
);
CREATE TABLE qa_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    trace_id VARCHAR(64) NOT NULL,
    question_redacted TEXT NOT NULL,
    answer_redacted MEDIUMTEXT,
    action_json JSON,
    evidence_status VARCHAR(32) NOT NULL DEFAULT 'NONE',
    channel_id BIGINT,
    index_build_id BIGINT,
    result_code VARCHAR(32) NOT NULL,
    first_token_ms INT,
    total_ms INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE (id,user_id),
    KEY idx_qa_time (created_at,id),
    KEY idx_qa_history (conversation_id,user_id,id),
    FOREIGN KEY (conversation_id,user_id) REFERENCES qa_conversation(id,user_id),
    FOREIGN KEY (channel_id,index_build_id) REFERENCES kb_index_build(channel_id,id)
);
CREATE TABLE qa_log_source (
    qa_log_id BIGINT NOT NULL,
    chunk_id BIGINT NOT NULL,
    rank_no INT NOT NULL,
    is_cited BOOLEAN NOT NULL,
    PRIMARY KEY (qa_log_id,rank_no),
    UNIQUE (qa_log_id,chunk_id),
    FOREIGN KEY (qa_log_id) REFERENCES qa_log(id),
    FOREIGN KEY (chunk_id) REFERENCES kb_chunk(id)
);
CREATE TABLE qa_feedback (
    qa_log_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    rating_code VARCHAR(16) NOT NULL,
    feedback_note VARCHAR(500),
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (qa_log_id,user_id),
    FOREIGN KEY (qa_log_id,user_id) REFERENCES qa_log(id,user_id),
    CHECK (rating_code IN ('HELPFUL','UNHELPFUL'))
);
CREATE TABLE qa_eval_case (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    case_set_code VARCHAR(64) NOT NULL,
    case_no INT NOT NULL,
    category_code VARCHAR(32) NOT NULL,
    question TEXT NOT NULL,
    expected_ref_json JSON,
    expected_behavior_code VARCHAR(32) NOT NULL,
    UNIQUE(case_set_code,case_no)
);
CREATE TABLE qa_eval_run (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    case_set_code VARCHAR(64) NOT NULL,
    channel_config_json JSON NOT NULL,
    metrics_json JSON,
    started_at DATETIME(3) NOT NULL,
    finished_at DATETIME(3)
);
CREATE TABLE qa_eval_result (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    eval_run_id BIGINT NOT NULL,
    eval_case_id BIGINT NOT NULL,
    qa_log_id BIGINT,
    evaluation_json JSON NOT NULL,
    UNIQUE(eval_run_id,eval_case_id),
    FOREIGN KEY (eval_run_id) REFERENCES qa_eval_run(id),
    FOREIGN KEY (eval_case_id) REFERENCES qa_eval_case(id),
    FOREIGN KEY (qa_log_id) REFERENCES qa_log(id)
);
INSERT INTO sys_permission(permission_code,name,kind,menu_route) VALUES ('ai.manage','管理问答通道','ACTION',NULL);
INSERT INTO sys_role_permission(role_id,permission_id,data_scope)
SELECT r.id,p.id,'CAMPUS' FROM sys_role r JOIN sys_permission p ON p.permission_code='ai.manage'
WHERE r.role_code='ADMIN';
