package dev.aponder.schemfoundry.validation;

import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.schematic.LoadedSchematic;
import java.util.UUID;
import org.bukkit.World;

/** Immutable input to one validation. {@code customY} is only used in CUSTOM_Y mode. */
public record PlacementRequest(UUID playerId, BlueprintDefinition def, LoadedSchematic schematic, World world,
                               int targetX, int targetZ, int customY, PlacementMode mode, Rotation rotation,
                               long revision, boolean bypassLimits) {
}
