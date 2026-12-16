package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 物理标签实体：标签内只写自身 UID，服务端按 uid → packId → medicineId 反查。 */
@Entity
@Table(name = "nfc_tag")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NfcTag {

    @Id
    private String uid;

    private String packId;

    /** ok | failed */
    private String writeStatus;

    private Instant writtenAt;
    private Instant createdAt;
}
