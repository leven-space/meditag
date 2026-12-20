package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 设备配对码：6 位数字，10 分钟有效，一次性。 */
@Entity
@Table(name = "pairing_code")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PairingCode {

    @Id
    private String code;

    @Column(nullable = false)
    private String familyId;

    private String createdByUserId;

    private Instant expiresAt;
    private Instant usedAt;
}
