package dev.aponder.schemfoundry.schematic;

import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import dev.aponder.schemfoundry.util.AtomicFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

/**
 * Generates the bundled example schematics. They are created procedurally by SchemFoundry itself (original
 * content, freely redistributable) so no third-party build is shipped.
 */
public final class ExampleSchematics {
    private ExampleSchematics() {
    }

    public static void writeIfAbsent(Path dir, Logger log) {
        write(dir, "example_cabin.schem", log, ExampleSchematics::cabin);
        write(dir, "example_bunker.schem", log, ExampleSchematics::bunker);
    }

    private interface Builder {
        Clipboard build() throws WorldEditException;
    }

    private static void write(Path dir, String name, Logger log, Builder b) {
        Path file = dir.resolve(name);
        if (Files.exists(file)) {
            return;
        }
        try {
            Clipboard c = b.build();
            save(c, file);
            c.close();
        } catch (IOException | RuntimeException e) {
            log.warning("Could not generate example schematic " + name + ": " + e);
        }
    }

    public static void save(Clipboard c, Path file) throws IOException {
        AtomicFiles.write(file, out -> {
            ClipboardWriter w = BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC.getWriter(out);
            w.write(c);
            w.close();
        });
    }

    static BlockState state(BlockType type, String props) {
        if (props == null) {
            return type.getDefaultState();
        }
        return BlockState.get(type.id() + "[" + props + "]");
    }

    /** 7 x 5 x 7 timber cabin with a door on its north (front) side. */
    public static Clipboard cabin() throws WorldEditException {
        CuboidRegion r = new CuboidRegion(BlockVector3.at(0, 0, 0), BlockVector3.at(6, 4, 6));
        BlockArrayClipboard c = new BlockArrayClipboard(r);
        c.setOrigin(BlockVector3.at(3, 0, 3));
        for (int x = 0; x <= 6; x++) {
            for (int y = 0; y <= 4; y++) {
                for (int z = 0; z <= 6; z++) {
                    boolean edge = x == 0 || x == 6 || z == 0 || z == 6;
                    BlockState s;
                    if (y == 0) {
                        s = BlockTypes.COBBLESTONE.getDefaultState();
                    } else if (y == 4) {
                        s = BlockTypes.SPRUCE_PLANKS.getDefaultState();
                    } else if (edge) {
                        boolean corner = (x == 0 || x == 6) && (z == 0 || z == 6);
                        s = corner ? BlockTypes.SPRUCE_LOG.getDefaultState() : BlockTypes.OAK_PLANKS.getDefaultState();
                        if (!corner && y == 2 && (x == 3 || z == 3) && !(z == 0 && x == 3)) {
                            s = BlockTypes.GLASS.getDefaultState();
                        }
                    } else {
                        s = BlockTypes.AIR.getDefaultState();
                    }
                    c.setBlock(BlockVector3.at(x, y, z), s);
                }
            }
        }
        c.setBlock(BlockVector3.at(3, 1, 0), state(BlockTypes.OAK_DOOR, "facing=north,half=lower,hinge=left,open=false,powered=false"));
        c.setBlock(BlockVector3.at(3, 2, 0), state(BlockTypes.OAK_DOOR, "facing=north,half=upper,hinge=left,open=false,powered=false"));
        c.setBlock(BlockVector3.at(5, 1, 5), BlockTypes.CRAFTING_TABLE.getDefaultState());
        c.setBlock(BlockVector3.at(1, 1, 5), state(BlockTypes.OAK_STAIRS, "facing=north,half=bottom,shape=straight,waterlogged=false"));
        return c;
    }

    /** 9 x 6 x 9 reinforced underground bunker; interior air is excavated when placed underground. */
    public static Clipboard bunker() throws WorldEditException {
        CuboidRegion r = new CuboidRegion(BlockVector3.at(0, 0, 0), BlockVector3.at(8, 5, 8));
        BlockArrayClipboard c = new BlockArrayClipboard(r);
        c.setOrigin(BlockVector3.at(4, 0, 4));
        for (int x = 0; x <= 8; x++) {
            for (int y = 0; y <= 5; y++) {
                for (int z = 0; z <= 8; z++) {
                    boolean shell = x == 0 || x == 8 || y == 0 || y == 5 || z == 0 || z == 8;
                    BlockState s = shell ? BlockTypes.STONE_BRICKS.getDefaultState() : BlockTypes.AIR.getDefaultState();
                    c.setBlock(BlockVector3.at(x, y, z), s);
                }
            }
        }
        for (int x = 2; x <= 6; x += 4) {
            for (int z = 2; z <= 6; z += 4) {
                c.setBlock(BlockVector3.at(x, 4, z), BlockTypes.GLOWSTONE.getDefaultState());
            }
        }
        c.setBlock(BlockVector3.at(4, 1, 1), state(BlockTypes.STONE_BRICK_STAIRS,
                "facing=north,half=bottom,shape=straight,waterlogged=false"));
        c.setBlock(BlockVector3.at(7, 1, 7), BlockTypes.BARREL.getDefaultState());
        return c;
    }
}
