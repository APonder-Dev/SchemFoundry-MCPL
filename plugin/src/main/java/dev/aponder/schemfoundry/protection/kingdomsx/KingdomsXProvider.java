package dev.aponder.schemfoundry.protection.kingdomsx;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.ChunkPosition;
import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.api.protection.ProtectionResult;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.kingdoms.constants.group.Kingdom;
import org.kingdoms.constants.group.model.relationships.StandardRelationAttribute;
import org.kingdoms.constants.land.Land;
import org.kingdoms.constants.land.location.SimpleChunkLocation;
import org.kingdoms.constants.player.KingdomPlayer;
import org.kingdoms.constants.player.StandardKingdomPermission;

/**
 * KingdomsX land check. Own land requires the BUILD kingdom permission for the player's rank; foreign
 * land requires the BUILD relation attribute granted by the owning kingdom. Kingdom structures, turrets
 * and kingdom blocks inside the volume always deny.
 */
public final class KingdomsXProvider implements ProtectionProvider {
    private final boolean allowUnclaimed;
    private final boolean denyStructures;
    private final boolean respectAdminMode;

    public KingdomsXProvider(ConfigurationSection cfg) {
        allowUnclaimed = cfg.getBoolean("allow-unclaimed", true);
        denyStructures = cfg.getBoolean("deny-structures", true);
        respectAdminMode = cfg.getBoolean("respect-admin-mode", false);
    }

    @Override
    public String id() {
        return "kingdomsx";
    }

    @Override
    public ProtectionResult check(Player player, ProtectionQuery query) {
        KingdomPlayer kp = KingdomPlayer.getKingdomPlayer(player);
        if (kp == null) {
            return ProtectionResult.unknown(id(), "Player is not known to Kingdoms.");
        }
        String worldName = query.world().getName();
        BlockBounds bounds = query.bounds();
        for (ChunkPosition c : query.chunks()) {
            BlockPosition sample = new BlockPosition(c.x() * 16 + 8, bounds.minY(), c.z() * 16 + 8);
            Land land = Land.getLand(new SimpleChunkLocation(worldName, c.x(), c.z()));
            if (land == null || !land.isClaimed()) {
                if (!allowUnclaimed) {
                    return ProtectionResult.deny(id(), "Blueprints may only be placed in claimed kingdom land.", sample);
                }
                continue;
            }
            if (denyStructures && (intersects(land.getStructures(), bounds) || intersects(land.getTurrets(), bounds)
                    || intersects(land.getKingdomBlocks(), bounds))) {
                return ProtectionResult.deny(id(), "This structure conflicts with an existing kingdom structure.", sample);
            }
            if (respectAdminMode && kp.isAdmin()) {
                continue;
            }
            Kingdom owner = land.getKingdom();
            if (owner == null) {
                return ProtectionResult.unknown(id(), "Land owner could not be resolved.");
            }
            Kingdom own = kp.hasKingdom() ? kp.getKingdom() : null;
            if (own != null && own.getId().equals(owner.getId())) {
                if (!kp.hasPermission(StandardKingdomPermission.BUILD)) {
                    return ProtectionResult.deny(id(), "Your kingdom rank does not allow building here.", sample);
                }
            } else if (own == null || !owner.hasAttribute(own, StandardRelationAttribute.BUILD)) {
                return ProtectionResult.deny(id(), "This structure intersects land of the kingdom " + owner.getName() + ".",
                        sample);
            }
        }
        return ProtectionResult.allow(id());
    }

    private static boolean intersects(Map<org.kingdoms.server.location.BlockVector3, ?> blocks, BlockBounds b) {
        if (blocks == null) {
            return false;
        }
        for (org.kingdoms.server.location.BlockVector3 v : blocks.keySet()) {
            if (b.contains(v.getX(), v.getY(), v.getZ())) {
                return true;
            }
        }
        return false;
    }
}
