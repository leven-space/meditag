package com.meditag.server.dto;

import com.meditag.server.domain.Family;
import java.time.Instant;

/** 家庭视图。 */
public record FamilyView(String id, String name, Instant createdAt) {
    public static FamilyView of(Family family) {
        return new FamilyView(family.getId(), family.getName(), family.getCreatedAt());
    }
}
