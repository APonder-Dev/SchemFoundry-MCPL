package dev.aponder.schemfoundry.schematic;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BlockType;
import dev.aponder.schemfoundry.placement.BlockSampler;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Material;

/** Samples materials from a captured clipboard (for example the pre-deployment recovery snapshot). */
public final class ClipboardSampler implements BlockSampler {
    private final Clipboard clipboard;
    private final Region region;
    private final Map<BlockType, Material> cache = new ConcurrentHashMap<>();

    public ClipboardSampler(Clipboard clipboard) {
        this.clipboard = clipboard;
        this.region = clipboard.getRegion();
    }

    @Override
    public Material material(int x, int y, int z) {
        BlockVector3 p = BlockVector3.at(x, y, z);
        if (!region.contains(p)) {
            return null;
        }
        BlockType type = clipboard.getBlock(p).getBlockType();
        return cache.computeIfAbsent(type, BukkitAdapter::adapt);
    }
}
