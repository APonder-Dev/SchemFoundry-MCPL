package dev.aponder.schemfoundry.protection;

import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import dev.aponder.schemfoundry.api.protection.ProtectionQuery;
import dev.aponder.schemfoundry.api.protection.ProtectionResult;
import org.bukkit.entity.Player;

/** Registered when a protection plugin is installed but its adapter cannot be used: always denies. */
public final class FailClosedProvider implements ProtectionProvider {
    private final String id;
    private final String reason;

    public FailClosedProvider(String id, String reason) {
        this.id = id;
        this.reason = reason;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public ProtectionResult check(Player player, ProtectionQuery query) {
        return ProtectionResult.deny(id, "Land permissions cannot be verified: " + reason, null);
    }
}
