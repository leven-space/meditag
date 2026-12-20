package com.meditag.server;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 用 H2 的 PostgreSQL 兼容模式执行 Flyway 脚本，保证迁移 SQL 至少可解析、表结构齐全。
 * 真实 Postgres 联调仍以 postgres profile 为准。
 */
class DatabaseMigrationTest {

    @Test
    void migrationCreatesAllTables() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:migration-check;MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        for (String table : new String[]{
                "app_user", "family", "family_member", "auth_session", "device", "pairing_code",
                "sms_code", "medicine", "medicine_pack", "nfc_tag", "recognition_log", "device_log",
                "system_config", "system_secret", "admin_audit_log"}) {
            Integer count = jdbc.queryForObject(
                    "select count(*) from information_schema.tables where lower(table_name) = ?",
                    Integer.class, table);
            assertThat(count).as(table).isEqualTo(1);
        }

        Integer admin = jdbc.queryForObject(
                "select count(*) from app_user where phone = '13800000000'", Integer.class);
        assertThat(admin).isEqualTo(1);
        Integer membership = jdbc.queryForObject(
                "select count(*) from family_member where user_id = '00000000-0000-0000-0000-000000000001'",
                Integer.class);
        assertThat(membership).isEqualTo(1);
        Boolean adminFlag = jdbc.queryForObject(
                "select is_admin from app_user where phone = '13800000000'", Boolean.class);
        assertThat(adminFlag).isTrue();
    }
}
