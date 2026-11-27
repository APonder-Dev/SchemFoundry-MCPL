package dev.aponder.schemfoundry.schematic;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.placement.PlacementTemplate;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** A validated, sanitized, in-memory schematic plus cached rotated templates. */
public final class LoadedSchematic implements AutoCloseable {
    private final String id;
    private final Path file;
    private final String hash;
    private final long fileSize;
    private final long lastModified;
    private final Clipboard clipboard;
    private final int[] min;
    private final int[] max;
    private final int[] origin;
    private final int[] anchor;
    private final long nonAirBlocks;
    private final int entityCount;
    private final List<String> warnings;
    private final Map<Integer, BaseBlock> sanitized;
    private final List<com.sk89q.worldedit.entity.Entity> pasteEntities;
    private final Map<String, PlacementTemplate> templates = new ConcurrentHashMap<>();

    LoadedSchematic(String id, Path file, String hash, long fileSize, long lastModified, Clipboard clipboard,
                    int[] anchor, long nonAirBlocks, int entityCount, List<String> warnings,
                    Map<Integer, BaseBlock> sanitized, List<com.sk89q.worldedit.entity.Entity> pasteEntities) {
        this.pasteEntities = List.copyOf(pasteEntities);
        this.id = id;
        this.file = file;
        this.hash = hash;
        this.fileSize = fileSize;
        this.lastModified = lastModified;
        this.clipboard = clipboard;
        BlockVector3 mn = clipboard.getMinimumPoint();
        BlockVector3 mx = clipboard.getMaximumPoint();
        BlockVector3 o = clipboard.getOrigin();
        this.min = new int[] {mn.x(), mn.y(), mn.z()};
        this.max = new int[] {mx.x(), mx.y(), mx.z()};
        this.origin = new int[] {o.x(), o.y(), o.z()};
        this.anchor = anchor;
        this.nonAirBlocks = nonAirBlocks;
        this.entityCount = entityCount;
        this.warnings = List.copyOf(warnings);
        this.sanitized = Map.copyOf(sanitized);
    }

    public String id() { return id; }

    public Path file() { return file; }

    public String hash() { return hash; }

    public long fileSize() { return fileSize; }

    public long lastModified() { return lastModified; }

    public Clipboard clipboard() { return clipboard; }

    public int[] min() { return min.clone(); }

    public int[] max() { return max.clone(); }

    public int[] origin() { return origin.clone(); }

    public int[] anchor() { return anchor.clone(); }

    public int sizeX() { return max[0] - min[0] + 1; }

    public int sizeY() { return max[1] - min[1] + 1; }

    public int sizeZ() { return max[2] - min[2] + 1; }

    public long volume() { return (long) sizeX() * sizeY() * sizeZ(); }

    public long nonAirBlocks() { return nonAirBlocks; }

    public int entityCount() { return entityCount; }

    public List<String> warnings() { return warnings; }

    /** Entities that passed the blueprint's entity policy (empty unless entity pasting is enabled). */
    public List<com.sk89q.worldedit.entity.Entity> pasteEntities() { return pasteEntities; }

    /**
     * World block positions of the paste entities for a placement. Rotation is about the anchor block's centre,
     * matching the block rotation of {@link PlacementTemplate} and FAWE's entity transform.
     */
    public List<dev.aponder.schemfoundry.api.model.BlockPosition> entityPositions(Rotation rotation, int ax, int ay,
                                                                                   int az) {
        java.util.ArrayList<dev.aponder.schemfoundry.api.model.BlockPosition> out = new java.util.ArrayList<>();
        for (var e : pasteEntities) {
            var v = e.getLocation().toVector();
            double rx = v.x() - (anchor[0] + 0.5);
            double rz = v.z() - (anchor[2] + 0.5);
            double tx = rotation.rotateXd(rx, rz);
            double tz = rotation.rotateZd(rx, rz);
            out.add(new dev.aponder.schemfoundry.api.model.BlockPosition((int) Math.floor(ax + 0.5 + tx),
                    (int) Math.floor(ay + v.y() - anchor[1]), (int) Math.floor(az + 0.5 + tz)));
        }
        return out;
    }

    /** Block to paste at a clipboard position, with disallowed block-entity data removed. */
    public BaseBlock block(int x, int y, int z) {
        BaseBlock replacement = sanitized.get(localIndex(x, y, z));
        return replacement != null ? replacement : clipboard.getFullBlock(BlockVector3.at(x, y, z));
    }

    private int localIndex(int x, int y, int z) {
        return ((y - min[1]) * sizeZ() + (z - min[2])) * sizeX() + (x - min[0]);
    }

    static int localIndex(int[] min, int sizeX, int sizeZ, int x, int y, int z) {
        return ((y - min[1]) * sizeZ + (z - min[2])) * sizeX + (x - min[0]);
    }

    /** Thread-safe; templates are built once per (rotation, excavation, clearance). */
    public PlacementTemplate template(Rotation rotation, boolean excavate, int clearance) {
        String key = rotation.name() + ':' + excavate + ':' + clearance;
        return templates.computeIfAbsent(key, k -> PlacementTemplate.build(min, max, anchor, rotation, excavate,
                clearance, new PlacementTemplate.CellSource() {
                    @Override
                    public byte kind(int x, int y, int z) {
                        return FaweBlocks.kind(clipboard.getBlock(BlockVector3.at(x, y, z)).getBlockType());
                    }

                    @Override
                    public Object block(int x, int y, int z) {
                        return LoadedSchematic.this.block(x, y, z);
                    }
                }, FaweBlocks.rotator(rotation)));
    }

    @Override
    public void close() {
        templates.clear();
        try {
            clipboard.close();
        } catch (RuntimeException ignored) {
            // clipboard implementations may not support closing
        }
    }
}
