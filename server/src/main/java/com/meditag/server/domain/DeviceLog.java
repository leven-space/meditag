package com.meditag.server.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

/** 设备日志。level: INFO|WARN|ERROR */
@Entity
@Table(name = "device_log")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceLog {

    @Id
    private String id;

    /** 租户边界：由认证上下文写入。 */
    private String familyId;

    private String deviceId;
    private String level;
    private String event;
    @Column(length = 2000)
    private String message;
    private Instant timestamp;
}
