package dev.aponder.schemfoundry.selftest;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockTypes;
import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.deployment.DeploymentActor;
import dev.aponder.schemfoundry.deployment.DeploymentRecord;
import dev.aponder.schemfoundry.deployment.WorldEditor;
import dev.aponder.schemfoundry.schematic.ExampleSchematics;
import dev.aponder.schemfoundry.schematic.LoadedSchematic;
import dev.aponder.schemfoundry.validation.PlacementRequest;
import dev.aponder.schemfoundry.validation.PlacementValidator;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.scheduler.BukkitTask;

/**
 * Measures a near-limit deployment on the running server (destructive: test servers only). All numbers are
 * measured, never estimated, and written to plugins/SchemFoundry/benchmark-report.txt.
 */
public final class Benchmark {
    private static final int SX = 50;
    private static final int SY = 28;
    private static final int SZ = 35;

    private final SchemFoundryPlugin plugin;
    private final CommandSender sender;
    private final World world;
    private final int cx;
    private final int cz;
    private final int cy;
    private final List<String> lines = new ArrayList<>();
    private long tickMaxNanos;
    private long tickCount;
    private long tickSumNanos;
    private long lastTick;
    private BukkitTask probe;

    public Benchmark(SchemFoundryPlugin plugin, CommandSender sender, World world) {
        this.plugin = plugin;
        this.sender = sender;
        this.world = world;
        this.cx = (world.getSpawnLocation().getBlockX() - 2048) & ~15;
        this.cz = (world.getSpawnLocation().getBlockZ() + 2048) & ~15;
        this.cy = world.getMinHeight() + 20;
    }

    private void log(String s) {
        lines.add(s);
        sender.sendMessage("[SchemFoundry benchmark] " + s);
    }

    public void start() {
        log("Starting on " + Bukkit.getVersion() + " (" + (dev.aponder.schemfoundry.util.Platform.isPaper() ? "Paper"
                : "Spigot") + "), schematic " + SX + "x" + SY + "x" + SZ + " = " + (SX * SY * SZ) + " cells, site " + cx
                + "," + cy + "," + cz);
        List<java.util.concurrent.CompletableFuture<Chunk>> loads = new ArrayList<>();
        for (int x = (cx - 40) >> 4; x <= (cx + 40) >> 4; x++) {
            for (int z = (cz - 40) >> 4; z <= (cz + 40) >> 4; z++) {
                loads.add(dev.aponder.schemfoundry.util.Platform.chunkAsync(world, x, z, true));
            }
        }
        java.util.concurrent.CompletableFuture.allOf(loads.toArray(new java.util.concurrent.CompletableFuture<?>[0]))
                .whenComplete((v, err) -> {
                    for (var f : loads) {
                        f.join().addPluginChunkTicket(plugin);
                    }
                    plugin.deployments().executor().execute(this::prepare);
                });
    }

    private void prepare() {
        try {
            BlockArrayClipboard c = new BlockArrayClipboard(new CuboidRegion(BlockVector3.at(0, 0, 0),
                    BlockVector3.at(SX - 1, SY - 1, SZ - 1)));
            for (int x = 0; x < SX; x++) {
                for (int y = 0; y < SY; y++) {
                    for (int z = 0; z < SZ; z++) {
                        boolean wall = x == 0 || x == SX - 1 || y == 0 || y == SY - 1 || z == 0 || z == SZ - 1
                                || x % 10 == 0 || y % 7 == 0;
                        c.setBlock(BlockVector3.at(x, y, z), wall ? BlockTypes.STONE_BRICKS.getDefaultState()
                                : BlockTypes.AIR.getDefaultState());
                    }
                }
            }
            ExampleSchematics.save(c, plugin.schematics().directory().resolve("benchmark_large.schem"));
            try (EditSession es = WorldEditor.session(world)) {
                for (int x = cx - 30; x <= cx + 30; x++) {
                    for (int y = cy - 2; y <= cy + SY + 2; y++) {
                        for (int z = cz - 30; z <= cz + 30; z++) {
                            es.setBlock(x, y, z, BlockTypes.DEEPSLATE.getDefaultState());
                        }
                    }
                }
            }
            Bukkit.getScheduler().runTask(plugin, this::load);
        } catch (IOException | RuntimeException e) {
            log("FAILED preparing: " + e);
            Bukkit.getScheduler().runTask(plugin, this::finish);
        }
    }

    private BlueprintDefinition def;

    private void load() {
        MemoryConfiguration c = new MemoryConfiguration();
        c.set("schematic", "benchmark_large.schem");
        c.set("placement.allowed-modes", List.of("CUSTOM_Y"));
        def = new BlueprintDefinition("_benchmark", c, plugin.settings());
        plugin.registry().putRuntime(def);
        plugin.validationWorkers().execute(() -> {
            try {
                long t0 = System.nanoTime();
                LoadedSchematic s = plugin.schematics().load(def);
                long load = ms(t0);
                t0 = System.nanoTime();
                s.template(Rotation.CLOCKWISE_90, true, 0);
                long tmpl = ms(t0);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    log("schematic load + validation: " + load + " ms; rotated template build: " + tmpl + " ms");
                    validateOnce(s);
                });
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    log("FAILED loading: " + e);
                    finish();
                });
            }
        });
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }

    private void validateOnce(LoadedSchematic s) {
        long main0 = PlacementValidator.MAIN_THREAD_NANOS.get();
        long t0 = System.nanoTime();
        PlacementRequest req = new PlacementRequest(new UUID(0, 1), def, s, world, cx, cz, cy, PlacementMode.CUSTOM_Y,
                Rotation.CLOCKWISE_90, System.nanoTime(), false);
        plugin.validator().validate(null, req, () -> false, plan -> {
            long total = ms(t0);
            long main = (PlacementValidator.MAIN_THREAD_NANOS.get() - main0) / 1_000_000;
            log("single validation: " + total + " ms total, " + main + " ms on the main thread, excavations "
                    + plan.report().excavations() + ", status " + plan.report().status()
                    + (plan.report().valid() ? "" : " " + plan.report().issues()));
            if (!plan.report().valid()) {
                finish();
                return;
            }
            concurrentValidations(s, plan);
        });
    }

    /** Ten validations at once (the work ten players' previews trigger when they stop moving). */
    private void concurrentValidations(LoadedSchematic s, ValidatedPlan first) {
        int n = 10;
        long main0 = PlacementValidator.MAIN_THREAD_NANOS.get();
        long t0 = System.nanoTime();
        AtomicInteger done = new AtomicInteger();
        startProbe();
        for (int i = 0; i < n; i++) {
            PlacementRequest req = new PlacementRequest(new UUID(1, i), def, s, world, cx, cz, cy, PlacementMode.CUSTOM_Y,
                    Rotation.values()[i % 4], System.nanoTime(), false);
            plugin.validator().validate(null, req, () -> false, plan -> {
                if (done.incrementAndGet() == n) {
                    String ticks = stopProbe();
                    log(n + " concurrent validations: " + ms(t0) + " ms wall, " + (PlacementValidator.MAIN_THREAD_NANOS.get()
                            - main0) / 1_000_000 + " ms main thread in total; " + ticks);
                    deploy(first);
                }
            });
        }
    }

    private void deploy(ValidatedPlan plan) {
        try {
            UUID token = plugin.issueToken(def, null, null, System.currentTimeMillis());
            startProbe();
            long t0 = System.nanoTime();
            Optional<String> err = plugin.deployments().start(null, new DeploymentActor(new UUID(0, 1), "benchmark", true),
                    plan, token);
            if (err.isPresent()) {
                stopProbe();
                log("deployment refused: " + err.get());
                finish();
                return;
            }
            await(token, r -> {
                String ticks = stopProbe();
                log("deployment " + r.state + " in " + ms(t0) + " ms; stages (ms) " + r.timings + "; " + ticks);
                rollback(r);
            });
        } catch (IOException e) {
            log("FAILED: " + e);
            finish();
        }
    }

    private void rollback(DeploymentRecord r) {
        startProbe();
        long t0 = System.nanoTime();
        plugin.recovery().rollback(r, false, "benchmark", msg -> {
            String ticks = stopProbe();
            log("rollback " + msg + " in " + ms(t0) + " ms; " + ticks);
            long snap = 0;
            try (var files = Files.walk(plugin.deployments().snapshotDir(r.uuid()))) {
                snap = files.filter(Files::isRegularFile).mapToLong(p -> p.toFile().length()).sum();
            } catch (IOException ignored) {
                // reported as 0
            }
            log("recovery snapshot size on disk: " + snap / 1024 + " KiB; JVM heap used "
                    + (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024) + " MiB");
            finish();
        });
    }

    private void await(UUID token, java.util.function.Consumer<DeploymentRecord> next) {
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            plugin.journal().all().stream().filter(d -> token.toString().equals(d.token)).findFirst()
                    .filter(d -> d.state.isTerminal()).ifPresent(d -> {
                        task.cancel();
                        next.accept(d);
                    });
        }, 2L, 2L);
    }

    /** Measures real tick intervals with a 1-tick repeating task (works on Paper and Spigot). */
    private void startProbe() {
        tickMaxNanos = 0;
        tickCount = 0;
        tickSumNanos = 0;
        lastTick = System.nanoTime();
        probe = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.nanoTime();
            long d = now - lastTick;
            lastTick = now;
            tickMaxNanos = Math.max(tickMaxNanos, d);
            tickSumNanos += d;
            tickCount++;
        }, 1L, 1L);
    }

    private String stopProbe() {
        if (probe != null) {
            probe.cancel();
        }
        return String.format(Locale.ROOT, "ticks %d, mean tick interval %.1f ms, worst %.1f ms (50 ms = 20 TPS)",
                tickCount, tickCount == 0 ? 0.0 : tickSumNanos / 1e6 / tickCount, tickMaxNanos / 1e6);
    }

    private void finish() {
        plugin.registry().removeRuntime("_benchmark");
        lines.add(0, "SchemFoundry benchmark " + Instant.now() + " on " + Bukkit.getVersion());
        try {
            Files.write(plugin.dataPath().resolve("benchmark-report.txt"), lines);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not write benchmark report: " + e);
        }
        for (int x = (cx - 40) >> 4; x <= (cx + 40) >> 4; x++) {
            for (int z = (cz - 40) >> 4; z <= (cz + 40) >> 4; z++) {
                world.removePluginChunkTicket(x, z, plugin);
            }
        }
        log("Finished");
    }
}
