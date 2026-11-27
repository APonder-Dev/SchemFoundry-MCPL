package dev.aponder.schemfoundry.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;

/** Fired before a preview session starts. Cancellable: cancelling prevents the session. */
public final class BlueprintPreviewStartEvent extends SchemFoundryEvent implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final String blueprintId;
    private boolean cancelled;

    public BlueprintPreviewStartEvent(Player player, String blueprintId) {
        this.player = player;
        this.blueprintId = blueprintId;
    }

    public Player getPlayer() { return player; }

    public String getBlueprintId() { return blueprintId; }

    @Override
    public boolean isCancelled() { return cancelled; }

    @Override
    public void setCancelled(boolean cancel) { this.cancelled = cancel; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
