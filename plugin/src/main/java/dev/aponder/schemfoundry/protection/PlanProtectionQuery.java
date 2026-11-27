package dev.aponder.schemfoundry.protection;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.ChunkPosition;
import dev.aponder.schemfoundry.api.protection.PositionVisitor;
import dev.aponder.schemfoundry.api.protection.ProtectionAction;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.placement.CellAction;
import dev.aponder.schemfoundry.placement.PlacementTemplate;
import dev.aponder.schemfoundry.util.BlockPos;
import java.util.HashSet;
import java.util.Set;
import org.bukkit.World;

/** Exposes the exact classified modification set of a plan to protection providers. */
public final class PlanProtectionQuery implements ProtectionQuery {
    private final World world;
    private final PlacementTemplate template;
    private final int ax;
    private final int ay;
    private final int az;
    private final byte[] actions;
    private final BlockBounds bounds;
    private final Set<ChunkPosition> chunks;
    private final long[] counts = new long[4];
    private final java.util.List<dev.aponder.schemfoundry.api.model.BlockPosition> entities;

    public PlanProtectionQuery(World world, PlacementTemplate template, int ax, int ay, int az, byte[] actions,
                               Set<Long> chunkKeys) {
        this(world, template, ax, ay, az, actions, chunkKeys, java.util.List.of());
    }

    public PlanProtectionQuery(World world, PlacementTemplate template, int ax, int ay, int az, byte[] actions,
                               Set<Long> chunkKeys, java.util.List<dev.aponder.schemfoundry.api.model.BlockPosition> entities) {
        this.entities = java.util.List.copyOf(entities);
        this.world = world;
        this.template = template;
        this.ax = ax;
        this.ay = ay;
        this.az = az;
        this.actions = actions;
        this.bounds = template.worldBounds(ax, ay, az);
        Set<ChunkPosition> c = new HashSet<>();
        for (long key : chunkKeys) {
            c.add(new ChunkPosition(BlockPos.chunkKeyX(key), BlockPos.chunkKeyZ(key)));
        }
        for (var p : this.entities) {
            c.add(ChunkPosition.ofBlock(p.x(), p.z()));
        }
        this.chunks = Set.copyOf(c);
        for (byte a : actions) {
            counts[a]++;
        }
    }

    @Override
    public World world() { return world; }

    @Override
    public BlockBounds bounds() { return bounds; }

    @Override
    public Set<ChunkPosition> chunks() { return chunks; }

    @Override
    public long count(ProtectionAction action) {
        if (action == ProtectionAction.ENTITY_PLACE) {
            return entities.size();
        }
        return counts[CellAction.of(action)];
    }

    @Override
    public void forEach(ProtectionAction action, PositionVisitor visitor) {
        if (action == ProtectionAction.ENTITY_PLACE) {
            for (var p : entities) {
                if (!visitor.visit(p.x(), p.y(), p.z())) {
                    return;
                }
            }
            return;
        }
        byte wanted = CellAction.of(action);
        if (counts[wanted] == 0) {
            return;
        }
        BlockBounds l = template.local();
        int i = 0;
        for (int y = l.minY(); y <= l.maxY(); y++) {
            for (int z = l.minZ(); z <= l.maxZ(); z++) {
                for (int x = l.minX(); x <= l.maxX(); x++) {
                    if (actions[i] == wanted && !visitor.visit(x + ax, y + ay, z + az)) {
                        return;
                    }
                    i++;
                }
            }
        }
    }
}
