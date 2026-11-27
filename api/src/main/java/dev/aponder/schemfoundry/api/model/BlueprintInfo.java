package dev.aponder.schemfoundry.api.model;

import java.util.Set;

/** Read-only view of a registered blueprint definition. */
public record BlueprintInfo(String id, String displayName, String schematicFile, boolean enabled,
                            Set<PlacementMode> allowedModes, boolean singleUse, int maxUses,
                            boolean excavationEnabled, Set<String> allowedWorlds) {
    public BlueprintInfo {
        allowedModes = Set.copyOf(allowedModes);
        allowedWorlds = Set.copyOf(allowedWorlds);
    }
}
