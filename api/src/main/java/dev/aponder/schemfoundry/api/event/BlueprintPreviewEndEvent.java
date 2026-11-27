package dev.aponder.schemfoundry.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/** Fired after a preview session ends for any reason. Not cancellable. */
public final class BlueprintPreviewEndEvent extends SchemFoundryEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final String blueprintId;
    private final String reason;

    public BlueprintPreviewEndEvent(Player player, String blueprintId, String reason) {
        this.player = player;
        this.blueprintId = blueprintId;
        this.reason = reason;
    }

    public Player getPlayer() { return player; }

    public String getBlueprintId() { return blueprintId; }

    /** For example CANCELLED, CONFIRMED, TIMEOUT, QUIT, WORLD_CHANGE, SHUTDOWN. */
    public String getReason() { return reason; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
