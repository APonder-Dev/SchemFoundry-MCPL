package dev.aponder.schemfoundry.api.model;

import java.util.Optional;
import java.util.UUID;

/** Read-only view of the placement a player is currently previewing. */
public interface PlacementView {
    UUID playerId();

    String blueprintId();

    UUID worldId();

    PlacementMode mode();

    Rotation rotation();

    /** Destination of the blueprint's base anchor. */
    BlockPosition anchor();

    /** Transformed destination bounds of the full schematic volume. */
    BlockBounds bounds();

    /** Latest validation report for exactly this placement, if one has completed. */
    Optional<ValidationReport> report();
}
