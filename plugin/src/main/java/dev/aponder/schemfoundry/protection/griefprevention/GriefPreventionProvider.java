package dev.aponder.schemfoundry.protection.griefprevention;

import dev.aponder.schemfoundry.protection.AbstractPositionProvider;
import me.ryanhamshire.GriefPrevention.ClaimPermission;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/** GriefPrevention (16.18+): the player needs Build trust in every claim (including subdivisions) touched. */
public final class GriefPreventionProvider extends AbstractPositionProvider {
    private final boolean allowWilderness;
    private me.ryanhamshire.GriefPrevention.Claim cache;

    public GriefPreventionProvider(ConfigurationSection cfg) {
        allowWilderness = cfg.getBoolean("allow-wilderness", true);
        if (GriefPrevention.instance == null) {
            throw new IllegalStateException("GriefPrevention is not initialised");
        }
    }

    @Override
    public String id() {
        return "griefprevention";
    }

    @Override
    protected boolean columnClaims() {
        return true;
    }

    @Override
    protected Claim claimAt(Player player, World world, int x, int y, int z) {
        me.ryanhamshire.GriefPrevention.Claim c =
                GriefPrevention.instance.dataStore.getClaimAt(new Location(world, x, y, z), true, cache);
        if (c == null) {
            return null;
        }
        cache = c;
        return new Claim(c, "claim of " + c.getOwnerName());
    }

    @Override
    protected boolean allowed(Player player, Claim claim, boolean breaking, Location at) {
        return ((me.ryanhamshire.GriefPrevention.Claim) claim.key())
                .checkPermission(player, ClaimPermission.Build, null) == null;
    }

    @Override
    protected boolean allowUnclaimed() {
        return allowWilderness;
    }
}
