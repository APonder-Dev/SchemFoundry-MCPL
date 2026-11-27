package dev.aponder.schemfoundry.api.event;

import dev.aponder.schemfoundry.api.model.DeploymentView;
import org.bukkit.event.HandlerList;

/** Fired after a deployment is committed. Not cancellable. */
public final class BlueprintDeploymentCompleteEvent extends SchemFoundryEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final DeploymentView deployment;

    public BlueprintDeploymentCompleteEvent(DeploymentView deployment) {
        this.deployment = deployment;
    }

    public DeploymentView getDeployment() { return deployment; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
