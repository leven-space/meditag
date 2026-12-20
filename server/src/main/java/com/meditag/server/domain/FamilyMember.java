package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 用户-家庭多对多关联：一人可管理多个家庭（自己家 / 父母家）。 */
@Entity
@Table(name = "family_member",
        uniqueConstraints = @UniqueConstraint(name = "uk_family_user",
                columnNames = {"family_id", "user_id"}))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyMember {

    @Id
    private String id;

    @Column(name = "family_id", nullable = false)
    private String familyId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    private Instant joinedAt;
}
