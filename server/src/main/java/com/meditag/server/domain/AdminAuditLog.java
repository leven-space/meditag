package com.meditag.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** 配置中心审计：只记录掩码后的值，禁止写入密钥明文。 */
@Entity
@Table(name = "admin_audit_log")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminAuditLog {

    @Id
    private String id;

    private String actorUserId;
    private String actorPhone;
    private String actorName;

    @Column(nullable = false, length = 64)
    private String action;

    private String target;

    @Column(length = 512)
    private String oldValueMasked;

    @Column(length = 512)
    private String newValueMasked;

    private Instant createdAt;
}
