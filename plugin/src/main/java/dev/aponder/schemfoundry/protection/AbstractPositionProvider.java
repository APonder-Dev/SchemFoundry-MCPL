package dev.aponder.schemfoundry.protection;

import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.protection.ProtectionAction;
import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.api.protection.ProtectionResult;
import java.util.HashSet;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Base for claim plugins that answer "may this player break/place at this location". Every modified position is
 * resolved to its claim; each (claim, action) pair is checked once. REPLACE needs both break and place.
 */
public abstract class AbstractPositionProvider implements ProtectionProvider {
    /** Result of a single claim lookup. */
    public record Claim(Object key, String name) {
    }

    /** @return the claim at the position, or null for unclaimed land */
    protected abstract Claim claimAt(Player player, World world, int x, int y, int z);

    /** @return true if the player may perform the action inside the claim */
    protected abstract boolean allowed(Player player, Claim claim, boolean breaking, Location at);

    /** Whether unclaimed land (wilderness) is allowed. */
    protected abstract boolean allowUnclaimed();

    /** Optional: deduplicate lookups by column (2D claim systems). */
    protected boolean columnClaims() {
        return false;
    }

    @Override
    public ProtectionResult check(Player player, ProtectionQuery query) {
        World world = query.world();
        Set<Object> checked = new HashSet<>();
        Set<Long> columns = new HashSet<>();
        ProtectionResult[] denial = {null};
        for (ProtectionAction action : ProtectionAction.values()) {
            boolean breaking = action == ProtectionAction.BREAK || action == ProtectionAction.REPLACE;
            boolean placing = action != ProtectionAction.BREAK;
            columns.clear();
            query.forEach(action, (x, y, z) -> {
                if (columnClaims() && !columns.add(((long) x << 32) ^ (z & 0xFFFFFFFFL))) {
                    return true;
                }
                Claim c = claimAt(player, world, x, y, z);
                BlockPosition sample = new BlockPosition(x, y, z);
                if (c == null) {
                    if (!allowUnclaimed()) {
                        denial[0] = ProtectionResult.deny(id(), "Blueprints may only be placed in claimed land.", sample);
                        return false;
                    }
                    return true;
                }
                Location at = new Location(world, x + 0.5, y, z + 0.5);
                if (breaking && checked.add(java.util.List.of(c.key(), "break"))
                        && !allowed(player, c, true, at)) {
                    denial[0] = ProtectionResult.deny(id(), "This structure intersects protected land ("
                            + c.name() + ").", sample);
                    return false;
                }
                if (placing && checked.add(java.util.List.of(c.key(), "place"))
                        && !allowed(player, c, false, at)) {
                    denial[0] = ProtectionResult.deny(id(), "This structure intersects protected land ("
                            + c.name() + ").", sample);
                    return false;
                }
                return true;
            });
            if (denial[0] != null) {
                return denial[0];
            }
        }
        return ProtectionResult.allow(id());
    }
}
