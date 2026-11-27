package dev.aponder.schemfoundry.api.event;

import dev.aponder.schemfoundry.api.model.PlacementView;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;

/** Fired when a player confirms a validated placement, before any reservation. Cancellable. */
public final class BlueprintPlacementConfirmEvent extends SchemFoundryEvent implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final PlacementView placement;
    private boolean cancelled;

    public BlueprintPlacementConfirmEvent(Player player, PlacementView placement) {
        this.player = player;
        this.placement = placement;
    }

    public Player getPlayer() { return player; }

    public PlacementView getPlacement() { return placement; }

    @Override
    public boolean isCancelled() { return cancelled; }

    @Override
    public void setCancelled(boolean cancel) { this.cancelled = cancel; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
