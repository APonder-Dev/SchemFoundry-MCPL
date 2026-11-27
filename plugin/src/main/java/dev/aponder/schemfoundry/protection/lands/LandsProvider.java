package dev.aponder.schemfoundry.protection.lands;

import dev.aponder.schemfoundry.protection.AbstractPositionProvider;
import me.angeschossen.lands.api.LandsIntegration;
import me.angeschossen.lands.api.flags.type.Flags;
import me.angeschossen.lands.api.land.Area;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/** Lands (7.x): BLOCK_BREAK / BLOCK_PLACE role flags of the area (land or sub-area) at each position. */
public final class LandsProvider extends AbstractPositionProvider {
    private final boolean allowWilderness;
    private final LandsIntegration lands;

    public LandsProvider(ConfigurationSection cfg) {
        allowWilderness = cfg.getBoolean("allow-wilderness", true);
        lands = LandsIntegration.of(Bukkit.getPluginManager().getPlugin("SchemFoundry"));
    }

    @Override
    public String id() {
        return "lands";
    }

    @Override
    protected Claim claimAt(Player player, World world, int x, int y, int z) {
        Area area = lands.getArea(new Location(world, x, y, z));
        return area == null ? null : new Claim(area, area.getName());
    }

    @Override
    protected boolean allowed(Player player, Claim claim, boolean breaking, Location at) {
        return ((Area) claim.key()).hasRoleFlag(player.getUniqueId(), breaking ? Flags.BLOCK_BREAK : Flags.BLOCK_PLACE);
    }

    @Override
    protected boolean allowUnclaimed() {
        return allowWilderness;
    }
}
