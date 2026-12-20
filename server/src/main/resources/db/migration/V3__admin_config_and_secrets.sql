-- 管理后台：最小管理员标记 + 配置中心 + 加密密钥 + 审计
ALTER TABLE app_user ADD COLUMN is_admin BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE app_user SET is_admin = TRUE WHERE phone = '13800000000';

CREATE TABLE system_config (
    config_key   VARCHAR(255) PRIMARY KEY,
    config_value VARCHAR(4000) NOT NULL,
    updated_at   TIMESTAMP(6) WITH TIME ZONE,
    updated_by   VARCHAR(255)
);

CREATE TABLE system_secret (
    secret_key VARCHAR(255) PRIMARY KEY,
    ciphertext VARCHAR(4000) NOT NULL,
    masked     VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE,
    updated_by VARCHAR(255)
);

CREATE TABLE admin_audit_log (
    id                VARCHAR(255) PRIMARY KEY,
    actor_user_id     VARCHAR(255),
    actor_phone       VARCHAR(255),
    actor_name        VARCHAR(255),
    action            VARCHAR(64) NOT NULL,
    target            VARCHAR(255),
    old_value_masked  VARCHAR(512),
    new_value_masked  VARCHAR(512),
    created_at        TIMESTAMP(6) WITH TIME ZONE
);
CREATE INDEX idx_admin_audit_created ON admin_audit_log (created_at);
