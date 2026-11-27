package dev.aponder.schemfoundry.protection.bentobox;

import dev.aponder.schemfoundry.protection.AbstractPositionProvider;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import world.bentobox.bentobox.BentoBox;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.database.objects.Island;
import world.bentobox.bentobox.lists.Flags;

/**
 * BentoBox (2.x, BSkyBlock/AcidIsland/...): only applies to BentoBox game worlds. Inside them every position must
 * lie on an island whose BREAK_BLOCKS / PLACE_BLOCKS flags allow the player; space between islands is denied.
 */
public final class BentoBoxProvider extends AbstractPositionProvider {
    public BentoBoxProvider(ConfigurationSection cfg) {
        if (BentoBox.getInstance() == null) {
            throw new IllegalStateException("BentoBox is not initialised");
        }
    }

    @Override
    public String id() {
        return "bentobox";
    }

    @Override
    public boolean isApplicable(World world) {
        return BentoBox.getInstance().getIWM().inWorld(world);
    }

    @Override
    protected Claim claimAt(Player player, World world, int x, int y, int z) {
        return BentoBox.getInstance().getIslands().getProtectedIslandAt(new Location(world, x, y, z))
                .map(i -> new Claim(i.getUniqueId(), i.getName() == null ? "an island" : "island " + i.getName()))
                .orElse(null);
    }

    @Override
    protected boolean allowed(Player player, Claim claim, boolean breaking, Location at) {
        Island island = BentoBox.getInstance().getIslands().getProtectedIslandAt(at).orElse(null);
        return island != null && island.isAllowed(User.getInstance(player), breaking ? Flags.BREAK_BLOCKS : Flags.PLACE_BLOCKS);
    }

    @Override
    protected boolean allowUnclaimed() {
        return false;
    }
}
