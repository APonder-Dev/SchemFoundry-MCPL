package dev.aponder.schemfoundry.deployment;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.event.BlueprintDeploymentCompleteEvent;
import dev.aponder.schemfoundry.api.event.BlueprintDeploymentFailEvent;
import dev.aponder.schemfoundry.api.event.BlueprintDeploymentStartEvent;
import dev.aponder.schemfoundry.api.event.BlueprintExcavationStartEvent;
import dev.aponder.schemfoundry.api.event.BlueprintRollbackEvent;
import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.DeploymentState;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.economy.Charge;
import dev.aponder.schemfoundry.item.BlueprintItems;
import dev.aponder.schemfoundry.item.IssuanceLedger;
import dev.aponder.schemfoundry.placement.Classification;
import dev.aponder.schemfoundry.placement.PlanClassifier;
import dev.aponder.schemfoundry.schematic.ClipboardSampler;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Deployment transaction engine. State machine:
 * CREATED -> RESERVING -> SNAPSHOTTING -> EXCAVATING -> PASTING -> VERIFYING -> COMMITTING -> COMPLETED,
 * with CANCELLED (failure before any world change) and FAILED -> ROLLING_BACK -> ROLLED_BACK |
 * RECOVERY_REQUIRED (failure after world changes). Each transition is persisted before the stage starts.
 */
public final class DeploymentService {
    private final SchemFoundryPlugin plugin;
    private final ExecutorService executor;
    private final AtomicBoolean shuttingDown = new AtomicBoolean();
    private final WorldEditor editor = new WorldEditor();

    public DeploymentService(SchemFoundryPlugin plugin, int threads) {
        this.plugin = plugin;
        FaultInjection.announce(plugin.getLogger());
        AtomicInteger n = new AtomicInteger();
        this.executor = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(256),
                r -> {
                    Thread t = new Thread(r, "SchemFoundry-Deploy-" + n.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                });
    }

    public WorldEditor editor() {
        return editor;
    }

    public ExecutorService executor() {
        return executor;
    }

    public Path snapshotDir(UUID deploymentId) {
        return plugin.dataPath().resolve("recovery").resolve(deploymentId.toString());
    }

    /**
     * Main thread. Reserves the token and region, charges costs and starts the pipeline.
     *
     * @return empty on success, otherwise a player-facing denial reason
     */
    public Optional<String> start(Player player, DeploymentActor actor, ValidatedPlan plan, UUID token) {
        Settings s = plugin.settings();
        if (shuttingDown.get()) {
            return Optional.of("The server is shutting down.");
        }
        if (!plan.report().valid() || plan.template() == null || plan.classification() == null) {
            return Optional.of("This placement has not passed validation.");
        }
        // The plan is re-classified against a fresh snapshot right before building, so this is only a sanity bound.
        if (System.currentTimeMillis() - plan.createdAt() > 300_000) {
            return Optional.of("The validation result expired; please wait for it to refresh.");
        }
        DeploymentJournal journal = plugin.journal();
        long active = journal.activeCount();
        if (active >= (long) s.maxConcurrentDeployments + s.maxQueuedDeployments) {
            return Optional.of("Too many deployments are waiting; try again shortly.");
        }
        if (journal.activeCount(actor.id()) >= s.maxDeploymentsPerPlayer) {
            return Optional.of("You already have a deployment in progress.");
        }
        boolean bypass = player != null && player.hasPermission("schemfoundry.bypass.limits");
        IssuanceLedger ledger = plugin.ledger();
        if (!bypass && player != null) {
            if (plan.def().maxUsesPerPlayer > 0 && ledger.usage(actor.id(), plan.def().id) >= plan.def().maxUsesPerPlayer) {
                return Optional.of("You have reached the usage limit for this blueprint.");
            }
            long last = ledger.lastUse(actor.id(), plan.def().id);
            long wait = last + plan.def().cooldownSeconds * 1000L - System.currentTimeMillis();
            if (plan.def().cooldownSeconds > 0 && wait > 0) {
                return Optional.of("This blueprint is on cooldown for " + (wait / 1000 + 1) + " more seconds.");
            }
        }
        if (player != null) {
            Optional<String> missing = plugin.costs().missing(player, plan.def());
            if (missing.isPresent()) {
                return Optional.of("You cannot afford this blueprint: " + missing.get() + ".");
            }
        }

        long mainStart = System.nanoTime();
        DeploymentRecord r = new DeploymentRecord();
        UUID id = UUID.randomUUID();
        r.id = id.toString();
        r.playerId = actor.id().toString();
        r.playerName = actor.name();
        r.blueprintId = plan.def().id;
        r.token = token.toString();
        r.schematicFile = plan.def().schematic;
        r.schematicHash = plan.schematic().hash();
        r.worldId = plan.worldId().toString();
        r.worldName = plan.worldName();
        r.ax = plan.ax();
        r.ay = plan.ay();
        r.az = plan.az();
        r.rotation = plan.rotation();
        r.mode = plan.mode();
        r.excavate = plan.excavate();
        BlockBounds b = plan.bounds();
        r.bounds = new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()};
        r.excavations = plan.report().excavations();
        r.placements = plan.report().placements();
        r.replacements = plan.report().replacements();
        // Order: reserve the token (one small append), lock, charge, then a single journal write. A crash between
        // the reservation and the journal write leaves an orphaned reservation, which startup recovery releases.
        IssuanceLedger.Status st;
        try {
            st = ledger.reserve(token, plan.def().id, player == null ? null : actor.id(), id);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Cannot write the blueprint ledger; refusing deployment", e);
            return Optional.of("The blueprint ledger could not be written; nothing was changed.");
        }
        if (st != IssuanceLedger.Status.OK) {
            return Optional.of(switch (st) {
                case RESERVED -> "This blueprint is already being deployed.";
                case EXHAUSTED -> "This blueprint has already been used.";
                case REVOKED -> "This blueprint has been revoked.";
                case WRONG_OWNER -> "This blueprint belongs to another player.";
                default -> "This blueprint is not recognised by the server.";
            });
        }
        r.redemption = "RESERVED";
        if (s.lockOverlapping() && !plugin.locks().tryLock(id, plan.worldId(), b)) {
            releaseQuietly(r);
            return Optional.of("Another deployment is in progress in this area.");
        }
        try {
            if (player != null) {
                r.charge = plugin.costs().charge(player, plan.def());
            }
            r.state = DeploymentState.RESERVING;
            journal.create(r);
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Deployment could not be started", e);
            releaseQuietly(r);
            refundQuietly(r);
            plugin.locks().unlock(id);
            return Optional.of("The deployment could not be started: " + e.getMessage());
        }
        r.timings.put("start-main", (System.nanoTime() - mainStart) / 1_000_000);
        BlueprintDeploymentStartEvent ev = new BlueprintDeploymentStartEvent(r.view());
        Bukkit.getPluginManager().callEvent(ev);
        if (ev.isCancelled()) {
            cancel(r, "cancelled by another plugin");
            return Optional.of("The deployment was cancelled.");
        }
        if (actor.skipProtection()) {
            plugin.audit().record(actor.name(), "DEPLOY_WITHOUT_PLAYER_PROTECTION", "deployment=" + r.id);
        }
        if (player != null) {
            if (active >= s.maxConcurrentDeployments) {
                plugin.messages().send(player, "deploy.queued", "position", active - s.maxConcurrentDeployments + 1);
            } else {
                plugin.messages().send(player, "deploy.started", "blueprint", plan.def().id);
            }
        }
        try {
            executor.execute(() -> pipeline(r, plan, actor));
        } catch (RuntimeException e) {
            cancel(r, "executor rejected the job");
            return Optional.of("The server is busy; try again shortly.");
        }
        return Optional.empty();
    }

    private void pipeline(DeploymentRecord r, ValidatedPlan plan, DeploymentActor actor) {
        long deadline = System.currentTimeMillis() + plugin.settings().maxDeploymentSeconds * 1000L;
        World world = Bukkit.getWorld(plan.worldId());
        boolean worldTouched = false;
        Clipboard before = null;
        Clipboard expected = null;
        try {
            if (world == null) {
                throw new DeploymentException("The world is no longer loaded.");
            }
            plugin.journal().transition(r, DeploymentState.SNAPSHOTTING, "capturing recovery snapshot");
            Path dir = snapshotDir(r.uuid());
            ensureStorage();
            BlockBounds bounds = r.boundsValue();
            BlockBounds snap = clampY(bounds.expand(1), world);
            if (snap.volume() > plugin.settings().maxSnapshotBlocks) {
                throw new DeploymentException("The recovery snapshot would exceed the configured size limit.");
            }
            long t = System.nanoTime();
            before = editor.capture(world, snap);
            editor.write(before, dir.resolve("before.schem"));
            time(r, "snapshot", t);
            t = System.nanoTime();
            Classification cls = PlanClassifier.classify(plan.template(), plan.ax(), plan.ay(), plan.az(),
                    new ClipboardSampler(before), plan.rules(), 8);
            time(r, "classify", t);
            if (!cls.issues().isEmpty()) {
                ValidationIssue first = cls.issues().get(0);
                throw new DeploymentException("The area changed since validation: " + first.message());
            }
            expected = editor.expectedState(plan.template(), plan.ax(), plan.ay(), plan.az(), before);
            editor.write(expected, dir.resolve("plan.schem"));
            checkpoint(deadline);

            t = System.nanoTime();
            String denial = MainThreadBridge.revalidate(plugin, r, plan, cls, actor);
            time(r, "revalidate-main", t);
            if (denial != null) {
                throw new DeploymentException(denial);
            }

            plugin.journal().transition(r, DeploymentState.EXCAVATING, "excavating");
            worldTouched = true;
            t = System.nanoTime();
            editor.excavate(world, plan.template(), plan.ax(), plan.ay(), plan.az());
            time(r, "excavate", t);
            checkpoint(deadline);

            plugin.journal().transition(r, DeploymentState.PASTING, "pasting");
            FaultInjection.duringPaste(r, plugin.getLogger());
            t = System.nanoTime();
            if (plan.def().constructionMode == dev.aponder.schemfoundry.config.Settings.ConstructionMode.LAYERED) {
                pasteLayered(r, world, plan, deadline);
            } else {
                editor.paste(world, plan.template(), plan.ax(), plan.ay(), plan.az());
            }
            time(r, "paste", t);
            notifyAreaChanged(world, r.boundsValue());
            checkpoint(deadline);
            if (!plan.schematic().pasteEntities().isEmpty() && plan.def().allowEntities) {
                t = System.nanoTime();
                r.entitiesPasted = editor.pasteEntities(world, plan.schematic(), plan.rotation(), plan.ax(), plan.ay(),
                        plan.az());
                plugin.journal().save(r);
                time(r, "entities", t);
            }

            plugin.journal().transition(r, DeploymentState.VERIFYING, "verifying");
            t = System.nanoTime();
            if (plugin.settings().verifyAfterPaste) {
                long mismatches = editor.verify(world, plan.template(), plan.ax(), plan.ay(), plan.az());
                r.verifyMismatches = mismatches;
                double ratio = (double) mismatches / Math.max(1, plan.template().modifiedCount());
                if (ratio > plugin.settings().verifyMaxMismatchRatio) {
                    throw new IllegalStateException("Verification failed: " + mismatches + " positions differ from the plan");
                }
            }
            time(r, "verify", t);
            plugin.journal().transition(r, DeploymentState.COMMITTING, "committing");
            t = System.nanoTime();
            IssuanceLedger.TokenRecord tr = redeem(r);
            MainThreadBridge.commit(plugin, this, r, tr);
            plugin.journal().transition(r, DeploymentState.COMPLETED, "committed");
            time(r, "commit", t);
            plugin.journal().save(r);
        } catch (DeploymentException e) {
            cancel(r, e.getMessage());
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Deployment " + r.id + " failed", t);
            if (!worldTouched && !r.state.mayHaveModifiedWorld()) {
                cancel(r, "error before modification: " + t.getMessage());
            } else {
                fail(r, world, before, expected, t.getMessage() == null ? t.toString() : t.getMessage());
            }
        } finally {
            closeQuietly(before);
            closeQuietly(expected);
        }
    }

    /** FAWE edits fire no Bukkit events: tell the preview system so nearby previews re-validate. */
    private void notifyAreaChanged(World world, BlockBounds bounds) {
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> plugin.sessions().areaChanged(world, bounds));
        }
    }

    private static void time(DeploymentRecord r, String stage, long startNanos) {
        r.timings.put(stage, (System.nanoTime() - startNanos) / 1_000_000);
    }

    /** Builds bottom to top, one schematic layer per step, with optional particle effects. */
    private void pasteLayered(DeploymentRecord r, World world, ValidatedPlan plan, long deadline) throws Exception {
        BlockBounds l = plan.template().local();
        long delayMs = plugin.settings().layerDelayTicks * 50L;
        for (int ly = l.minY(); ly <= l.maxY(); ly++) {
            editor.pasteLayer(world, plan.template(), plan.ax(), plan.ay(), plan.az(), ly);
            r.layersBuilt++;
            plugin.journal().save(r);
            if (plugin.settings().constructionEffects) {
                layerEffect(world, plan.bounds(), plan.ay() + ly);
            }
            checkpoint(deadline);
            if (delayMs > 0 && ly < l.maxY()) {
                Thread.sleep(delayMs);
            }
        }
    }

    private void layerEffect(World world, BlockBounds b, int y) {
        if (!plugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            org.bukkit.Location c = new org.bukkit.Location(world, (b.minX() + b.maxX() + 1) / 2.0, y + 0.5,
                    (b.minZ() + b.maxZ() + 1) / 2.0);
            for (Player p : world.getPlayers()) {
                if (p.getLocation().distanceSquared(c) > 64 * 64) {
                    continue;
                }
                for (int x = b.minX(); x <= b.maxX() + 1; x += 2) {
                    dev.aponder.schemfoundry.preview.ParticleCompat.dust(p, x, y + 1.0, b.minZ(), org.bukkit.Color.ORANGE, 1f);
                    dev.aponder.schemfoundry.preview.ParticleCompat.dust(p, x, y + 1.0, b.maxZ() + 1, org.bukkit.Color.ORANGE, 1f);
                }
                for (int z = b.minZ(); z <= b.maxZ() + 1; z += 2) {
                    dev.aponder.schemfoundry.preview.ParticleCompat.dust(p, b.minX(), y + 1.0, z, org.bukkit.Color.ORANGE, 1f);
                    dev.aponder.schemfoundry.preview.ParticleCompat.dust(p, b.maxX() + 1, y + 1.0, z, org.bukkit.Color.ORANGE, 1f);
                }
            }
        });
    }

    private void checkpoint(long deadline) {
        if (shuttingDown.get()) {
            throw new IllegalStateException("Server shutting down");
        }
        if (System.currentTimeMillis() > deadline) {
            throw new IllegalStateException("Deployment exceeded the maximum duration");
        }
    }

    /** Failure before any world modification. */
    void cancel(DeploymentRecord r, String reason) {
        r.error = reason == null ? "" : reason;
        plugin.journal().transitionQuietly(r, DeploymentState.CANCELLED, reason);
        MainThreadBridge.finishFailure(plugin, this, r, false, reason, 0, 0);
        deleteSnapshot(r.uuid());
    }

    /** Failure after the world may have been modified: roll back if configured. */
    private void fail(DeploymentRecord r, World world, Clipboard before, Clipboard expected, String reason) {
        r.error = reason;
        plugin.journal().transitionQuietly(r, DeploymentState.FAILED, reason);
        if (!plugin.settings().rollbackOnFailure) {
            plugin.journal().transitionQuietly(r, DeploymentState.RECOVERY_REQUIRED, "automatic rollback disabled");
            MainThreadBridge.finishFailure(plugin, this, r, true, reason, 0, 0);
            return;
        }
        WorldEditor.RestoreResult result = rollbackNow(r, world, before, expected, false);
        MainThreadBridge.finishFailure(plugin, this, r, true, reason, result == null ? 0 : result.restored(),
                result == null ? -1 : result.conflicts());
    }

    /**
     * Restores a deployment's region from its snapshots (worker thread). Sets ROLLED_BACK when every position
     * was restored or already original, otherwise RECOVERY_REQUIRED.
     */
    public WorldEditor.RestoreResult rollbackNow(DeploymentRecord r, World world, Clipboard before, Clipboard expected,
                                                 boolean force) {
        Clipboard b = before;
        Clipboard e = expected;
        boolean ownB = false;
        boolean ownE = false;
        try {
            plugin.journal().transition(r, DeploymentState.ROLLING_BACK, force ? "forced rollback" : "rollback");
            if (world == null) {
                world = Bukkit.getWorld(r.worldUuid());
            }
            if (world == null) {
                throw new IllegalStateException("World " + r.worldName + " is not loaded");
            }
            Path dir = snapshotDir(r.uuid());
            if (b == null) {
                b = editor.read(dir.resolve("before.schem"));
                ownB = true;
            }
            if (e == null) {
                Path plan = dir.resolve("plan.schem");
                if (!Files.exists(plan)) {
                    throw new IllegalStateException("Expected-state snapshot is missing; cannot tell which blocks are ours");
                }
                e = editor.read(plan);
                ownE = true;
            }
            WorldEditor.RestoreResult res = editor.restore(world, r.boundsValue(), b, e, force);
            notifyAreaChanged(world, r.boundsValue());
            try {
                int removed = MainThreadBridge.removeSpawnedEntities(plugin, r);
                if (removed > 0) {
                    plugin.getLogger().info("Rollback of " + shortId(r) + " removed " + removed + " pasted entities");
                }
            } catch (Exception ex) {
                plugin.getLogger().warning("Could not remove pasted entities of " + shortId(r) + ": " + ex);
            }
            r.restored = res.restored();
            r.conflicts = res.conflicts();
            if (res.conflicts() == 0 || force) {
                plugin.journal().transition(r, DeploymentState.ROLLED_BACK,
                        "restored " + res.restored() + ", conflicts " + res.conflicts());
            } else {
                plugin.journal().transition(r, DeploymentState.RECOVERY_REQUIRED,
                        res.conflicts() + " positions changed after deployment and were left untouched");
            }
            BlueprintRollbackEvent ev = new BlueprintRollbackEvent(r.view(), res.restored(), res.conflicts());
            if (plugin.isEnabled()) {
                Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getPluginManager().callEvent(ev));
            }
            return res;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Rollback of deployment " + r.id + " failed", t);
            r.error = (r.error == null || r.error.isEmpty() ? "" : r.error + "; ") + "rollback failed: " + t.getMessage();
            plugin.journal().transitionQuietly(r, DeploymentState.RECOVERY_REQUIRED, "rollback failed: " + t.getMessage());
            return null;
        } finally {
            if (ownB) {
                closeQuietly(b);
            }
            if (ownE) {
                closeQuietly(e);
            }
        }
    }

    /** Worker thread: consumes the token use (one small ledger append, off the main thread). */
    IssuanceLedger.TokenRecord redeem(DeploymentRecord r) throws IOException {
        UUID token = r.tokenUuid();
        boolean redeemed = plugin.ledger().redeem(token, r.uuid(), r.playerUuid(), r.blueprintId);
        IssuanceLedger.TokenRecord tr = plugin.ledger().get(token);
        if (!redeemed && (tr == null || r.uuid().toString().equals(tr.reservedBy))) {
            throw new IOException("token redemption failed");
        }
        r.redemption = "REDEEMED";
        return tr;
    }

    /** Main thread: item update, region unlock, event and message. No disk I/O. */
    void commitOnMain(DeploymentRecord r, IssuanceLedger.TokenRecord tr) {
        UUID player = r.playerUuid();
        Player online = player == null ? null : Bukkit.getPlayer(player);
        if (online != null) {
            updateOrRemoveItem(online, r.tokenUuid(), tr);
        }
        plugin.locks().unlock(r.uuid());
        Bukkit.getPluginManager().callEvent(new BlueprintDeploymentCompleteEvent(r.view()));
        if (online != null) {
            plugin.messages().send(online, "deploy.completed", "blueprint", r.blueprintId, "id", shortId(r));
        }
    }

    private void updateOrRemoveItem(Player p, UUID token, IssuanceLedger.TokenRecord tr) {
        BlueprintItems items = plugin.items();
        PlayerInventory inv = p.getInventory();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            ItemStack it = inv.getItem(slot);
            Optional<BlueprintItems.ItemData> d = items.read(it);
            if (d.isPresent() && d.get().token().equals(token)) {
                if (tr == null || tr.state == IssuanceLedger.State.EXHAUSTED) {
                    if (it.getAmount() > 1) {
                        it.setAmount(it.getAmount() - 1);
                    } else {
                        inv.setItem(slot, null);
                    }
                } else {
                    final int target = slot;
                    plugin.registry().get(d.get().blueprintId()).ifPresent(def -> inv.setItem(target, items.create(def,
                            token, d.get().owner(), d.get().issuedAt(), plugin.usesLine(tr))));
                }
                return;
            }
        }
    }

    void releaseQuietly(DeploymentRecord r) {
        try {
            if (plugin.ledger().release(r.tokenUuid(), r.uuid())) {
                r.redemption = "RELEASED";
            }
        } catch (IOException e) {
            plugin.getLogger().severe("Could not release token " + r.token + " for deployment " + r.id + ": "
                    + e.getMessage());
        }
    }

    void refundQuietly(DeploymentRecord r) {
        if (r.charge != null && !r.charge.isEmpty() && !r.chargeRefunded) {
            plugin.costs().refund(r.playerUuid(), r.charge, "deployment " + shortId(r) + " " + r.state);
            r.chargeRefunded = true;
            if (plugin.journal().get(r.uuid()).isEmpty()) {
                return; // refused before its journal record was written: nothing to persist
            }
            try {
                plugin.journal().save(r);
            } catch (IOException e) {
                plugin.getLogger().warning("Could not persist refund flag for " + r.id);
            }
        }
    }

    void fireFail(DeploymentRecord r) {
        Bukkit.getPluginManager().callEvent(new BlueprintDeploymentFailEvent(r.view()));
    }

    private void ensureStorage() throws IOException, DeploymentException {
        Path root = plugin.dataPath().resolve("recovery");
        Files.createDirectories(root);
        long total;
        try (Stream<Path> files = Files.walk(root)) {
            total = files.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.size(p);
                } catch (IOException e) {
                    return 0;
                }
            }).sum();
        }
        if (total > plugin.settings().maxRecoveryStorageBytes) {
            throw new DeploymentException("Recovery storage is full; an administrator must purge old snapshots.");
        }
    }

    public void deleteSnapshot(UUID id) {
        Path dir = snapshotDir(id);
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // left for the next purge
                }
            });
        } catch (IOException ignored) {
            // left for the next purge
        }
    }

    static BlockBounds clampY(BlockBounds b, World w) {
        return new BlockBounds(b.minX(), Math.max(w.getMinHeight(), b.minY()), b.minZ(), b.maxX(),
                Math.min(w.getMaxHeight() - 1, b.maxY()), b.maxZ());
    }

    static void closeQuietly(Clipboard c) {
        if (c != null) {
            try {
                c.close();
            } catch (RuntimeException ignored) {
                // nothing to release
            }
        }
    }

    public static String shortId(DeploymentRecord r) {
        return r.id.substring(0, 8);
    }

    public boolean isShuttingDown() {
        return shuttingDown.get();
    }

    /** Stops accepting work and waits for running stages; interrupted deployments are recovered on next start. */
    public void shutdown() {
        shuttingDown.set(true);
        executor.shutdown();
        try {
            if (!executor.awaitTermination(20, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Deployments still running at shutdown; they will be recovered on next start.");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public Charge noCharge() {
        return Charge.NONE;
    }
}
