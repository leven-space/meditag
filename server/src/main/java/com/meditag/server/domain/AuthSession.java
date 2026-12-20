package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/**
 * 登录会话：只存令牌哈希，不存明文。
 * currentFamilyId 决定该会话下所有业务请求的租户范围。
 */
@Entity
@Table(name = "auth_session")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthSession {

    @Id
    private String id;

    @Column(nullable = false)
    private String userId;

    @Column(nullable = false, unique = true)
    private String accessTokenHash;

    @Column(nullable = false, unique = true)
    private String refreshTokenHash;

    private Instant accessExpiresAt;
    private Instant refreshExpiresAt;

    private String currentFamilyId;

    private Instant revokedAt;
    private Instant createdAt;
    private Instant lastSeenAt;

    private String userAgent;
}
