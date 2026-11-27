package dev.aponder.schemfoundry.service;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.PlacementRestriction;
import dev.aponder.schemfoundry.api.SchemFoundryApi;
import dev.aponder.schemfoundry.api.model.BlueprintInfo;
import dev.aponder.schemfoundry.api.model.DeploymentView;
import dev.aponder.schemfoundry.api.model.PlacementView;
import dev.aponder.schemfoundry.api.protection.ProtectionProvider;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.deployment.DeploymentRecord;
import dev.aponder.schemfoundry.preview.PreviewSession;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Public API implementation. Exposes read-only views; all actions go through the normal guarded paths. */
public final class ApiImpl implements SchemFoundryApi {
    private final SchemFoundryPlugin plugin;

    public ApiImpl(SchemFoundryPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public Collection<BlueprintInfo> blueprints() {
        return plugin.registry().all().stream().map(BlueprintDefinition::info).toList();
    }

    @Override
    public Optional<BlueprintInfo> blueprint(String id) {
        return plugin.registry().get(id).map(BlueprintDefinition::info);
    }

    @Override
    public List<ItemStack> issueBlueprint(String blueprintId, int amount, UUID owner) {
        BlueprintDefinition def = plugin.registry().get(blueprintId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown blueprint " + blueprintId));
        return plugin.issue(def, amount, owner, null);
    }

    @Override
    public boolean startPreview(Player player) {
        return plugin.sessions().begin(player, player.getInventory().getItemInMainHand());
    }

    @Override
    public Optional<PlacementView> activePlacement(Player player) {
        return plugin.sessions().get(player.getUniqueId()).map(s -> (PlacementView) snapshot(s));
    }

    private static PlacementView snapshot(PreviewSession s) {
        var bounds = s.bounds();
        var anchor = s.anchor();
        var report = s.report();
        var mode = s.mode;
        var rotation = s.rotation;
        return new PlacementView() {
            @Override
            public UUID playerId() { return s.playerId; }

            @Override
            public String blueprintId() { return s.def.id; }

            @Override
            public UUID worldId() { return s.worldId; }

            @Override
            public dev.aponder.schemfoundry.api.model.PlacementMode mode() { return mode; }

            @Override
            public dev.aponder.schemfoundry.api.model.Rotation rotation() { return rotation; }

            @Override
            public dev.aponder.schemfoundry.api.model.BlockPosition anchor() { return anchor; }

            @Override
            public dev.aponder.schemfoundry.api.model.BlockBounds bounds() { return bounds; }

            @Override
            public Optional<dev.aponder.schemfoundry.api.model.ValidationReport> report() { return report; }
        };
    }

    @Override
    public void registerProtectionProvider(ProtectionProvider provider) {
        plugin.protection().register(provider);
    }

    @Override
    public void unregisterProtectionProvider(String providerId) {
        plugin.protection().unregister(providerId);
    }

    @Override
    public void registerRestriction(PlacementRestriction restriction) {
        plugin.validator().addRestriction(restriction);
    }

    @Override
    public void unregisterRestriction(String restrictionId) {
        plugin.validator().removeRestriction(restrictionId);
    }

    @Override
    public boolean requestDeployment(Player player) {
        Optional<PreviewSession> s = plugin.sessions().get(player.getUniqueId());
        if (s.isEmpty() || s.get().currentPlan().isEmpty()) {
            return false;
        }
        plugin.controls().deploy(player, s.get(), s.get().currentPlan().get().id());
        return true;
    }

    @Override
    public Optional<DeploymentView> deployment(UUID deploymentId) {
        return plugin.journal().get(deploymentId).map(DeploymentRecord::view);
    }

    @Override
    public List<DeploymentView> history(int limit) {
        return plugin.journal().history(limit);
    }
}
