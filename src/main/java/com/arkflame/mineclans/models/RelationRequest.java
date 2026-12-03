package com.arkflame.mineclans.models;

import java.util.UUID;

import com.arkflame.mineclans.enums.RelationType;

public class RelationRequest {
    private final UUID requesterId;
    private final UUID targetId;
    private final RelationType relationType;
    private final long createdAt;

    public RelationRequest(UUID requesterId, UUID targetId, String relationType, long createdAt) {
        this.requesterId = requesterId;
        this.targetId = targetId;
        this.relationType = parse(relationType);
        this.createdAt = createdAt;
    }

    private static RelationType parse(String relationType) {
        try {
            return RelationType.valueOf(relationType.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return RelationType.NEUTRAL;
        }
    }

    public UUID getRequesterId() {
        return requesterId;
    }

    public UUID getTargetId() {
        return targetId;
    }

    public RelationType getRelationType() {
        return relationType;
    }

    public long getCreatedAt() {
        return createdAt;
    }
}
