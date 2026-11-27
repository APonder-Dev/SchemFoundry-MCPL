package dev.aponder.schemfoundry.api;

import dev.aponder.schemfoundry.api.model.BlueprintInfo;
import dev.aponder.schemfoundry.api.model.DeploymentView;
import dev.aponder.schemfoundry.api.model.PlacementView;
import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Public SchemFoundry API, available through Bukkit's ServicesManager or {@link SchemFoundryProvider}.
 * All methods must be called on the server main thread unless stated otherwise. No method in this API
 * bypasses validation, protection checks, item redemption or the deployment journal.
 */
public interface SchemFoundryApi {
    Collection<BlueprintInfo> blueprints();

    Optional<BlueprintInfo> blueprint(String id);

    /**
     * Issues new authorized blueprint items. Each item receives its own server-side issuance record.
     *
     * @param owner optional owner restriction (null = anyone may use it)
     */
    List<ItemStack> issueBlueprint(String blueprintId, int amount, UUID owner);

    /** Starts a preview session using the blueprint item the player is holding in their main hand. */
    boolean startPreview(Player player);

    Optional<PlacementView> activePlacement(Player player);

    void registerProtectionProvider(ProtectionProvider provider);

    void unregisterProtectionProvider(String providerId);

    void registerRestriction(PlacementRestriction restriction);

    void unregisterRestriction(String restrictionId);

    /**
     * Requests deployment of the player's current, already validated placement. Equivalent to the
     * player confirming: the full revalidation and transaction path is always used.
     */
    boolean requestDeployment(Player player);

    Optional<DeploymentView> deployment(UUID deploymentId);

    /** Most recent deployments first. Safe to call from any thread. */
    List<DeploymentView> history(int limit);
}
