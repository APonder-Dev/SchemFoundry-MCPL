package dev.aponder.schemfoundry.protection.worldguard;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.protection.ProtectionAction;
import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.api.protection.ProtectionResult;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * Exact WorldGuard check. Positions are grouped by the set of regions containing them; WorldGuard's own
 * {@link RegionQuery#testBuild} (which honours priorities, membership, flags and the global region) is
 * evaluated once per group and action. BREAK uses BLOCK_BREAK, PLACE uses BLOCK_PLACE, REPLACE needs both.
 */
public final class WorldGuardProvider implements ProtectionProvider {
    private final boolean respectBypass;

    public WorldGuardProvider(ConfigurationSection cfg) {
        this.respectBypass = cfg.getBoolean("respect-region-bypass", false);
        WorldGuard.getInstance(); // fail fast if the API is unusable
    }

    @Override
    public String id() {
        return "worldguard";
    }

    @Override
    public ProtectionResult check(Player player, ProtectionQuery query) {
        World world = query.world();
        com.sk89q.worldedit.world.World weWorld = BukkitAdapter.adapt(world);
        RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
        RegionManager manager = container.get(weWorld);
        LocalPlayer local = WorldGuardPlugin.inst().wrapPlayer(player);
        if (respectBypass && WorldGuard.getInstance().getPlatform().getSessionManager().hasBypass(local, weWorld)) {
            return ProtectionResult.allow(id());
        }
        List<ProtectedRegion> regions = new ArrayList<>();
        if (manager != null) {
            BlockBounds b = query.bounds();
            ProtectedCuboidRegion probe = new ProtectedCuboidRegion("__schemfoundry_probe__", true,
                    BlockVector3.at(b.minX(), b.minY(), b.minZ()), BlockVector3.at(b.maxX(), b.maxY(), b.maxZ()));
            for (ProtectedRegion r : manager.getApplicableRegions(probe).getRegions()) {
                regions.add(r);
            }
        }
        RegionQuery rq = container.createQuery();
        ProtectionResult result = checkAction(query, ProtectionAction.BREAK, regions, rq, local, weWorld,
                Flags.BLOCK_BREAK);
        if (result != null) {
            return result;
        }
        result = checkAction(query, ProtectionAction.PLACE, regions, rq, local, weWorld, Flags.BLOCK_PLACE);
        if (result != null) {
            return result;
        }
        result = checkAction(query, ProtectionAction.REPLACE, regions, rq, local, weWorld, Flags.BLOCK_BREAK,
                Flags.BLOCK_PLACE);
        if (result == null) {
            result = checkAction(query, ProtectionAction.ENTITY_PLACE, regions, rq, local, weWorld, Flags.BLOCK_PLACE);
        }
        return result != null ? result : ProtectionResult.allow(id());
    }

    private ProtectionResult checkAction(ProtectionQuery query, ProtectionAction action, List<ProtectedRegion> regions,
                                         RegionQuery rq, LocalPlayer local, com.sk89q.worldedit.world.World weWorld,
                                         StateFlag... flags) {
        if (query.count(action) == 0) {
            return null;
        }
        Map<BitSet, int[]> groups = new HashMap<>();
        query.forEach(action, (x, y, z) -> {
            BitSet sig = new BitSet(regions.size());
            for (int i = 0; i < regions.size(); i++) {
                if (regions.get(i).contains(x, y, z)) {
                    sig.set(i);
                }
            }
            groups.putIfAbsent(sig, new int[] {x, y, z});
            return true;
        });
        for (int[] p : groups.values()) {
            Location loc = new Location(weWorld, p[0] + 0.5, p[1], p[2] + 0.5);
            if (!rq.testBuild(loc, local, flags)) {
                return ProtectionResult.deny(id(), "This structure intersects protected WorldGuard land.",
                        new BlockPosition(p[0], p[1], p[2]));
            }
        }
        return null;
    }
}
