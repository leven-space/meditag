package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/**
 * 物理标签：贴在实物板上的 NTAG 贴纸，以标签硬件 UID 为主键。
 * 标签内只写 UID，业务数据一律服务端反查（uid → packId → medicineId）。
 */
@Entity
@Table(name = "nfc_tag")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NfcTag {

    /** 标签硬件 UID（大写十六进制、无分隔符）。 */
    @Id
    private String uid;

    @Column(nullable = false)
    private String packId;

    /** ok | failed */
    private String writeStatus;

    private Instant writtenAt;
    private Instant createdAt;
}
