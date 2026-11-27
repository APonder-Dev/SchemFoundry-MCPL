package dev.aponder.schemfoundry.preview;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.event.BlueprintPreviewEndEvent;
import dev.aponder.schemfoundry.api.event.BlueprintPreviewStartEvent;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.item.BlueprintItems;
import dev.aponder.schemfoundry.item.IssuanceLedger;
import dev.aponder.schemfoundry.preview.ghost.GhostRenderer;
import dev.aponder.schemfoundry.preview.wireframe.WireframeRenderer;
import dev.aponder.schemfoundry.schematic.LoadedSchematic;
import dev.aponder.schemfoundry.schematic.SchematicException;
import dev.aponder.schemfoundry.validation.PlacementRequest;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

/** Owns all preview sessions and drives them from a single repeating main-thread task. */
public final class SessionManager {
    private final SchemFoundryPlugin plugin;
    private final Map<UUID, PreviewSession> sessions = new ConcurrentHashMap<>();
    /** Players whose session is being loaded (prevents duplicate loads from right-click spam). */
    private final java.util.Set<UUID> loading = ConcurrentHashMap.newKeySet();
    private BukkitTask task;
    private long tick;

    public SessionManager(SchemFoundryPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 1L, 1L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
        }
        for (PreviewSession s : new ArrayList<>(sessions.values())) {
            end(s, "SHUTDOWN", false);
        }
    }

    public Optional<PreviewSession> get(UUID player) {
        return Optional.ofNullable(sessions.get(player));
    }

    public Collection<PreviewSession> all() {
        return sessions.values();
    }

    public long tick() {
        return tick;
    }

    /** Starts a session for the blueprint in the player's main hand. Main thread. */
    public boolean begin(Player player, ItemStack stack) {
        Settings s = plugin.settings();
        Optional<BlueprintItems.ItemData> data = plugin.items().read(stack);
        if (data.isEmpty()) {
            plugin.messages().send(player, "item.forged");
            return false;
        }
        BlueprintItems.ItemData d = data.get();
        if (!player.hasPermission("schemfoundry.use") || !player.hasPermission("schemfoundry.preview")) {
            plugin.messages().send(player, "no-permission");
            return false;
        }
        Optional<BlueprintDefinition> def = plugin.registry().get(d.blueprintId());
        if (def.isEmpty() || !def.get().enabled) {
            plugin.messages().send(player, "item.unknown-blueprint", "blueprint", d.blueprintId());
            return false;
        }
        if (!def.get().permission.isEmpty() && !player.hasPermission(def.get().permission)) {
            plugin.messages().send(player, "no-permission");
            return false;
        }
        IssuanceLedger.Status st = plugin.ledger().check(d.token(), d.blueprintId(), player.getUniqueId());
        if (st != IssuanceLedger.Status.OK) {
            plugin.messages().send(player, "item.status." + st.name().toLowerCase(java.util.Locale.ROOT));
            return false;
        }
        if (!s.previewEnabled) {
            plugin.messages().send(player, "preview.disabled");
            return false;
        }
        if (sessions.size() >= s.maxActiveSessions && !sessions.containsKey(player.getUniqueId())) {
            plugin.messages().send(player, "preview.too-many");
            return false;
        }
        BlueprintPreviewStartEvent ev = new BlueprintPreviewStartEvent(player, d.blueprintId());
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            return false;
        }
        UUID pid = player.getUniqueId();
        if (!loading.add(pid)) {
            return false; // a load for this player is already running
        }
        get(pid).ifPresent(old -> end(old, "REPLACED", true));
        plugin.messages().send(player, "preview.loading", "blueprint", def.get().id);
        BlueprintDefinition bd = def.get();
        plugin.validationWorkers().execute(() -> {
            LoadedSchematic schem;
            try {
                schem = plugin.schematics().load(bd);
            } catch (SchematicException | RuntimeException e) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    loading.remove(pid);
                    Player p = Bukkit.getPlayer(pid);
                    if (p != null) {
                        plugin.messages().send(p, "preview.schematic-error", "error", e.getMessage());
                    }
                });
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                loading.remove(pid);
                Player p = Bukkit.getPlayer(pid);
                if (p == null) {
                    return;
                }
                get(pid).ifPresent(old -> end(old, "REPLACED", false));
                PreviewSession session = new PreviewSession(pid, bd, schem, d, p.getWorld().getUID(), plugin.settings());
                if (!bd.allowedModes.contains(session.mode)) {
                    plugin.messages().send(p, "preview.no-modes");
                    return;
                }
                if (session.previewMode == Settings.PreviewMode.GHOST && !canGhost(p, session)) {
                    session.previewMode = Settings.PreviewMode.WIREFRAME;
                }
                Block b = p.getTargetBlockExact(plugin.settings().interactionRange, FluidCollisionMode.NEVER);
                if (b != null) {
                    setTarget(session, b);
                    session.customY = b.getY() + 1;
                } else {
                    // Never fall back to the player's own position: wait until they aim at a block in range.
                    Block feet = p.getLocation().getBlock();
                    session.targetX = feet.getX();
                    session.targetZ = feet.getZ();
                    session.targetY = feet.getY();
                    session.customY = feet.getY();
                    session.targetKnown = false;
                }
                sessions.put(pid, session);
                session.changed(tick);
                plugin.messages().send(p, "preview.started", "blueprint", bd.id, "mode", session.mode.key());
                if (!session.targetKnown) {
                    plugin.messages().send(p, "preview.aim", "range", plugin.settings().interactionRange);
                }
            });
        });
        return true;
    }

    public boolean canGhost(Player p, PreviewSession s) {
        return plugin.settings().ghostEnabled && s.def.allowGhost && p.hasPermission("schemfoundry.preview.ghost");
    }

    private void setTarget(PreviewSession s, Block b) {
        int g = plugin.settings().gridSnap;
        s.targetX = Math.floorDiv(b.getX(), g) * g;
        s.targetZ = Math.floorDiv(b.getZ(), g) * g;
        s.targetY = b.getY();
        s.targetKnown = true;
    }

    public void end(PreviewSession s, String reason, boolean notify) {
        sessions.remove(s.playerId, s);
        if (s.ghost != null) {
            s.ghost.clear();
            s.ghost = null;
        }
        Player p = Bukkit.getPlayer(s.playerId);
        if (p != null) {
            Bukkit.getPluginManager().callEvent(new BlueprintPreviewEndEvent(p, s.def.id, reason));
            if (notify) {
                plugin.messages().send(p, "preview.ended", "reason", reason.toLowerCase(java.util.Locale.ROOT));
            }
            if (s.confirming) {
                p.closeInventory();
            }
        }
    }

    public void end(UUID player, String reason) {
        get(player).ifPresent(s -> end(s, reason, true));
    }

    private void tickAll() {
        long t0 = System.nanoTime();
        try {
            tickAllTimed();
        } finally {
            if (!sessions.isEmpty()) {
                dev.aponder.schemfoundry.util.PerfStats.sessionTick(System.nanoTime() - t0);
            }
        }
    }

    private void tickAllTimed() {
        tick++;
        Settings st = plugin.settings();
        long now = System.currentTimeMillis();
        for (PreviewSession s : new ArrayList<>(sessions.values())) {
            Player p = Bukkit.getPlayer(s.playerId);
            if (p == null) {
                end(s, "QUIT", false);
                continue;
            }
            if (!p.getWorld().getUID().equals(s.worldId)) {
                end(s, "WORLD_CHANGE", true);
                continue;
            }
            if (s.confirming || s.deploying) {
                s.lastActivityMillis = now; // reading the confirmation screen is activity
            }
            if (now - s.lastActivityMillis > st.inactivityTimeoutSeconds * 1000L
                    || now - s.createdMillis > st.sessionTimeoutSeconds * 1000L) {
                end(s, "TIMEOUT", true);
                continue;
            }
            long t = tick + s.phase;
            if (t % 20 == 0 && !holdsToken(p, s.item.token())) {
                end(s, "ITEM_REMOVED", true);
                continue;
            }
            if (t % st.wireRefreshTicks == 0) {
                if (!s.locked && isHolding(p, s)) {
                    Block b = p.getTargetBlockExact(st.interactionRange, FluidCollisionMode.NEVER);
                    if (b != null) {
                        int g = st.gridSnap;
                        int nx = Math.floorDiv(b.getX(), g) * g;
                        int nz = Math.floorDiv(b.getZ(), g) * g;
                        boolean moved = nx != s.targetX || nz != s.targetZ;
                        boolean yMoved = s.mode == PlacementMode.SURFACE && b.getY() != s.targetY;
                        if (moved || yMoved) {
                            setTarget(s, b);
                            s.changed(tick);
                        }
                    }
                }
                render(p, s, st);
                status(p, s, st);
            }
            boolean due = s.currentPlan().isEmpty() ? tick - s.lastChangeTick >= st.validateDelayTicks
                    : !s.confirming && now - s.plan.createdAt() > st.revalidateSeconds * 1000L;
            if (s.targetKnown && !s.validating && !s.deploying && due) {
                validate(p, s);
            }
            if (s.ghost != null) {
                s.ghost.tick(tick, st);
            }
        }
    }

    private void validate(Player p, PreviewSession s) {
        dev.aponder.schemfoundry.util.PerfStats.validation();
        s.validating = true;
        long rev = s.revision;
        s.validatingRevision = rev;
        PlacementRequest req = new PlacementRequest(s.playerId, s.def, s.schematic, p.getWorld(), s.targetX, s.targetZ,
                s.customY, s.mode, s.rotation, rev, p.hasPermission("schemfoundry.bypass.limits"));
        plugin.validator().validate(p, req, () -> sessions.get(s.playerId) != s || s.revision != rev, plan -> {
            s.validating = false;
            if (plan == null || sessions.get(s.playerId) != s || plan.revision() != s.revision) {
                return;
            }
            s.plan = plan;
            Player now = Bukkit.getPlayer(s.playerId);
            if (now != null) {
                updateGhost(now, s);
                if (!plan.report().valid() && !plan.report().issues().isEmpty()) {
                    ValidationIssue first = plan.report().issues().get(0);
                    if (plugin.settings().debug) {
                        plugin.getLogger().info("Validation of " + s.def.id + " for " + now.getName() + ": "
                                + first.code() + " " + first.message());
                    }
                }
            }
        });
    }

    public void updateGhost(Player p, PreviewSession s) {
        if (s.previewMode != Settings.PreviewMode.GHOST || !canGhost(p, s)) {
            if (s.ghost != null) {
                s.ghost.clear();
                s.ghost = null;
            }
            return;
        }
        Optional<ValidatedPlan> plan = s.currentPlan();
        if (plan.isEmpty() || plan.get().template() == null) {
            return;
        }
        if (s.ghost == null) {
            s.ghost = new GhostRenderer(p, p.getWorld());
        }
        if (!s.ghost.target(plan.get(), s.ghostStyle, s.layer, plugin.settings())) {
            s.ghost.clear();
            s.ghost = null;
            s.previewMode = Settings.PreviewMode.WIREFRAME;
            if (!s.ghostFallbackNotified) {
                s.ghostFallbackNotified = true;
                plugin.messages().send(p, "preview.ghost-fallback");
            }
        }
    }

    private void render(Player p, PreviewSession s, Settings st) {
        Optional<ValidatedPlan> plan = s.currentPlan();
        Color color;
        List<BlockPosition> conflicts = List.of();
        if (plan.isEmpty()) {
            color = st.useAdjustingColor && tick - s.lastChangeTick < st.validateDelayTicks ? st.colorAdjusting
                    : st.colorPending;
        } else if (plan.get().report().valid()) {
            color = st.colorValid;
        } else {
            color = st.colorInvalid;
            List<BlockPosition> c = new ArrayList<>();
            plan.get().report().issues().forEach(i -> c.addAll(i.samples()));
            conflicts = c;
        }
        var bounds = s.bounds();
        var anchor = s.anchor();
        int fx = s.rotation.rotateX(0, -1);
        int fz = s.rotation.rotateZ(0, -1);
        // Global particle budget: sessions render on different ticks, so about N / refresh render per tick.
        int perTick = Math.max(1, (sessions.size() + st.wireRefreshTicks - 1) / st.wireRefreshTicks);
        int budget = Math.min(st.wireMaxParticles, st.wireGlobalParticlesPerTick / perTick);
        int sent = WireframeRenderer.render(p, bounds, anchor.x(), anchor.y(), anchor.z(), fx, fz, color, conflicts, st,
                budget);
        dev.aponder.schemfoundry.util.PerfStats.particles(sent);
    }

    private void status(Player p, PreviewSession s, Settings st) {
        Optional<ValidatedPlan> plan = s.currentPlan();
        String text;
        if (!s.targetKnown) {
            text = plugin.messages().get("status.aim");
        } else if (plan.isEmpty()) {
            text = plugin.messages().get("status.pending");
        } else if (plan.get().report().valid()) {
            text = plugin.messages().get("status.valid", "excavate", plan.get().report().excavations());
        } else {
            ValidationIssue first = plan.get().report().issues().isEmpty() ? null : plan.get().report().issues().get(0);
            text = plugin.messages().get("status.invalid", "reason", first == null ? "unknown" : first.message());
        }
        // Re-send only when the text changes, or before the client's action bar fades.
        if (!text.equals(s.lastBar) || tick - s.lastBarTick >= st.actionBarIntervalTicks) {
            plugin.messages().actionBarText(p, text);
            s.lastBar = text;
            s.lastBarTick = tick;
        }
    }

    /**
     * A real block changed: previews whose area includes it are re-validated (so a green box is never shown for a
     * world that has changed) and the shared chunk snapshot is dropped.
     */
    /** An area changed (SchemFoundry's own build or rollback): drop snapshots and re-validate previews there. */
    public void areaChanged(org.bukkit.World world, dev.aponder.schemfoundry.api.model.BlockBounds area) {
        plugin.validator().invalidateArea(world, area);
        for (PreviewSession s : sessions.values()) {
            if (s.worldId.equals(world.getUID()) && s.plan != null && !s.confirming && !s.deploying
                    && s.plan.bounds().expand(1).intersects(area)) {
                s.changed(tick);
            }
        }
    }

    public void worldChanged(org.bukkit.World world, int x, int y, int z) {
        plugin.validator().invalidateSnapshot(world, x >> 4, z >> 4);
        for (PreviewSession s : sessions.values()) {
            if (!s.worldId.equals(world.getUID()) || s.plan == null || s.confirming || s.deploying) {
                continue;
            }
            if (s.plan.bounds().expand(1).contains(x, y, z)) {
                s.changed(tick);
            }
        }
    }

    public boolean isHolding(Player p, PreviewSession s) {
        Optional<BlueprintItems.ItemData> d = plugin.items().read(p.getInventory().getItemInMainHand());
        return d.isPresent() && d.get().token().equals(s.item.token());
    }

    private boolean holdsToken(Player p, UUID token) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (it != null && plugin.items().isBlueprint(it)) {
                Optional<BlueprintItems.ItemData> d = plugin.items().read(it);
                if (d.isPresent() && d.get().token().equals(token)) {
                    return true;
                }
            }
        }
        return false;
    }

    public void touch(PreviewSession s) {
        s.lastActivityMillis = System.currentTimeMillis();
    }
}
