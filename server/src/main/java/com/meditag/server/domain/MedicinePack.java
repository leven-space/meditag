package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 实物板：一盒药里的每一块铝板，可独立抠出/存放。
 * 药名与效期只在 Medicine（批次层）存一份，此处仅记录板序号与开封状态。
 */
@Entity
@Table(name = "medicine_pack", indexes = @Index(name = "idx_pack_medicine", columnList = "medicineId"))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MedicinePack {

    @Id
    private String id;

    /** 所属药品批次 id。 */
    @Column(nullable = false)
    private String medicineId;

    /** 第几板，从 1 开始；同一药内唯一。 */
    @Column(nullable = false)
    private Integer packIndex;

    /** 开封日期；null 表示未开封。 */
    private LocalDate openedAt;

    /** sealed | opened | used_up */
    @Column(nullable = false)
    private String status;

    private Instant createdAt;
    private Instant updatedAt;
}
