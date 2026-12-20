package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 家庭：所有业务数据的租户边界。 */
@Entity
@Table(name = "family")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Family {

    @Id
    private String id;

    private String name;

    private String createdByUserId;

    private Instant createdAt;
}
