package dev.aponder.schemfoundry.validation;

import dev.aponder.schemfoundry.api.PlacementRestriction;
import dev.aponder.schemfoundry.api.event.BlueprintPlacementValidateEvent;
import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.BlockPosition;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.PlacementView;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import dev.aponder.schemfoundry.api.model.ValidationReport;
import dev.aponder.schemfoundry.api.model.ValidationStatus;
import dev.aponder.schemfoundry.api.protection.ProtectionResult;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.deployment.RegionLocks;
import dev.aponder.schemfoundry.placement.ChunkSnapshotSampler;
import dev.aponder.schemfoundry.placement.Classification;
import dev.aponder.schemfoundry.placement.ElevationResolver;
import dev.aponder.schemfoundry.placement.HeightCheck;
import dev.aponder.schemfoundry.placement.PlacementTemplate;
import dev.aponder.schemfoundry.placement.PlanClassifier;
import dev.aponder.schemfoundry.placement.TerrainRules;
import dev.aponder.schemfoundry.protection.PlanProtectionQuery;
import dev.aponder.schemfoundry.protection.ProtectionService;
import dev.aponder.schemfoundry.util.BlockPos;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Validation pipeline. Thread ownership:
 * <ol>
 *   <li>worker: build (or fetch cached) rotated template</li>
 *   <li>main: world restrictions, world border, chunk snapshot capture (chunks loaded asynchronously by Paper)</li>
 *   <li>worker: elevation, height limits, full per-cell collision/excavation classification</li>
 *   <li>main: protection providers, API restrictions, validate event</li>
 * </ol>
 * The callback is always invoked on the main thread, with {@code null} if the request went stale.
 */
public final class PlacementValidator {
    private static final int SAMPLE_LIMIT = 24;

    private final Plugin plugin;
    private final ExecutorService workers;
    private final ProtectionService protection;
    private final RegionLocks locks;
    private final Map<String, PlacementRestriction> restrictions = new ConcurrentHashMap<>();
    private final Logger log;
    private volatile Settings settings;
    /** Cumulative main-thread time spent in validation (benchmarking). */
    public static final java.util.concurrent.atomic.AtomicLong MAIN_THREAD_NANOS = new java.util.concurrent.atomic.AtomicLong();

    private record CachedSnapshot(ChunkSnapshot snapshot, long takenNanos) {
    }

    /** Chunk snapshots shared between validations for {@code preview.snapshot-cache-ticks} (main thread only). */
    private final Map<String, CachedSnapshot> snapshotCache = new java.util.HashMap<>();

    private static String snapKey(UUID world, long chunk) {
        return world + ":" + chunk;
    }

    /** Main thread. */
    public void invalidateSnapshot(World world, int cx, int cz) {
        snapshotCache.remove(snapKey(world.getUID(), BlockPos.chunkKey(cx, cz)));
    }

    /** Main thread. Drops cached snapshots of every chunk the bounds touch. */
    public void invalidateArea(World world, dev.aponder.schemfoundry.api.model.BlockBounds b) {
        for (int cx = (b.minX() - 1) >> 4; cx <= (b.maxX() + 1) >> 4; cx++) {
            for (int cz = (b.minZ() - 1) >> 4; cz <= (b.maxZ() + 1) >> 4; cz++) {
                invalidateSnapshot(world, cx, cz);
            }
        }
    }

    /** Main thread. Drops every cached snapshot (used after world edits that fire no Bukkit events). */
    public void invalidateAllSnapshots() {
        snapshotCache.clear();
    }

    private ChunkSnapshot cachedSnapshot(World world, long key, Chunk chunk) {
        long ttl = settings.snapshotCacheTicks * 50_000_000L;
        long now = System.nanoTime();
        String k = snapKey(world.getUID(), key);
        CachedSnapshot c = snapshotCache.get(k);
        if (c != null && now - c.takenNanos() < ttl) {
            return c.snapshot();
        }
        ChunkSnapshot snap = chunk.getChunkSnapshot(true, false, false);
        if (ttl > 0) {
            snapshotCache.put(k, new CachedSnapshot(snap, now));
        }
        return snap;
    }

    private void evictSnapshots() {
        long ttl = settings.snapshotCacheTicks * 50_000_000L;
        long now = System.nanoTime();
        snapshotCache.values().removeIf(c -> now - c.takenNanos() >= ttl);
    }

    public PlacementValidator(Plugin plugin, ExecutorService workers, ProtectionService protection, RegionLocks locks,
                              Settings settings) {
        this.plugin = plugin;
        this.workers = workers;
        this.protection = protection;
        this.locks = locks;
        this.settings = settings;
        this.log = plugin.getLogger();
    }

    public void updateSettings(Settings s) {
        this.settings = s;
    }

    public void addRestriction(PlacementRestriction r) {
        restrictions.put(r.id(), r);
    }

    public void removeRestriction(String id) {
        restrictions.remove(id);
    }

    public Collection<PlacementRestriction> restrictions() {
        return restrictions.values();
    }

    public static boolean excavates(Settings s, dev.aponder.schemfoundry.config.BlueprintDefinition def,
                                    PlacementMode mode) {
        if (!def.excavation) {
            return false;
        }
        return switch (mode) {
            case SURFACE -> s.surfaceExcavation;
            case CUSTOM_Y -> s.customYAllowUnderground;
            case BEDROCK -> true;
        };
    }

    /** Main thread. */
    public void validate(Player player, PlacementRequest req, BooleanSupplier stale, Consumer<ValidatedPlan> done) {
        long started = System.currentTimeMillis();
        Settings s = settings;
        boolean excavate = excavates(s, req.def(), req.mode());
        int clearance = excavate ? s.additionalClearance : 0;
        try {
            workers.execute(() -> {
                PlacementTemplate template;
                try {
                    template = req.schematic().template(req.rotation(), excavate, clearance);
                } catch (RuntimeException e) {
                    log.log(Level.WARNING, "Template build failed for " + req.def().id, e);
                    finish(done, fail(req, started, null, 0, 0, 0, null, issue("INTERNAL",
                            "The schematic could not be prepared: " + e.getMessage())));
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> captureStage(player, req, template, excavate, stale, done,
                        started));
            });
        } catch (RejectedExecutionException e) {
            done.accept(fail(req, started, null, 0, 0, 0, null, issue("BUSY", "The server is busy; try again shortly.")));
        }
    }

    private void captureStage(Player player, PlacementRequest req, PlacementTemplate template, boolean excavate,
                              BooleanSupplier stale, Consumer<ValidatedPlan> done, long started) {
        long t0 = System.nanoTime();
        try {
            captureStageTimed(player, req, template, excavate, stale, done, started);
        } catch (RuntimeException e) {
            log.log(Level.WARNING, "Validation capture failed for " + req.def().id, e);
            done.accept(fail(req, started, template, req.targetX(), 0, req.targetZ(), null,
                    issue("INTERNAL", "This placement could not be checked; try again.")));
        } finally {
            MAIN_THREAD_NANOS.addAndGet(System.nanoTime() - t0);
        }
    }

    private void captureStageTimed(Player player, PlacementRequest req, PlacementTemplate template, boolean excavate,
                                   BooleanSupplier stale, Consumer<ValidatedPlan> done, long started) {
        if (stale.getAsBoolean()) {
            done.accept(null);
            return;
        }
        Settings s = settings;
        World world = req.world();
        List<ValidationIssue> issues = new ArrayList<>();
        if (!req.def().worldAllowed(world.getName())) {
            issues.add(issue("WORLD", "This blueprint cannot be placed in this world."));
        }
        if (!req.def().allowedModes.contains(req.mode())) {
            issues.add(issue("MODE", "This blueprint does not allow " + req.mode().key() + " placement."));
        }
        BlockBounds local = template.local();
        int minX = req.targetX() + local.minX();
        int maxX = req.targetX() + local.maxX();
        int minZ = req.targetZ() + local.minZ();
        int maxZ = req.targetZ() + local.maxZ();
        WorldBorder border = world.getWorldBorder();
        double half = border.getSize() / 2.0;
        double cx = border.getCenter().getX();
        double cz = border.getCenter().getZ();
        if (minX < cx - half || maxX + 1 > cx + half || minZ < cz - half || maxZ + 1 > cz + half) {
            issues.add(issue("WORLD_BORDER", "Part of this structure is outside the world border."));
        }
        int cMinX = (minX - 1) >> 4;
        int cMaxX = (maxX + 1) >> 4;
        int cMinZ = (minZ - 1) >> 4;
        int cMaxZ = (maxZ + 1) >> 4;
        int chunkCount = (cMaxX - cMinX + 1) * (cMaxZ - cMinZ + 1);
        if (chunkCount > s.maxAffectedChunks && !req.bypassLimits()) {
            issues.add(issue("CHUNK_LIMIT", "This structure spans " + chunkCount + " chunks; the limit is "
                    + s.maxAffectedChunks + "."));
        }
        if (!issues.isEmpty()) {
            done.accept(fail(req, started, template, req.targetX(), 0, req.targetZ(), null, issues.toArray(new ValidationIssue[0])));
            return;
        }
        evictSnapshots();
        Map<Long, ChunkSnapshot> snapshots = new ConcurrentHashMap<>();
        List<CompletableFuture<?>> futures = new ArrayList<>();
        for (int x = cMinX; x <= cMaxX; x++) {
            for (int z = cMinZ; z <= cMaxZ; z++) {
                long key = BlockPos.chunkKey(x, z);
                if (world.isChunkLoaded(x, z)) {
                    snapshots.put(key, cachedSnapshot(world, key, world.getChunkAt(x, z)));
                } else {
                    CompletableFuture<Chunk> f = dev.aponder.schemfoundry.util.Platform.chunkAsync(world, x, z, false);
                    futures.add(f.thenAccept(chunk -> {
                        if (chunk != null) {
                            snapshots.put(key, cachedSnapshot(world, key, chunk));
                        }
                    }));
                }
            }
        }
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).whenComplete((v, err) -> {
            Runnable next = () -> {
                if (stale.getAsBoolean()) {
                    finish(done, null);
                    return;
                }
                ChunkSnapshotSampler sampler = new ChunkSnapshotSampler(snapshots, world.getMinHeight(),
                        world.getMaxHeight());
                classifyStage(player, req, template, excavate, sampler, world.getMinHeight(), world.getMaxHeight(),
                        world.getUID(), stale, done, started);
            };
            try {
                workers.execute(next);
            } catch (RejectedExecutionException e) {
                finish(done, fail(req, started, template, req.targetX(), 0, req.targetZ(), null,
                        issue("BUSY", "The server is busy; try again shortly.")));
            }
        });
    }

    private void classifyStage(Player player, PlacementRequest req, PlacementTemplate template, boolean excavate,
                               ChunkSnapshotSampler sampler, int worldMin, int worldMax, UUID worldId,
                               BooleanSupplier stale, Consumer<ValidatedPlan> done, long started) {
        if (stale.getAsBoolean()) {
            finish(done, null); // the player moved on: skip the expensive classification
            return;
        }
        try {
            classifyStageUnsafe(player, req, template, excavate, sampler, worldMin, worldMax, worldId, stale, done,
                    started);
        } catch (RuntimeException e) {
            log.log(Level.WARNING, "Validation failed for " + req.def().id, e);
            finish(done, fail(req, started, template, req.targetX(), 0, req.targetZ(), null,
                    issue("INTERNAL", "This placement could not be checked; try again.")));
        }
    }

    private void classifyStageUnsafe(Player player, PlacementRequest req, PlacementTemplate template, boolean excavate,
                                     ChunkSnapshotSampler sampler, int worldMin, int worldMax, UUID worldId,
                                     BooleanSupplier stale, Consumer<ValidatedPlan> done, long started) {
        Settings s = settings;
        BlockBounds local = template.local();
        BlockBounds footprint = new BlockBounds(req.targetX() + local.minX(), worldMin, req.targetZ() + local.minZ(),
                req.targetX() + local.maxX(), worldMin, req.targetZ() + local.maxZ());
        int ay;
        switch (req.mode()) {
            case SURFACE -> {
                ElevationResolver.Result r = ElevationResolver.surface(sampler, footprint, s.surfaceAlignment,
                        s.surfaceMaxVariance, s.surfaceMinSupport, SAMPLE_LIMIT);
                if (!r.ok()) {
                    finish(done, fail(req, started, template, req.targetX(), worldMin, req.targetZ(), null,
                            new ValidationIssue(r.failureCode(), r.failureMessage(), r.samples())));
                    return;
                }
                ay = r.baseY() - local.minY() + req.def().surfaceOffset;
            }
            case BEDROCK -> {
                ElevationResolver.Result r = ElevationResolver.bedrock(sampler, footprint, s.bedrockScanHeight,
                        s.bedrockRequireFoundation, SAMPLE_LIMIT);
                if (!r.ok()) {
                    finish(done, fail(req, started, template, req.targetX(), worldMin, req.targetZ(), null,
                            new ValidationIssue(r.failureCode(), r.failureMessage(), r.samples())));
                    return;
                }
                ay = r.baseY() - local.minY();
            }
            default -> ay = req.customY();
        }
        int ax = req.targetX();
        int az = req.targetZ();
        BlockBounds bounds = template.worldBounds(ax, ay, az);
        List<ValidationIssue> issues = new ArrayList<>();
        HeightCheck.check(bounds, worldMin, worldMax).ifPresent(issues::add);
        if (!issues.isEmpty()) {
            finish(done, fail(req, started, template, ax, ay, az, null, issues.toArray(new ValidationIssue[0])));
            return;
        }
        int maxExc = req.bypassLimits() ? Integer.MAX_VALUE : req.def().maxExcavationBlocks;
        TerrainRules rules = TerrainRules.of(s, excavate, maxExc);
        Classification cls = PlanClassifier.classify(template, ax, ay, az, sampler, rules, SAMPLE_LIMIT);
        issues.addAll(cls.issues());
        Optional<UUID> lockHolder = locks.conflict(worldId, bounds);
        lockHolder.ifPresent(id -> issues.add(issue("RESERVED", "Another deployment is in progress in this area.")));
        ValidationReport partial = report(issues.isEmpty() ? ValidationStatus.VALID : ValidationStatus.INVALID, issues,
                cls, started);
        java.util.List<BlockPosition> entityPositions = req.def().allowEntities
                ? req.schematic().entityPositions(req.rotation(), ax, ay, az) : java.util.List.of();
        ValidatedPlan plan = new ValidatedPlan(UUID.randomUUID(), req.revision(), req.playerId(), req.def(),
                req.schematic(), worldId, req.world().getName(), req.mode(), req.rotation(), template, ax, ay, az,
                bounds, cls, rules, excavate, partial, System.currentTimeMillis(), entityPositions);
        Bukkit.getScheduler().runTask(plugin, () -> protectionStage(player, req, plan, stale, done, started));
    }

    private void protectionStage(Player player, PlacementRequest req, ValidatedPlan plan, BooleanSupplier stale,
                                 Consumer<ValidatedPlan> done, long started) {
        if (stale.getAsBoolean()) {
            done.accept(null);
            return;
        }
        long t0 = System.nanoTime();
        try {
            protectionStageTimed(player, req, plan, done, started);
        } catch (RuntimeException e) {
            log.log(Level.WARNING, "Protection check failed for " + req.def().id + "; denying", e);
            done.accept(plan.withReport(report(ValidationStatus.INVALID, List.of(issue("PROTECTION",
                    "Land permissions could not be verified.")), plan.classification(), started)));
        } finally {
            MAIN_THREAD_NANOS.addAndGet(System.nanoTime() - t0);
        }
    }

    private void protectionStageTimed(Player player, PlacementRequest req, ValidatedPlan plan,
                                      Consumer<ValidatedPlan> done, long started) {
        if (!plan.report().valid()) {
            done.accept(plan);
            return;
        }
        List<ValidationIssue> issues = new ArrayList<>();
        checkEntities(req.world(), plan).ifPresent(issues::add);
        if (player == null) {
            done.accept(issues.isEmpty() ? plan
                    : plan.withReport(report(ValidationStatus.INVALID, issues, plan.classification(), started)));
            return;
        }
        if (issues.isEmpty()) {
            Optional<ValidationIssue> prot = checkProtection(player, req.world(), plan);
            prot.ifPresent(issues::add);
        }
        PlacementView view = view(plan);
        if (issues.isEmpty()) {
            for (PlacementRestriction r : restrictions.values()) {
                try {
                    Optional<String> denial = r.test(player, view);
                    if (denial.isPresent()) {
                        issues.add(issue("RESTRICTION", denial.get()));
                        break;
                    }
                } catch (Throwable t) {
                    log.log(Level.WARNING, "Placement restriction " + r.id() + " failed; denying", t);
                    issues.add(issue("RESTRICTION", "A placement rule could not be evaluated."));
                    break;
                }
            }
        }
        if (issues.isEmpty()) {
            BlueprintPlacementValidateEvent ev = new BlueprintPlacementValidateEvent(player, view, plan.report());
            Bukkit.getPluginManager().callEvent(ev);
            if (ev.getDenial() != null) {
                issues.add(issue("RESTRICTION", ev.getDenial()));
            }
        }
        if (issues.isEmpty()) {
            done.accept(plan);
            return;
        }
        ValidationReport rep = report(ValidationStatus.INVALID, issues, plan.classification(), started);
        done.accept(plan.withReport(rep));
    }

    /** Main thread. Players and protected entities standing in modified cells block the deployment. */
    public Optional<ValidationIssue> checkEntities(World world, ValidatedPlan plan) {
        if (plan.template() == null) {
            return Optional.empty();
        }
        List<BlockPosition> found = dev.aponder.schemfoundry.placement.EntityGuard.find(world, plan.template(),
                plan.ax(), plan.ay(), plan.az(), settings.blockingEntities, SAMPLE_LIMIT);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ValidationIssue("ENTITY",
                "A player or protected entity is inside the build area; it must move out first.", found));
    }

    /** Main thread. Shared with the deployment engine's final revalidation. */
    public Optional<ValidationIssue> checkProtection(Player player, World world, ValidatedPlan plan) {
        if (!plan.def().requireClaimPermission && settings.allowBlueprintOptOut) {
            return Optional.empty();
        }
        PlanProtectionQuery query = new PlanProtectionQuery(world, plan.template(), plan.ax(), plan.ay(), plan.az(),
                plan.classification().actions(), plan.classification().chunks(), plan.entityPositions());
        ProtectionResult r = protection.check(player, query);
        if (r.decision() == ProtectionResult.Decision.ALLOW) {
            return Optional.empty();
        }
        String reason = r.reason() == null || r.reason().isBlank()
                ? "This structure intersects protected land." : r.reason();
        return Optional.of(new ValidationIssue("PROTECTION", reason,
                r.sample() == null ? List.of() : List.of(r.sample())));
    }

    public static PlacementView view(ValidatedPlan plan) {
        return new PlacementView() {
            @Override
            public UUID playerId() { return plan.playerId(); }

            @Override
            public String blueprintId() { return plan.def().id; }

            @Override
            public UUID worldId() { return plan.worldId(); }

            @Override
            public PlacementMode mode() { return plan.mode(); }

            @Override
            public Rotation rotation() { return plan.rotation(); }

            @Override
            public BlockPosition anchor() { return plan.anchor(); }

            @Override
            public BlockBounds bounds() { return plan.bounds(); }

            @Override
            public Optional<ValidationReport> report() { return Optional.of(plan.report()); }
        };
    }

    private void finish(Consumer<ValidatedPlan> done, ValidatedPlan plan) {
        if (Bukkit.isPrimaryThread()) {
            done.accept(plan);
        } else if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(plan));
        }
    }

    private static ValidationIssue issue(String code, String msg) {
        return new ValidationIssue(code, msg);
    }

    private static ValidationReport report(ValidationStatus status, List<ValidationIssue> issues, Classification cls,
                                           long started) {
        long dur = System.currentTimeMillis() - started;
        if (cls == null) {
            return new ValidationReport(status, issues, 0, 0, 0, 0, 0, dur);
        }
        return new ValidationReport(status, issues, cls.excavations(), cls.placements(), cls.replaces(),
                cls.modified(), cls.chunks().size(), dur);
    }

    private static ValidatedPlan fail(PlacementRequest req, long started, PlacementTemplate t, int ax, int ay, int az,
                                      Classification cls, ValidationIssue... issues) {
        BlockBounds bounds = t == null ? new BlockBounds(ax, ay, az, ax, ay, az) : t.worldBounds(ax, ay, az);
        return new ValidatedPlan(UUID.randomUUID(), req.revision(), req.playerId(), req.def(), req.schematic(),
                req.world().getUID(), req.world().getName(), req.mode(), req.rotation(), t, ax, ay, az, bounds, cls,
                null, false, report(ValidationStatus.INVALID, List.of(issues), cls, started), System.currentTimeMillis(),
                List.of());
    }
}
