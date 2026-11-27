package dev.aponder.schemfoundry.protection.towny;

import com.palmergames.bukkit.towny.object.TownyPermission;
import com.palmergames.bukkit.towny.utils.PlayerCacheUtil;
import dev.aponder.schemfoundry.protection.AbstractPositionProvider;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * Towny (0.103+): Towny's own cached BUILD / DESTROY decision for every column touched. Towny applies its
 * wilderness rules itself, so every column is treated as "claimed" and passed to Towny.
 */
public final class TownyProvider extends AbstractPositionProvider {
    public TownyProvider(ConfigurationSection cfg) {
        // no options; Towny's own configuration decides wilderness and plot permissions
    }

    @Override
    public String id() {
        return "towny";
    }

    @Override
    protected boolean columnClaims() {
        return true;
    }

    @Override
    protected Claim claimAt(Player player, World world, int x, int y, int z) {
        return new Claim(java.util.List.of(world.getUID(), x, z), "Towny land at " + x + ", " + z);
    }

    @Override
    protected boolean allowed(Player player, Claim claim, boolean breaking, Location at) {
        Material m = breaking ? at.getBlock().getType() : Material.STONE;
        return PlayerCacheUtil.getCachePermission(player, at, m,
                breaking ? TownyPermission.ActionType.DESTROY : TownyPermission.ActionType.BUILD);
    }

    @Override
    protected boolean allowUnclaimed() {
        return true;
    }
}
