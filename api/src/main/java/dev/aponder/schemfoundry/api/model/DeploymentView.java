package dev.aponder.schemfoundry.api.model;

import java.util.UUID;

/** Immutable snapshot of a persisted deployment record. Times are epoch milliseconds (0 = unset). */
public record DeploymentView(UUID id, UUID playerId, String playerName, String blueprintId, UUID issuanceToken,
                             String schematicHash, UUID worldId, String worldName, BlockPosition anchor,
                             Rotation rotation, PlacementMode mode, BlockBounds bounds, DeploymentState state,
                             long createdAt, long completedAt, String error, String redemption) {
}
