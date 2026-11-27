package dev.aponder.schemfoundry.api.protection;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.ChunkPosition;
import java.util.Set;
import org.bukkit.World;

/** The exact set of modifications a deployment intends to make, grouped by action. */
public interface ProtectionQuery {
    World world();

    BlockBounds bounds();

    /** Chunks containing at least one modified position. */
    Set<ChunkPosition> chunks();

    /** Number of positions affected by the given action. */
    long count(ProtectionAction action);

    /** Visits every position affected by the given action, stopping early if the visitor returns false. */
    void forEach(ProtectionAction action, PositionVisitor visitor);
}
