package dev.aponder.schemfoundry.protection.residence;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.containers.Flags;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.ResidencePermissions;
import dev.aponder.schemfoundry.protection.AbstractPositionProvider;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * Residence (6.x): the destroy/place flags (falling back to build, like Residence itself) of every residence or
 * sub-zone touched.
 */
public final class ResidenceProvider extends AbstractPositionProvider {
    private final boolean allowUnclaimed;

    public ResidenceProvider(ConfigurationSection cfg) {
        allowUnclaimed = cfg.getBoolean("allow-unclaimed", true);
        if (Residence.getInstance() == null) {
            throw new IllegalStateException("Residence is not initialised");
        }
    }

    @Override
    public String id() {
        return "residence";
    }

    @Override
    protected Claim claimAt(Player player, World world, int x, int y, int z) {
        ClaimedResidence res = Residence.getInstance().getResidenceManager().getByLoc(new Location(world, x, y, z));
        return res == null ? null : new Claim(res, "residence " + res.getName());
    }

    @Override
    protected boolean allowed(Player player, Claim claim, boolean breaking, Location at) {
        ResidencePermissions perms = ((ClaimedResidence) claim.key()).getPermissions();
        boolean build = perms.playerHas(player, Flags.build, true);
        return perms.playerHas(player, breaking ? Flags.destroy : Flags.place, build);
    }

    @Override
    protected boolean allowUnclaimed() {
        return allowUnclaimed;
    }
}
