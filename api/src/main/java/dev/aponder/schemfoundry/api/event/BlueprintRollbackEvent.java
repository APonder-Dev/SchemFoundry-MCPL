package dev.aponder.schemfoundry.api.event;

import dev.aponder.schemfoundry.api.model.DeploymentView;
import org.bukkit.event.HandlerList;

/** Fired after a rollback attempt finishes. Not cancellable. */
public final class BlueprintRollbackEvent extends SchemFoundryEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final DeploymentView deployment;
    private final long restored;
    private final long conflicts;

    public BlueprintRollbackEvent(DeploymentView deployment, long restored, long conflicts) {
        this.deployment = deployment;
        this.restored = restored;
        this.conflicts = conflicts;
    }

    public DeploymentView getDeployment() { return deployment; }

    public long getRestored() { return restored; }

    /** Positions left untouched because they changed after the deployment wrote them. */
    public long getConflicts() { return conflicts; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
