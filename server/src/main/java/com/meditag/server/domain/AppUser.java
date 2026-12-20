package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 登录用户（网页端家属/照护者）。手机号 + 短信验证码登录，不存密码。 */
@Entity
@Table(name = "app_user")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppUser {

    @Id
    private String id;

    @Column(nullable = false, unique = true)
    private String phone;

    private String nickname;

    /** active / disabled */
    private String status;

    /** 最小管理员标记：仅控制配置中心访问，不做角色矩阵。 */
    @Column(name = "is_admin", nullable = false)
    private boolean admin;

    private Instant createdAt;
    private Instant lastLoginAt;
}
