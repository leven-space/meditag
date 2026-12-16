package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 药品实体。为未来 Agent 预留 member_id / usage_note 字段。 */
@Entity
@Table(name = "medicine")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Medicine {

    @Id
    private String id;

    private String name;
    private String spec;
    private String producer;
    private String productionDate;
    private String expiryDate;
    private String traceCode;
    private String photoUrl;
    private String nfcUid;
    private String familyId;

    // 未来 Agent 扩展位
    private String memberId;
    private String usageNote;

    /** 字段来源：ai_candidate / manual / authoritative */
    private String source;

    private Instant createdAt;
    private Instant updatedAt;
}
