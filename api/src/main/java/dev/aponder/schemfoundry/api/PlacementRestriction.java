package dev.aponder.schemfoundry.api;

import dev.aponder.schemfoundry.api.model.PlacementView;
import java.util.Optional;
import org.bukkit.entity.Player;

/** Extra placement rule supplied by another plugin. Called on the main thread during validation. */
public interface PlacementRestriction {
    String id();

    /** @return a denial reason, or empty to allow */
    Optional<String> test(Player player, PlacementView placement);
}
