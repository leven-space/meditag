-- MediTag 初始表结构（Postgres）
-- 与 JPA 实体一一对应；账号/家庭/设备为 P0，药品/板/标签/日志为 MVP 既有模型。

CREATE TABLE app_user (
    id            VARCHAR(255) PRIMARY KEY,
    phone         VARCHAR(255) NOT NULL UNIQUE,
    nickname      VARCHAR(255),
    status        VARCHAR(255),
    created_at    TIMESTAMP(6) WITH TIME ZONE,
    last_login_at TIMESTAMP(6) WITH TIME ZONE
);

CREATE TABLE family (
    id                 VARCHAR(255) PRIMARY KEY,
    name               VARCHAR(255),
    created_by_user_id VARCHAR(255),
    created_at         TIMESTAMP(6) WITH TIME ZONE
);

CREATE TABLE family_member (
    id        VARCHAR(255) PRIMARY KEY,
    family_id VARCHAR(255) NOT NULL,
    user_id   VARCHAR(255) NOT NULL,
    joined_at TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT uk_family_user UNIQUE (family_id, user_id)
);
CREATE INDEX idx_family_member_user ON family_member (user_id);

CREATE TABLE auth_session (
    id                 VARCHAR(255) PRIMARY KEY,
    user_id            VARCHAR(255) NOT NULL,
    access_token_hash  VARCHAR(255) NOT NULL UNIQUE,
    refresh_token_hash VARCHAR(255) NOT NULL UNIQUE,
    access_expires_at  TIMESTAMP(6) WITH TIME ZONE,
    refresh_expires_at TIMESTAMP(6) WITH TIME ZONE,
    current_family_id  VARCHAR(255),
    revoked_at         TIMESTAMP(6) WITH TIME ZONE,
    created_at         TIMESTAMP(6) WITH TIME ZONE,
    last_seen_at       TIMESTAMP(6) WITH TIME ZONE,
    user_agent         VARCHAR(255)
);
CREATE INDEX idx_auth_session_user ON auth_session (user_id);

CREATE TABLE device (
    id         VARCHAR(255) PRIMARY KEY,
    family_id  VARCHAR(255) NOT NULL,
    name       VARCHAR(255),
    model      VARCHAR(255),
    token_hash VARCHAR(255) UNIQUE,
    status     VARCHAR(255),
    paired_at  TIMESTAMP(6) WITH TIME ZONE,
    last_seen_at TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX idx_device_family ON device (family_id);

CREATE TABLE pairing_code (
    code               VARCHAR(255) PRIMARY KEY,
    family_id          VARCHAR(255) NOT NULL,
    created_by_user_id VARCHAR(255),
    expires_at         TIMESTAMP(6) WITH TIME ZONE,
    used_at            TIMESTAMP(6) WITH TIME ZONE
);

CREATE TABLE sms_code (
    id         VARCHAR(255) PRIMARY KEY,
    phone      VARCHAR(255) NOT NULL,
    code_hash  VARCHAR(255) NOT NULL,
    scene      VARCHAR(255),
    expires_at TIMESTAMP(6) WITH TIME ZONE,
    used_at    TIMESTAMP(6) WITH TIME ZONE,
    created_at TIMESTAMP(6) WITH TIME ZONE,
    attempts   INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_sms_code_phone ON sms_code (phone, scene);

CREATE TABLE medicine (
    id              VARCHAR(255) PRIMARY KEY,
    name            VARCHAR(255),
    spec            VARCHAR(255),
    producer        VARCHAR(255),
    production_date VARCHAR(255),
    expiry_date     VARCHAR(255),
    batch_no        VARCHAR(255),
    trace_code      VARCHAR(255),
    photo_url       VARCHAR(255),
    family_id       VARCHAR(255),
    member_id       VARCHAR(255),
    usage_note      VARCHAR(255),
    source          VARCHAR(255),
    identity_source VARCHAR(255),
    needs_tag       BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP(6) WITH TIME ZONE,
    updated_at      TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX idx_medicine_family ON medicine (family_id);

CREATE TABLE medicine_pack (
    id          VARCHAR(255) PRIMARY KEY,
    family_id   VARCHAR(255),
    medicine_id VARCHAR(255),
    pack_index  INTEGER,
    opened_at   TIMESTAMP(6) WITH TIME ZONE,
    status      VARCHAR(255),
    created_at  TIMESTAMP(6) WITH TIME ZONE,
    updated_at  TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX idx_medicine_pack_family ON medicine_pack (family_id);
CREATE INDEX idx_medicine_pack_medicine ON medicine_pack (medicine_id);

CREATE TABLE nfc_tag (
    uid          VARCHAR(255) PRIMARY KEY,
    pack_id      VARCHAR(255),
    write_status VARCHAR(255),
    written_at   TIMESTAMP(6) WITH TIME ZONE,
    created_at   TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX idx_nfc_tag_pack ON nfc_tag (pack_id);

CREATE TABLE recognition_log (
    id               VARCHAR(255) PRIMARY KEY,
    family_id        VARCHAR(255),
    medicine_id      VARCHAR(255),
    pack_id          VARCHAR(255),
    nfc_uid          VARCHAR(255),
    recognition_mode VARCHAR(255),
    confidence       DOUBLE PRECISION,
    result_status    VARCHAR(255),
    device_id        VARCHAR(255),
    timestamp        TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX idx_recognition_log_family_time ON recognition_log (family_id, timestamp);

CREATE TABLE device_log (
    id         VARCHAR(255) PRIMARY KEY,
    family_id  VARCHAR(255),
    device_id  VARCHAR(255),
    level      VARCHAR(255),
    event      VARCHAR(255),
    message    VARCHAR(2000),
    timestamp  TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX idx_device_log_family_time ON device_log (family_id, timestamp);
