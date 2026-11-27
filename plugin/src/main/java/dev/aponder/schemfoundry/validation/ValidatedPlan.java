package dev.aponder.schemfoundry.validation;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.api.model.ValidationReport;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.placement.Classification;
import dev.aponder.schemfoundry.placement.PlacementTemplate;
import dev.aponder.schemfoundry.placement.TerrainRules;
import dev.aponder.schemfoundry.schematic.LoadedSchematic;
import java.util.UUID;

/**
 * An immutable, fully checked placement. Confirmation and deployment are bound to {@link #id()}; any change
 * to position, Y, rotation, mode or blueprint produces a new plan that must be validated again.
 * {@code template} and {@code classification} may be null when validation failed early.
 */
public record ValidatedPlan(UUID id, long revision, UUID playerId, BlueprintDefinition def, LoadedSchematic schematic,
                            UUID worldId, String worldName, PlacementMode mode, Rotation rotation,
                            PlacementTemplate template, int ax, int ay, int az, BlockBounds bounds,
                            Classification classification, TerrainRules rules, boolean excavate,
                            ValidationReport report, long createdAt,
                            java.util.List<BlockPosition> entityPositions) {
    public ValidatedPlan {
        entityPositions = entityPositions == null ? java.util.List.of() : java.util.List.copyOf(entityPositions);
    }

    public ValidatedPlan withReport(ValidationReport newReport) {
        return new ValidatedPlan(id, revision, playerId, def, schematic, worldId, worldName, mode, rotation, template,
                ax, ay, az, bounds, classification, rules, excavate, newReport, createdAt, entityPositions);
    }

    public ValidatedPlan withClassification(Classification cls) {
        return new ValidatedPlan(id, revision, playerId, def, schematic, worldId, worldName, mode, rotation, template,
                ax, ay, az, bounds, cls, rules, excavate, report, createdAt, entityPositions);
    }

    public BlockPosition anchor() {
        return new BlockPosition(ax, ay, az);
    }
}
