package dev.aponder.schemfoundry.protection.factionsuuid;

import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.protection.ProtectionAction;
import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.api.protection.ProtectionResult;
import dev.aponder.schemfoundry.util.BlockPos;
import dev.kitteh.factions.Board;
import dev.kitteh.factions.FLocation;
import dev.kitteh.factions.FPlayer;
import dev.kitteh.factions.FPlayers;
import dev.kitteh.factions.Faction;
import dev.kitteh.factions.permissible.PermissibleActions;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * FactionsUUID 4.x (dev.kitteh.factions) chunk-claim check. Each modified chunk is checked with the
 * faction's own permission system: DESTROY for removals, BUILD for placements (both for replacements).
 */
public final class FactionsUuidProvider implements ProtectionProvider {
    private final boolean allowWilderness;
    private final boolean allowSafeZone;
    private final boolean allowWarZone;
    private final boolean respectAdminBypass;

    public FactionsUuidProvider(ConfigurationSection cfg) {
        allowWilderness = cfg.getBoolean("allow-wilderness", true);
        allowSafeZone = cfg.getBoolean("allow-safezone", false);
        allowWarZone = cfg.getBoolean("allow-warzone", false);
        respectAdminBypass = cfg.getBoolean("respect-admin-bypass", false);
        Board.board(); // fail fast if unavailable
    }

    @Override
    public String id() {
        return "factionsuuid";
    }

    @Override
    public ProtectionResult check(Player player, ProtectionQuery query) {
        // chunk key -> bit 1 = needs DESTROY, bit 2 = needs BUILD, plus a sample position
        Map<Long, int[]> chunks = new HashMap<>();
        collect(query, ProtectionAction.BREAK, 1, chunks);
        collect(query, ProtectionAction.PLACE, 2, chunks);
        collect(query, ProtectionAction.REPLACE, 3, chunks);
        collect(query, ProtectionAction.ENTITY_PLACE, 2, chunks);
        FPlayer fp = FPlayers.fPlayers().get(player);
        if (fp == null) {
            return ProtectionResult.unknown(id(), "Player is not known to Factions.");
        }
        String worldName = query.world().getName();
        for (Map.Entry<Long, int[]> e : chunks.entrySet()) {
            int cx = BlockPos.chunkKeyX(e.getKey());
            int cz = BlockPos.chunkKeyZ(e.getKey());
            int[] info = e.getValue();
            BlockPosition sample = new BlockPosition(info[1], info[2], info[3]);
            FLocation loc = new FLocation(worldName, cx, cz);
            Faction faction = Board.board().factionAt(loc);
            if (faction == null) {
                return ProtectionResult.unknown(id(), "No faction data for chunk " + cx + "," + cz);
            }
            if (faction.isWilderness()) {
                if (!allowWilderness) {
                    return ProtectionResult.deny(id(), "Blueprints cannot be placed in the wilderness.", sample);
                }
                continue;
            }
            if (faction.isSafeZone()) {
                if (!allowSafeZone) {
                    return ProtectionResult.deny(id(), "This structure intersects a faction safe zone.", sample);
                }
                continue;
            }
            if (faction.isWarZone()) {
                if (!allowWarZone) {
                    return ProtectionResult.deny(id(), "This structure intersects a faction war zone.", sample);
                }
                continue;
            }
            if (respectAdminBypass && fp.adminBypass()) {
                continue;
            }
            if ((info[0] & 1) != 0 && !faction.hasAccess(fp, PermissibleActions.DESTROY, loc)) {
                return ProtectionResult.deny(id(), "This structure intersects land claimed by " + faction.tag() + ".",
                        sample);
            }
            if ((info[0] & 2) != 0 && !faction.hasAccess(fp, PermissibleActions.BUILD, loc)) {
                return ProtectionResult.deny(id(), "This structure intersects land claimed by " + faction.tag() + ".",
                        sample);
            }
        }
        return ProtectionResult.allow(id());
    }

    private static void collect(ProtectionQuery q, ProtectionAction action, int bits, Map<Long, int[]> out) {
        q.forEach(action, (x, y, z) -> {
            int[] info = out.computeIfAbsent(BlockPos.chunkKey(x >> 4, z >> 4), k -> new int[] {0, x, y, z});
            info[0] |= bits;
            return true;
        });
    }
}
