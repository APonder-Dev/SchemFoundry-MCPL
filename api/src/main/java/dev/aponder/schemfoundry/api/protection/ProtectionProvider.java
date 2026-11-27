package dev.aponder.schemfoundry.api.protection;

import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Land-protection integration. Called on the server main thread. Implementations must be
 * conservative: if authorization cannot be established, return DENY or UNKNOWN, never ALLOW.
 */
public interface ProtectionProvider {
    /** Stable identifier, for example {@code worldguard}. */
    String id();

    /** Whether this provider governs the given world. */
    default boolean isApplicable(World world) {
        return true;
    }

    ProtectionResult check(Player player, ProtectionQuery query);
}
