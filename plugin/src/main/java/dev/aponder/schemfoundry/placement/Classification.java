package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import java.util.List;
import java.util.Set;

/**
 * Result of classifying a placement against a world state.
 *
 * @param actions per template cell, one of {@link CellAction}
 * @param chunks  chunk keys (see BlockPos.chunkKey) containing modified positions
 */
public record Classification(byte[] actions, long breaks, long places, long replaces, Set<Long> chunks,
                             List<ValidationIssue> issues, List<BlockPosition> conflictSamples) {
    public long excavations() {
        return breaks + replaces;
    }

    public long placements() {
        return places + replaces;
    }

    public long modified() {
        return breaks + places + replaces;
    }
}
