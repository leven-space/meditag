package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 短信验证码：只存哈希，5 分钟有效，一次性，错误次数受限。 */
@Entity
@Table(name = "sms_code")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SmsCode {

    @Id
    private String id;

    @Column(nullable = false)
    private String phone;

    @Column(nullable = false)
    private String codeHash;

    /** register / login */
    private String scene;

    private Instant expiresAt;
    private Instant usedAt;
    private Instant createdAt;

    private int attempts;
}
