package dev.aponder.schemfoundry.api.event;

import dev.aponder.schemfoundry.api.model.DeploymentView;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;

/**
 * Fired after the blueprint token and region are reserved, before the recovery snapshot is taken.
 * Cancellable: cancelling releases the reservation without touching the world.
 */
public final class BlueprintDeploymentStartEvent extends SchemFoundryEvent implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final DeploymentView deployment;
    private boolean cancelled;

    public BlueprintDeploymentStartEvent(DeploymentView deployment) {
        this.deployment = deployment;
    }

    public DeploymentView getDeployment() { return deployment; }

    @Override
    public boolean isCancelled() { return cancelled; }

    @Override
    public void setCancelled(boolean cancel) { this.cancelled = cancel; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
