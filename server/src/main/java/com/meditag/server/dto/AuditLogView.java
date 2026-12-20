package com.meditag.server.dto;

import com.meditag.server.domain.AdminAuditLog;

import java.time.Instant;

public record AuditLogView(
        String id,
        String actorUserId,
        String actorPhone,
        String actorName,
        String action,
        String target,
        String oldValueMasked,
        String newValueMasked,
        Instant createdAt
) {
    public static AuditLogView of(AdminAuditLog log) {
        return new AuditLogView(log.getId(), log.getActorUserId(), log.getActorPhone(),
                log.getActorName(), log.getAction(), log.getTarget(),
                log.getOldValueMasked(), log.getNewValueMasked(), log.getCreatedAt());
    }
}
