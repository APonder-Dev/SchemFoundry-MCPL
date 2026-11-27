package dev.aponder.schemfoundry.api.event;

import dev.aponder.schemfoundry.api.model.PlacementView;
import dev.aponder.schemfoundry.api.model.ValidationReport;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/**
 * Fired after built-in validation of a placement completes successfully. Listeners may add a denial
 * with {@link #deny(String)}; they can never turn a failed validation into a passing one.
 */
public final class BlueprintPlacementValidateEvent extends SchemFoundryEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final PlacementView placement;
    private final ValidationReport report;
    private String denial;

    public BlueprintPlacementValidateEvent(Player player, PlacementView placement, ValidationReport report) {
        this.player = player;
        this.placement = placement;
        this.report = report;
    }

    public Player getPlayer() { return player; }

    public PlacementView getPlacement() { return placement; }

    public ValidationReport getReport() { return report; }

    public void deny(String reason) { this.denial = reason; }

    public String getDenial() { return denial; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
