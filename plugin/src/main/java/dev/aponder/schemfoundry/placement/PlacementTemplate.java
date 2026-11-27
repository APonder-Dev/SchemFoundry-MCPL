package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.Rotation;
import java.util.function.UnaryOperator;

/**
 * A schematic rotated once and expressed relative to its base anchor. Every destination is a pure
 * translation of the template, so preview, validation, excavation and paste share one cell layout.
 * Immutable after construction.
 */
public final class PlacementTemplate {
    /** Source of schematic cells in clipboard coordinates. */
    public interface CellSource {
        /** One of {@link CellKind}: return CLEAR for air, NONE for structure void. */
        byte kind(int x, int y, int z);

        /** Unrotated block to write for a PLACE cell (implementation specific, may be null in tests). */
        Object block(int x, int y, int z);
    }

    private final Rotation rotation;
    private final BlockBounds local;
    private final byte[] cells;
    private final Object[] targets;
    private final int placeCount;
    private final int clearCount;
    private final int frontX;
    private final int frontZ;

    private PlacementTemplate(Rotation rotation, BlockBounds local, byte[] cells, Object[] targets, int placeCount,
                              int clearCount, int frontX, int frontZ) {
        this.rotation = rotation;
        this.local = local;
        this.cells = cells;
        this.targets = targets;
        this.placeCount = placeCount;
        this.clearCount = clearCount;
        this.frontX = frontX;
        this.frontZ = frontZ;
    }

    /**
     * @param srcMin    clipboard minimum point
     * @param srcMax    clipboard maximum point (inclusive)
     * @param anchor    anchor in clipboard coordinates
     * @param excavate  whether air cells (and clearance) are excavated to air
     * @param clearance additional excavation around the volume (sides and top), only when excavating
     * @param rotator   rotates a source block for the given rotation (identity in tests)
     */
    public static PlacementTemplate build(int[] srcMin, int[] srcMax, int[] anchor, Rotation rotation,
                                          boolean excavate, int clearance, CellSource source,
                                          UnaryOperator<Object> rotator) {
        int[] xs = {srcMin[0] - anchor[0], srcMax[0] - anchor[0]};
        int[] zs = {srcMin[2] - anchor[2], srcMax[2] - anchor[2]};
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int rx : xs) {
            for (int rz : zs) {
                int tx = rotation.rotateX(rx, rz);
                int tz = rotation.rotateZ(rx, rz);
                minX = Math.min(minX, tx);
                maxX = Math.max(maxX, tx);
                minZ = Math.min(minZ, tz);
                maxZ = Math.max(maxZ, tz);
            }
        }
        int minY = srcMin[1] - anchor[1];
        int maxY = srcMax[1] - anchor[1];
        int c = excavate ? clearance : 0;
        BlockBounds bounds = new BlockBounds(minX - c, minY, minZ - c, maxX + c, maxY + c, maxZ + c);
        long volume = bounds.volume();
        if (volume > Integer.MAX_VALUE - 16) {
            throw new IllegalArgumentException("Template volume too large: " + volume);
        }
        byte[] cells = new byte[(int) volume];
        Object[] targets = new Object[(int) volume];
        if (excavate) {
            java.util.Arrays.fill(cells, CellKind.CLEAR);
        }
        int places = 0;
        for (int y = srcMin[1]; y <= srcMax[1]; y++) {
            for (int z = srcMin[2]; z <= srcMax[2]; z++) {
                for (int x = srcMin[0]; x <= srcMax[0]; x++) {
                    byte kind = source.kind(x, y, z);
                    int rx = x - anchor[0];
                    int rz = z - anchor[2];
                    int idx = index(bounds, rotation.rotateX(rx, rz), y - anchor[1], rotation.rotateZ(rx, rz));
                    if (kind == CellKind.CLEAR) {
                        cells[idx] = excavate ? CellKind.CLEAR : CellKind.NONE;
                    } else if (CellKind.isPlace(kind)) {
                        cells[idx] = kind;
                        Object block = source.block(x, y, z);
                        targets[idx] = block == null ? null : rotator.apply(block);
                        places++;
                    } else {
                        cells[idx] = CellKind.NONE;
                    }
                }
            }
        }
        int clears = 0;
        for (byte b : cells) {
            if (b == CellKind.CLEAR) {
                clears++;
            }
        }
        // "Front" of an unrotated schematic is its north side (-Z); expose it rotated for the preview.
        int fx = rotation.rotateX(0, -1);
        int fz = rotation.rotateZ(0, -1);
        return new PlacementTemplate(rotation, bounds, cells, targets, places, clears, fx, fz);
    }

    public static int index(BlockBounds b, int x, int y, int z) {
        return ((y - b.minY()) * b.sizeZ() + (z - b.minZ())) * b.sizeX() + (x - b.minX());
    }

    public Rotation rotation() { return rotation; }

    /** Bounds relative to the anchor (anchor = 0,0,0). */
    public BlockBounds local() { return local; }

    public int volume() { return cells.length; }

    public byte cell(int index) { return cells[index]; }

    public byte cellAt(int lx, int ly, int lz) {
        return local.contains(lx, ly, lz) ? cells[index(local, lx, ly, lz)] : CellKind.NONE;
    }

    public Object target(int index) { return targets[index]; }

    public int placeCount() { return placeCount; }

    public int clearCount() { return clearCount; }

    public int modifiedCount() { return placeCount + clearCount; }

    /** Unit vector (x, z) pointing toward the schematic's front (its original north side). */
    public int frontX() { return frontX; }

    public int frontZ() { return frontZ; }

    public BlockBounds worldBounds(int ax, int ay, int az) {
        return new BlockBounds(local.minX() + ax, local.minY() + ay, local.minZ() + az,
                local.maxX() + ax, local.maxY() + ay, local.maxZ() + az);
    }

    /** Visits every cell: index plus local coordinates. */
    public void forEach(CellVisitor v) {
        int i = 0;
        for (int y = local.minY(); y <= local.maxY(); y++) {
            for (int z = local.minZ(); z <= local.maxZ(); z++) {
                for (int x = local.minX(); x <= local.maxX(); x++) {
                    v.visit(i, x, y, z, cells[i]);
                    i++;
                }
            }
        }
    }

    @FunctionalInterface
    public interface CellVisitor {
        void visit(int index, int lx, int ly, int lz, byte kind);
    }
}
