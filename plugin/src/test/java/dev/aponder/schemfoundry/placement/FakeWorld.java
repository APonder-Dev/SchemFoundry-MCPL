package dev.aponder.schemfoundry.placement;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.Material;

/** In-memory column/block sampler for planner tests. Unset positions are AIR inside the loaded area. */
final class FakeWorld implements ColumnSampler {
    final Map<String, Material> blocks = new HashMap<>();
    final int minY;
    final int maxY;
    int loadedMinX = Integer.MIN_VALUE;
    int loadedMaxX = Integer.MAX_VALUE;

    FakeWorld(int minY, int maxY) {
        this.minY = minY;
        this.maxY = maxY;
    }

    FakeWorld set(int x, int y, int z, Material m) {
        blocks.put(x + "," + y + "," + z, m);
        return this;
    }

    FakeWorld fill(int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    set(x, y, z, m);
                }
            }
        }
        return this;
    }

    @Override
    public Material material(int x, int y, int z) {
        if (y < minY || y >= maxY || x < loadedMinX || x > loadedMaxX) {
            return null;
        }
        return blocks.getOrDefault(x + "," + y + "," + z, Material.AIR);
    }

    @Override
    public int surfaceY(int x, int z) {
        for (int y = maxY - 1; y >= minY; y--) {
            Material m = material(x, y, z);
            if (m != null && m.isSolid() && !m.name().endsWith("LEAVES")) {
                return y;
            }
        }
        return UNKNOWN;
    }

    @Override
    public int bedrockFloorTop(int x, int z, int scanHeight) {
        int top = UNKNOWN;
        for (int y = minY; y < Math.min(maxY, minY + scanHeight); y++) {
            if (material(x, y, z) == Material.BEDROCK) {
                top = y;
            }
        }
        return top;
    }
}
