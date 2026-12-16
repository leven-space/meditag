package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 药品批次实体（三层模型的批次层）。为未来 Agent 预留 memberId / usageNote 字段。 */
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

    /** 同药同批判定锚点：不同批次即便同名药也建不同 Medicine。 */
    private String batchNo;

    private String traceCode;
    private String photoUrl;
    private String familyId;

    // 未来 Agent 扩展位
    private String memberId;
    private String usageNote;

    /** 字段来源：ai_candidate / vision_candidate / manual / authoritative */
    private String source;

    /** 建档来源：nfc / scan / vision_candidate / manual（v3.5 预留） */
    private String identitySource;

    /** 视觉建档未贴标签 → true，提示回填；绑定/回填标签后置 false（v3.5 预留） */
    private boolean needsTag;

    private Instant createdAt;
    private Instant updatedAt;
}
