package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 实物板实体（一盒里的每块铝板，可独立存放/抠出）。status: sealed | opened | used_up */
@Entity
@Table(name = "medicine_pack")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MedicinePack {

    @Id
    private String id;

    /** 租户边界：由所属 Medicine 推导，建档时写入。 */
    private String familyId;

    private String medicineId;

    /** 第几板，从 1 起；同一 medicine 内唯一。 */
    private Integer packIndex;

    /** 开封日期（status=opened 后有效）。 */
    private Instant openedAt;

    /** sealed | opened | used_up */
    private String status;

    private Instant createdAt;
    private Instant updatedAt;
}
