package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.World;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Vehicle;
import org.bukkit.util.BoundingBox;

/**
 * Prevents a structure from being built over players and protected entities (they would be trapped or destroyed).
 * The occupancy test is exact: an entity blocks only if its bounding box overlaps a cell the deployment modifies.
 */
public final class EntityGuard {
    /** Inclusive block box occupied by an entity. */
    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public static Box of(BoundingBox b) {
            return new Box(floor(b.getMinX()), floor(b.getMinY()), floor(b.getMinZ()),
                    floor(b.getMaxX() - 1.0e-6), floor(b.getMaxY() - 1.0e-6), floor(b.getMaxZ() - 1.0e-6));
        }

        private static int floor(double v) {
            return (int) Math.floor(v);
        }
    }

    private EntityGuard() {
    }

    /** Pure: does the entity box overlap any modified cell of the placement? */
    public static boolean occupies(PlacementTemplate t, int ax, int ay, int az, Box b) {
        BlockBounds l = t.local();
        int x0 = Math.max(b.minX() - ax, l.minX());
        int x1 = Math.min(b.maxX() - ax, l.maxX());
        int y0 = Math.max(b.minY() - ay, l.minY());
        int y1 = Math.min(b.maxY() - ay, l.maxY());
        int z0 = Math.max(b.minZ() - az, l.minZ());
        int z1 = Math.min(b.maxZ() - az, l.maxZ());
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    if (t.cellAt(x, y, z) != CellKind.NONE) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Policy tokens: PLAYER, ARMOR_STAND, HANGING (item frames, paintings), VEHICLE, TAMED, NAMED, VILLAGER,
     * LIVING (every mob), or any exact entity type name such as ALLAY.
     */
    @SuppressWarnings("deprecation")
    public static boolean blocks(Entity e, Set<String> policy) {
        if (policy.contains(e.getType().name())) {
            return true;
        }
        return (policy.contains("PLAYER") && e instanceof Player)
                || (policy.contains("ARMOR_STAND") && e instanceof ArmorStand)
                || (policy.contains("HANGING") && e instanceof Hanging)
                || (policy.contains("VEHICLE") && e instanceof Vehicle)
                || (policy.contains("TAMED") && e instanceof Tameable t && t.isTamed())
                || (policy.contains("NAMED") && e.getCustomName() != null && !(e instanceof Player))
                || (policy.contains("VILLAGER") && e instanceof AbstractVillager)
                || (policy.contains("LIVING") && e instanceof LivingEntity);
    }

    /** Main thread. @return positions of blocking entities inside the modified cells (bounded) */
    public static List<BlockPosition> find(World world, PlacementTemplate t, int ax, int ay, int az, Set<String> policy,
                                           int limit) {
        List<BlockPosition> out = new ArrayList<>();
        if (policy.isEmpty()) {
            return out;
        }
        BlockBounds b = t.worldBounds(ax, ay, az);
        BoundingBox area = new BoundingBox(b.minX(), b.minY(), b.minZ(), b.maxX() + 1, b.maxY() + 1, b.maxZ() + 1);
        for (Entity e : world.getNearbyEntities(area)) {
            if (blocks(e, policy) && occupies(t, ax, ay, az, Box.of(e.getBoundingBox()))) {
                var l = e.getLocation();
                out.add(new BlockPosition(l.getBlockX(), l.getBlockY(), l.getBlockZ()));
                if (out.size() >= limit) {
                    break;
                }
            }
        }
        return out;
    }

    public static String describe(Set<String> policy) {
        return String.join(", ", policy).toLowerCase(Locale.ROOT);
    }
}
