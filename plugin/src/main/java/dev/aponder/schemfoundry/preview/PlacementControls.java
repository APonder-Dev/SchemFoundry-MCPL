package dev.aponder.schemfoundry.preview;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.event.BlueprintPlacementConfirmEvent;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.deployment.DeploymentActor;
import dev.aponder.schemfoundry.gui.ConfirmGui;
import dev.aponder.schemfoundry.validation.PlacementValidator;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Shared actions behind clicks, the GUI and commands. Main thread. */
public final class PlacementControls {
    private final SchemFoundryPlugin plugin;

    public PlacementControls(SchemFoundryPlugin plugin) {
        this.plugin = plugin;
    }

    private SessionManager sessions() {
        return plugin.sessions();
    }

    public void rotate(Player p, PreviewSession s) {
        if (!s.def.allowRotation || !p.hasPermission("schemfoundry.rotate")) {
            plugin.messages().send(p, "preview.rotation-disabled");
            return;
        }
        s.rotation = s.rotation.next();
        s.changed(sessions().tick());
        plugin.messages().actionBar(p, "preview.rotated", "degrees", s.rotation.degrees());
    }

    public void cycleMode(Player p, PreviewSession s) {
        List<PlacementMode> order = List.of(PlacementMode.SURFACE, PlacementMode.CUSTOM_Y, PlacementMode.BEDROCK);
        int idx = order.indexOf(s.mode);
        for (int i = 1; i <= order.size(); i++) {
            PlacementMode m = order.get((idx + i) % order.size());
            if (s.def.allowedModes.contains(m) && p.hasPermission("schemfoundry.place." + m.key())) {
                setMode(p, s, m);
                return;
            }
        }
        plugin.messages().send(p, "preview.no-modes");
    }

    public boolean setMode(Player p, PreviewSession s, PlacementMode m) {
        if (!s.def.allowedModes.contains(m)) {
            plugin.messages().send(p, "preview.mode-not-allowed", "mode", m.key());
            return false;
        }
        if (!p.hasPermission("schemfoundry.place." + m.key())) {
            plugin.messages().send(p, "no-permission");
            return false;
        }
        s.mode = m;
        if (m == PlacementMode.CUSTOM_Y && !s.customYSet) {
            s.customY = s.targetY + 1;
        }
        s.changed(sessions().tick());
        plugin.messages().send(p, "preview.mode", "mode", m.key());
        return true;
    }

    public void setY(Player p, PreviewSession s, String arg) {
        int y;
        try {
            if (arg.startsWith("+")) {
                y = s.customY + Integer.parseInt(arg.substring(1));
            } else if (arg.startsWith("~")) {
                y = s.customY + (arg.length() == 1 ? 0 : Integer.parseInt(arg.substring(1)));
            } else {
                y = Integer.parseInt(arg);
            }
        } catch (NumberFormatException e) {
            plugin.messages().send(p, "command.invalid-number", "value", arg);
            return;
        }
        if (s.mode != PlacementMode.CUSTOM_Y && !setMode(p, s, PlacementMode.CUSTOM_Y)) {
            return;
        }
        s.customY = y;
        s.customYSet = true;
        s.changed(sessions().tick());
        plugin.messages().send(p, "preview.y", "y", y);
    }

    public void toggleLock(Player p, PreviewSession s) {
        s.locked = !s.locked;
        sessions().touch(s);
        plugin.messages().send(p, s.locked ? "preview.locked" : "preview.unlocked");
    }

    public void setPreviewMode(Player p, PreviewSession s, Settings.PreviewMode mode) {
        if (!plugin.settings().allowPreviewSwitching) {
            plugin.messages().send(p, "preview.switching-disabled");
            return;
        }
        if (mode == Settings.PreviewMode.GHOST && !sessions().canGhost(p, s)) {
            plugin.messages().send(p, "preview.ghost-unavailable");
            return;
        }
        if (!p.hasPermission("schemfoundry.preview." + mode.name().toLowerCase(Locale.ROOT))) {
            plugin.messages().send(p, "no-permission");
            return;
        }
        s.previewMode = mode;
        s.ghostFallbackNotified = false;
        sessions().updateGhost(p, s);
        plugin.messages().send(p, "preview.preview-mode", "mode", mode.name().toLowerCase(Locale.ROOT));
    }

    public void setGhostStyle(Player p, PreviewSession s, Settings.GhostStyle style) {
        Settings st = plugin.settings();
        if (style == Settings.GhostStyle.LAYER && (!st.ghostLayers || !p.hasPermission("schemfoundry.preview.layers"))) {
            plugin.messages().send(p, "preview.ghost-unavailable");
            return;
        }
        if (style == Settings.GhostStyle.CUTAWAY && !st.ghostCutaway) {
            plugin.messages().send(p, "preview.ghost-unavailable");
            return;
        }
        s.ghostStyle = style;
        if (s.previewMode != Settings.PreviewMode.GHOST) {
            setPreviewMode(p, s, Settings.PreviewMode.GHOST);
        } else {
            sessions().updateGhost(p, s);
        }
        plugin.messages().send(p, "preview.ghost-style", "style", style.name().toLowerCase(Locale.ROOT));
    }

    public void setLayer(Player p, PreviewSession s, String arg) {
        int height = s.schematic.sizeY();
        int layer = s.layer;
        if (arg.equalsIgnoreCase("up")) {
            layer++;
        } else if (arg.equalsIgnoreCase("down")) {
            layer--;
        } else {
            try {
                layer = Integer.parseInt(arg);
            } catch (NumberFormatException e) {
                plugin.messages().send(p, "command.invalid-number", "value", arg);
                return;
            }
        }
        s.layer = Math.max(0, Math.min(height - 1, layer));
        if (s.ghostStyle != Settings.GhostStyle.LAYER) {
            setGhostStyle(p, s, Settings.GhostStyle.LAYER);
        } else {
            sessions().updateGhost(p, s);
        }
        plugin.messages().send(p, "preview.layer", "layer", s.layer, "max", height - 1);
    }

    /** Opens the confirmation GUI (or deploys directly when confirmation is disabled). */
    public void confirm(Player p, PreviewSession s) {
        Optional<ValidatedPlan> plan = s.currentPlan();
        if (!s.targetKnown) {
            plugin.messages().send(p, "preview.aim", "range", plugin.settings().interactionRange);
            return;
        }
        if (plan.isEmpty()) {
            plugin.messages().send(p, "confirm.pending");
            return;
        }
        if (!plan.get().report().valid()) {
            List<ValidationIssue> issues = plan.get().report().issues();
            plugin.messages().send(p, "confirm.invalid", "reason", issues.isEmpty() ? "unknown" : issues.get(0).message());
            return;
        }
        if (!p.hasPermission("schemfoundry.place") || !p.hasPermission("schemfoundry.place." + s.mode.key())) {
            plugin.messages().send(p, "no-permission");
            return;
        }
        if (plugin.settings().requireConfirmation) {
            s.confirming = true;
            ConfirmGui.open(plugin, p, s, plan.get());
        } else {
            deploy(p, s, plan.get().id());
        }
    }

    /** Final confirmation, bound to the exact plan id that was displayed. */
    public void deploy(Player p, PreviewSession s, java.util.UUID planId) {
        if (s.deploying || sessions().get(s.playerId).orElse(null) != s) {
            return; // double click or session already finished: ignore silently
        }
        s.confirming = false;
        Optional<ValidatedPlan> plan = s.currentPlan();
        if (plan.isEmpty() || !plan.get().id().equals(planId)) {
            plugin.messages().send(p, "confirm.stale");
            return;
        }
        if (!plan.get().report().valid()) {
            plugin.messages().send(p, "confirm.invalid", "reason", "validation failed");
            return;
        }
        BlueprintPlacementConfirmEvent ev = new BlueprintPlacementConfirmEvent(p, PlacementValidator.view(plan.get()));
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            return;
        }
        s.deploying = true;
        Optional<String> err = plugin.deployments().start(p, new DeploymentActor(p.getUniqueId(), p.getName(), false),
                plan.get(), s.item.token());
        s.deploying = false;
        if (err.isPresent()) {
            plugin.messages().send(p, "deploy.refused", "reason", err.get());
            s.changed(sessions().tick()); // force a fresh validation
            return;
        }
        sessions().end(s, "CONFIRMED", false);
    }
}
