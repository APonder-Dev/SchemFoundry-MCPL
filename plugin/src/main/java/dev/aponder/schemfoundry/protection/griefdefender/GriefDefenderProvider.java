package dev.aponder.schemfoundry.protection.griefdefender;

import com.griefdefender.api.GriefDefender;
import com.griefdefender.api.claim.TrustTypes;
import dev.aponder.schemfoundry.protection.AbstractPositionProvider;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * GriefDefender (2.x API): the claim owner or a player with BUILDER trust may build. GriefDefender flag
 * overrides are not evaluated, so this adapter is trust-based (documented in PROTECTION_INTEGRATIONS.md).
 */
public final class GriefDefenderProvider extends AbstractPositionProvider {
    private final boolean allowWilderness;

    public GriefDefenderProvider(ConfigurationSection cfg) {
        allowWilderness = cfg.getBoolean("allow-wilderness", true);
        GriefDefender.getCore();
    }

    @Override
    public String id() {
        return "griefdefender";
    }

    @Override
    protected AbstractPositionProvider.Claim claimAt(Player player, World world, int x, int y, int z) {
        com.griefdefender.api.claim.Claim c = GriefDefender.getCore().getClaimAt(world.getUID(), x, y, z);
        if (c == null || c.isWilderness()) {
            return null;
        }
        return new AbstractPositionProvider.Claim(c.getUniqueId(), c.getDisplayName() == null ? "a claim" : c.getDisplayName());
    }

    @Override
    protected boolean allowed(Player player, AbstractPositionProvider.Claim claim, boolean breaking, Location at) {
        com.griefdefender.api.claim.Claim c = GriefDefender.getCore().getClaimAt(at.getWorld().getUID(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
        if (c == null) {
            return false;
        }
        return player.getUniqueId().equals(c.getOwnerUniqueId()) || c.isUserTrusted(player.getUniqueId(), TrustTypes.BUILDER);
    }

    @Override
    protected boolean allowUnclaimed() {
        return allowWilderness;
    }
}
