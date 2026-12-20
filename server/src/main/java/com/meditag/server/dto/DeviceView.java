package com.meditag.server.dto;

import com.meditag.server.domain.Device;
import java.time.Instant;

/** 设备视图：绝不包含令牌。 */
public record DeviceView(
        String id,
        String familyId,
        String name,
        String model,
        String status,
        Instant pairedAt,
        Instant lastSeenAt
) {
    public static DeviceView of(Device device) {
        return new DeviceView(device.getId(), device.getFamilyId(), device.getName(),
                device.getModel(), device.getStatus(), device.getPairedAt(), device.getLastSeenAt());
    }
}
