package dev.aponder.schemfoundry.api.event;

import dev.aponder.schemfoundry.api.model.DeploymentView;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;

/**
 * Fired after the snapshot and final revalidation, immediately before the first world modification.
 * Cancellable: cancelling aborts the deployment with no world changes.
 */
public final class BlueprintExcavationStartEvent extends SchemFoundryEvent implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final DeploymentView deployment;
    private final long excavations;
    private boolean cancelled;

    public BlueprintExcavationStartEvent(DeploymentView deployment, long excavations) {
        this.deployment = deployment;
        this.excavations = excavations;
    }

    public DeploymentView getDeployment() { return deployment; }

    public long getExcavations() { return excavations; }

    @Override
    public boolean isCancelled() { return cancelled; }

    @Override
    public void setCancelled(boolean cancel) { this.cancelled = cancel; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
