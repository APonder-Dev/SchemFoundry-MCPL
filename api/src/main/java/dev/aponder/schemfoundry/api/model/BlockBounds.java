package dev.aponder.schemfoundry.api.model;

/** Inclusive axis-aligned block bounds. */
public record BlockBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    public BlockBounds {
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("min must be <= max: " + minX + "," + minY + "," + minZ
                    + " / " + maxX + "," + maxY + "," + maxZ);
        }
    }

    public static BlockBounds of(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new BlockBounds(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    public int sizeX() { return maxX - minX + 1; }

    public int sizeY() { return maxY - minY + 1; }

    public int sizeZ() { return maxZ - minZ + 1; }

    public long volume() { return (long) sizeX() * sizeY() * sizeZ(); }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public boolean intersects(BlockBounds o) {
        return minX <= o.maxX && maxX >= o.minX && minY <= o.maxY && maxY >= o.minY
                && minZ <= o.maxZ && maxZ >= o.minZ;
    }

    public BlockBounds expand(int amount) {
        return new BlockBounds(minX - amount, minY - amount, minZ - amount,
                maxX + amount, maxY + amount, maxZ + amount);
    }

    public int chunkCount() {
        return ((maxX >> 4) - (minX >> 4) + 1) * ((maxZ >> 4) - (minZ >> 4) + 1);
    }

    @Override
    public String toString() {
        return "(" + minX + ", " + minY + ", " + minZ + ") -> (" + maxX + ", " + maxY + ", " + maxZ + ")";
    }
}
