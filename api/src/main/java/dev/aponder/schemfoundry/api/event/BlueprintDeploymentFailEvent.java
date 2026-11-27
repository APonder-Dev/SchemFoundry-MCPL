package dev.aponder.schemfoundry.api.event;

import dev.aponder.schemfoundry.api.model.DeploymentView;
import org.bukkit.event.HandlerList;

/** Fired when a deployment fails, after any automatic rollback has been attempted. Not cancellable. */
public final class BlueprintDeploymentFailEvent extends SchemFoundryEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final DeploymentView deployment;

    public BlueprintDeploymentFailEvent(DeploymentView deployment) {
        this.deployment = deployment;
    }

    public DeploymentView getDeployment() { return deployment; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
