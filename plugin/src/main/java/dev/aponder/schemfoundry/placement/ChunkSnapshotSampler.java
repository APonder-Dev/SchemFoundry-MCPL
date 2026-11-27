package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.util.BlockPos;
import java.util.Map;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;

/** Thread-safe sampler over immutable chunk snapshots captured on the main thread. */
public final class ChunkSnapshotSampler implements ColumnSampler {
    private final Map<Long, ChunkSnapshot> chunks;
    private final int minY;
    private final int maxY;

    public ChunkSnapshotSampler(Map<Long, ChunkSnapshot> chunks, int minY, int maxYExclusive) {
        this.chunks = Map.copyOf(chunks);
        this.minY = minY;
        this.maxY = maxYExclusive;
    }

    @Override
    public Material material(int x, int y, int z) {
        if (y < minY || y >= maxY) {
            return null;
        }
        ChunkSnapshot s = chunks.get(BlockPos.chunkKey(x >> 4, z >> 4));
        return s == null ? null : s.getBlockType(x & 15, y, z & 15);
    }

    @Override
    public int surfaceY(int x, int z) {
        ChunkSnapshot s = chunks.get(BlockPos.chunkKey(x >> 4, z >> 4));
        if (s == null) {
            return UNKNOWN;
        }
        int start = Math.min(maxY - 1, s.getHighestBlockYAt(x & 15, z & 15) + 1);
        for (int y = start; y >= minY; y--) {
            Material m = s.getBlockType(x & 15, y, z & 15);
            if (m.isSolid() && !m.name().endsWith("LEAVES")) {
                return y;
            }
        }
        return UNKNOWN;
    }

    @Override
    public int bedrockFloorTop(int x, int z, int scanHeight) {
        ChunkSnapshot s = chunks.get(BlockPos.chunkKey(x >> 4, z >> 4));
        if (s == null) {
            return UNKNOWN;
        }
        int top = UNKNOWN;
        for (int y = minY; y < Math.min(maxY, minY + scanHeight); y++) {
            if (s.getBlockType(x & 15, y, z & 15) == Material.BEDROCK) {
                top = y;
            }
        }
        return top;
    }
}
