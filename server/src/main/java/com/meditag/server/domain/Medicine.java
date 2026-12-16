package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 药品批次（身份 + 效期）。药名/效期只存一份，多板经由 MedicinePack 关联。 */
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
    /** 批次号：同药同批判定锚点，不同批次建不同 Medicine。 */
    private String batchNo;
    private String traceCode;
    private String photoUrl;
    private String familyId;

    // 未来 Agent 扩展位
    private String memberId;
    private String usageNote;

    /** 字段来源：ai_candidate / manual / authoritative */
    private String source;

    /** 建档来源（v3.5 预留）：nfc / scan / vision_candidate / manual */
    private String identitySource;

    /** 视觉建档未贴标签 → 提示回填（§3.7.5） */
    private Boolean needsTag;

    private Instant createdAt;
    private Instant updatedAt;
}
