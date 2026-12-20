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

/** 加密密钥表：只存 AES-GCM 密文与掩码，绝不存明文。 */
@Entity
@Table(name = "system_secret")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SystemSecret {

    @Id
    @Column(name = "secret_key")
    private String secretKey;

    @Column(nullable = false, length = 4000)
    private String ciphertext;

    @Column(nullable = false, length = 255)
    private String masked;

    private Instant updatedAt;
    private String updatedBy;
}
