ALTER TABLE student ADD COLUMN session_version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE student_identity_proof (
    student_id BIGINT PRIMARY KEY,
    image_data MEDIUMBLOB NULL,
    content_type VARCHAR(32) NULL,
    verified_at DATETIME(6) NULL,
    verified_by VARCHAR(255) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_identity_proof_student FOREIGN KEY (student_id) REFERENCES student(id)
);

CREATE TABLE auth_request_bucket (
    bucket_key BINARY(32) NOT NULL,
    window_id BIGINT NOT NULL,
    hits INT NOT NULL,
    PRIMARY KEY (bucket_key, window_id),
    INDEX ix_auth_request_bucket_window (window_id)
);
