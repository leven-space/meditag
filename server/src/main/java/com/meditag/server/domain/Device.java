package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 已配对设备：归属家庭，持有长期令牌（仅存哈希），可吊销/解绑。 */
@Entity
@Table(name = "device")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Device {

    @Id
    private String id;

    @Column(nullable = false)
    private String familyId;

    private String name;
    private String model;

    @Column(unique = true)
    private String tokenHash;

    /** active / revoked / unbound */
    private String status;

    private Instant pairedAt;
    private Instant lastSeenAt;
}
