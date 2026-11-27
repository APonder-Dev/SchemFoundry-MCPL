package dev.aponder.schemfoundry.deployment;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockTypes;
import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.placement.CellKind;
import dev.aponder.schemfoundry.placement.PlacementTemplate;
import dev.aponder.schemfoundry.util.AtomicFiles;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.World;

/**
 * All FAWE world access. Methods run on deployment worker threads using FAWE EditSessions, which FAWE
 * supports off the main thread. No method fires Bukkit block events, drops items or awards experience.
 */
public final class WorldEditor {
    public record RestoreResult(long restored, long unchanged, long conflicts) {
    }

    private static final BlockState AIR = BlockTypes.AIR.getDefaultState();

    public static EditSession session(World world) {
        return WorldEdit.getInstance().newEditSessionBuilder()
                .world(BukkitAdapter.adapt(world))
                .limitUnlimited()
                .changeSetNull()
                .allowedRegionsEverywhere()
                .checkMemory(false)
                .build();
    }

    private static BlockVector3 min(BlockBounds b) {
        return BlockVector3.at(b.minX(), b.minY(), b.minZ());
    }

    private static BlockVector3 max(BlockBounds b) {
        return BlockVector3.at(b.maxX(), b.maxY(), b.maxZ());
    }

    /** Copies the current world blocks (including block entity data) in the bounds into a clipboard. */
    public Clipboard capture(World world, BlockBounds bounds) throws WorldEditException {
        CuboidRegion region = new CuboidRegion(BukkitAdapter.adapt(world), min(bounds), max(bounds));
        BlockArrayClipboard clip = new BlockArrayClipboard(region);
        clip.setOrigin(region.getMinimumPoint());
        try (EditSession es = session(world)) {
            ForwardExtentCopy copy = new ForwardExtentCopy(es, region, clip, region.getMinimumPoint());
            copy.setCopyingEntities(false);
            Operations.complete(copy);
        }
        return clip;
    }

    /** Builds the expected post-deployment state of every position in the plan bounds. */
    public Clipboard expectedState(PlacementTemplate t, int ax, int ay, int az, Clipboard before)
            throws WorldEditException {
        BlockBounds b = t.worldBounds(ax, ay, az);
        CuboidRegion region = new CuboidRegion(min(b), max(b));
        BlockArrayClipboard clip = new BlockArrayClipboard(region);
        clip.setOrigin(region.getMinimumPoint());
        BlockBounds l = t.local();
        int i = 0;
        for (int y = l.minY(); y <= l.maxY(); y++) {
            for (int z = l.minZ(); z <= l.maxZ(); z++) {
                for (int x = l.minX(); x <= l.maxX(); x++) {
                    BlockVector3 p = BlockVector3.at(x + ax, y + ay, z + az);
                    byte kind = t.cell(i);
                    if (kind == CellKind.NONE) {
                        clip.setBlock(p, before.getFullBlock(p));
                    } else if (kind == CellKind.CLEAR) {
                        clip.setBlock(p, AIR);
                    } else {
                        clip.setBlock(p, (BaseBlock) t.target(i));
                    }
                    i++;
                }
            }
        }
        return clip;
    }

    public void write(Clipboard clipboard, Path file) throws IOException {
        AtomicFiles.write(file, out -> {
            ClipboardWriter writer = BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC.getWriter(out);
            writer.write(clipboard);
            writer.close();
        });
    }

    public Clipboard read(Path file) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file));
             ClipboardReader reader = BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC.getReader(in)) {
            return reader.read();
        }
    }

    /** Sets every CLEAR cell to air. @return positions written */
    public long excavate(World world, PlacementTemplate t, int ax, int ay, int az) throws WorldEditException {
        long n = 0;
        BlockBounds l = t.local();
        try (EditSession es = session(world)) {
            int i = 0;
            for (int y = l.minY(); y <= l.maxY(); y++) {
                for (int z = l.minZ(); z <= l.maxZ(); z++) {
                    for (int x = l.minX(); x <= l.maxX(); x++) {
                        if (t.cell(i) == CellKind.CLEAR) {
                            es.setBlock(x + ax, y + ay, z + az, AIR);
                            n++;
                        }
                        i++;
                    }
                }
            }
        }
        return n;
    }

    /** Writes every PLACE cell. @return positions written */
    public long paste(World world, PlacementTemplate t, int ax, int ay, int az) throws WorldEditException {
        long n = 0;
        BlockBounds l = t.local();
        try (EditSession es = session(world)) {
            int i = 0;
            for (int y = l.minY(); y <= l.maxY(); y++) {
                for (int z = l.minZ(); z <= l.maxZ(); z++) {
                    for (int x = l.minX(); x <= l.maxX(); x++) {
                        if (CellKind.isPlace(t.cell(i))) {
                            es.setBlock(x + ax, y + ay, z + az, (BaseBlock) t.target(i));
                            n++;
                        }
                        i++;
                    }
                }
            }
        }
        return n;
    }

    /** Writes the PLACE cells of one schematic layer (staged construction). */
    public long pasteLayer(World world, PlacementTemplate t, int ax, int ay, int az, int ly) throws WorldEditException {
        long n = 0;
        BlockBounds l = t.local();
        try (EditSession es = session(world)) {
            for (int z = l.minZ(); z <= l.maxZ(); z++) {
                for (int x = l.minX(); x <= l.maxX(); x++) {
                    int i = PlacementTemplate.index(l, x, ly, z);
                    if (CellKind.isPlace(t.cell(i))) {
                        es.setBlock(x + ax, ly + ay, z + az, (BaseBlock) t.target(i));
                        n++;
                    }
                }
            }
        }
        return n;
    }

    /**
     * Spawns the schematic's allowed entities with FAWE's entity transform (handles yaw and hanging-entity
     * facing). Rotation is about the anchor block's centre, matching the block placement.
     */
    public int pasteEntities(World world, dev.aponder.schemfoundry.schematic.LoadedSchematic schem,
                             dev.aponder.schemfoundry.api.model.Rotation rotation, int ax, int ay, int az)
            throws WorldEditException {
        int[] a = schem.anchor();
        int n = 0;
        try (EditSession es = session(world)) {
            com.sk89q.worldedit.function.entity.ExtentEntityCopy copy = new com.sk89q.worldedit.function.entity.ExtentEntityCopy(
                    // ExtentEntityCopy pivots on round(from) + 0.5, i.e. the anchor block's centre: pass block coords.
                    schem.clipboard(), com.sk89q.worldedit.math.Vector3.at(a[0], a[1], a[2]), es,
                    com.sk89q.worldedit.math.Vector3.at(ax, ay, az),
                    dev.aponder.schemfoundry.schematic.FaweBlocks.transform(rotation));
            for (com.sk89q.worldedit.entity.Entity e : schem.pasteEntities()) {
                if (copy.apply(e)) {
                    n++;
                }
            }
        }
        return n;
    }

    /** @return number of modified positions whose block type differs from the plan */
    public long verify(World world, PlacementTemplate t, int ax, int ay, int az) {
        long mismatches = 0;
        BlockBounds l = t.local();
        try (EditSession es = session(world)) {
            int i = 0;
            for (int y = l.minY(); y <= l.maxY(); y++) {
                for (int z = l.minZ(); z <= l.maxZ(); z++) {
                    for (int x = l.minX(); x <= l.maxX(); x++) {
                        byte kind = t.cell(i);
                        if (kind != CellKind.NONE) {
                            BlockState cur = es.getBlock(BlockVector3.at(x + ax, y + ay, z + az));
                            boolean ok = kind == CellKind.CLEAR ? cur.getBlockType().getMaterial().isAir()
                                    : cur.getBlockType() == ((BaseBlock) t.target(i)).getBlockType();
                            if (!ok) {
                                mismatches++;
                            }
                        }
                        i++;
                    }
                }
            }
        }
        return mismatches;
    }

    /**
     * Restores the original blocks in {@code bounds}. A position is restored only if it still holds the state
     * this deployment wrote (or would have written). Positions changed by anything else since are counted as
     * conflicts and left alone unless {@code force} is set.
     */
    public RestoreResult restore(World world, BlockBounds bounds, Clipboard before, Clipboard expected, boolean force)
            throws WorldEditException {
        long restored = 0;
        long unchanged = 0;
        long conflicts = 0;
        try (EditSession es = session(world)) {
            for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                        BlockVector3 p = BlockVector3.at(x, y, z);
                        BaseBlock original = before.getFullBlock(p);
                        String cur = es.getBlock(p).getAsString();
                        String orig = original.toImmutableState().getAsString();
                        if (cur.equals(orig)) {
                            unchanged++;
                            continue;
                        }
                        String exp = expected.getBlock(p).getAsString();
                        if (cur.equals(exp) || force) {
                            es.setBlock(x, y, z, original);
                            restored++;
                            if (!cur.equals(exp)) {
                                conflicts++;
                            }
                        } else {
                            conflicts++;
                        }
                    }
                }
            }
        }
        return new RestoreResult(restored, unchanged, conflicts);
    }
}
