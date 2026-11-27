package dev.aponder.schemfoundry.selftest;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockTypes;
import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.DeploymentState;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.deployment.DeploymentActor;
import dev.aponder.schemfoundry.deployment.DeploymentRecord;
import dev.aponder.schemfoundry.deployment.WorldEditor;
import dev.aponder.schemfoundry.item.BlueprintItems;
import dev.aponder.schemfoundry.item.IssuanceLedger;
import dev.aponder.schemfoundry.schematic.ExampleSchematics;
import dev.aponder.schemfoundry.schematic.LoadedSchematic;
import dev.aponder.schemfoundry.schematic.SchematicException;
import dev.aponder.schemfoundry.util.AtomicFiles;
import dev.aponder.schemfoundry.validation.PlacementRequest;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Real-server integration test driven through the production code paths (schematic loading, validation,
 * FAWE excavation and paste, journal, ledger, rollback and startup recovery). It prepares a deepslate test site
 * far from spawn, so it MODIFIES THE WORLD and must only be run on a test server. Results are written to
 * plugins/SchemFoundry/selftest-report.txt.
 */
public final class SelfTest {
    private final SchemFoundryPlugin plugin;
    private final CommandSender sender;
    private final World world;
    private final List<String> lines = new ArrayList<>();
    private int passed;
    private int failed;
    private final int sx;
    private final int sz;
    private final int sy;
    private BlueprintDefinition def;
    private LoadedSchematic schem;
    private BlueprintDefinition pitDef;
    private LoadedSchematic pit;

    public SelfTest(SchemFoundryPlugin plugin, CommandSender sender, World world) {
        this.plugin = plugin;
        this.sender = sender;
        this.world = world;
        this.sx = (world.getSpawnLocation().getBlockX() + 2048) & ~15;
        this.sz = (world.getSpawnLocation().getBlockZ() + 2048) & ~15;
        this.sy = world.getMinHeight() + 24;
    }

    private void log(String s) {
        lines.add(s);
        sender.sendMessage("[SchemFoundry selftest] " + s);
    }

    private void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        log((ok ? "PASS " : "FAIL ") + name + (detail == null || detail.isEmpty() ? "" : " - " + detail));
    }

    public void start() {
        log("Starting on " + Bukkit.getVersion() + " world=" + world.getName() + " site=" + sx + "," + sy + "," + sz);
        integrationChecks();
        List<CompletableFuture<Chunk>> loads = new ArrayList<>();
        for (int cx = (sx >> 4) - 2; cx <= (sx >> 4) + 2; cx++) {
            for (int cz = (sz >> 4) - 2; cz <= (sz >> 4) + 2; cz++) {
                loads.add(dev.aponder.schemfoundry.util.Platform.chunkAsync(world, cx, cz, true));
            }
        }
        CompletableFuture.allOf(loads.toArray(new CompletableFuture[0])).whenComplete((v, err) -> {
            if (err != null) {
                log("FAIL could not load test chunks: " + err);
                finish();
                return;
            }
            for (CompletableFuture<Chunk> f : loads) {
                f.join().addPluginChunkTicket(plugin);
            }
            plugin.deployments().executor().execute(this::prepare);
        });
    }

    /** Every installed protection plugin must have a working (not fail-closed) adapter. */
    private void integrationChecks() {
        java.util.Map<String, String> installed = new java.util.LinkedHashMap<>();
        installed.put("WorldGuard", "worldguard");
        installed.put("FactionsUUID", "factionsuuid");
        installed.put("Factions", "factionsuuid");
        installed.put("Kingdoms", "kingdomsx");
        java.util.Set<String> done = new java.util.HashSet<>();
        for (var e : installed.entrySet()) {
            org.bukkit.plugin.Plugin p = Bukkit.getPluginManager().getPlugin(e.getKey());
            if (p == null || !p.isEnabled() || !done.add(e.getValue())) {
                continue;
            }
            var provider = plugin.protection().providers().stream().filter(pr -> pr.id().equals(e.getValue())).findFirst();
            check(e.getKey() + " " + version(p) + " adapter active",
                    provider.isPresent() && !(provider.get() instanceof dev.aponder.schemfoundry.protection.FailClosedProvider),
                    provider.map(pr -> pr.getClass().getSimpleName()).orElse("not registered"));
        }
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            check("Vault economy hooked", plugin.costs().hasEconomy(), plugin.costs().hasEconomy() ? "" :
                    "Vault installed but no economy provider registered");
        }
    }

    private BlockBounds site() {
        return new BlockBounds(sx - 12, world.getMinHeight() + 5, sz - 12, sx + 12, sy + 16, sz + 12);
    }

    /** Worker thread: writes schematics and fills the test site with deepslate. */
    private void prepare() {
        try {
            Path dir = plugin.schematics().directory();
            ExampleSchematics.save(ExampleSchematics.bunker(), dir.resolve("selftest_bunker.schem"));
            BlockArrayClipboard bad = new BlockArrayClipboard(new CuboidRegion(BlockVector3.at(0, 0, 0),
                    BlockVector3.at(1, 1, 1)));
            bad.setBlock(BlockVector3.at(0, 0, 0), BlockTypes.COMMAND_BLOCK.getDefaultState());
            ExampleSchematics.save(bad, dir.resolve("selftest_command.schem"));
            // 3x3x3 of air: the whole volume is excavated, so every boundary cell is open.
            ExampleSchematics.save(new BlockArrayClipboard(new CuboidRegion(BlockVector3.at(0, 0, 0),
                    BlockVector3.at(2, 2, 2))), dir.resolve("selftest_pit.schem"));
            ExampleSchematics.save(tower(), dir.resolve("selftest_tower.schem"));
            AtomicFiles.writeString(dir.resolve("selftest_corrupt.schem"), "not a schematic");
            fill(site(), BlockTypes.DEEPSLATE.getDefaultState());
            Bukkit.getScheduler().runTask(plugin, this::schematicTests);
        } catch (IOException | RuntimeException e) {
            log("FAIL preparation error: " + e);
            Bukkit.getScheduler().runTask(plugin, this::finish);
        }
    }

    private void fill(BlockBounds b, com.sk89q.worldedit.world.block.BlockState state) throws WorldEditException {
        try (EditSession es = WorldEditor.session(world)) {
            for (int x = b.minX(); x <= b.maxX(); x++) {
                for (int y = b.minY(); y <= b.maxY(); y++) {
                    for (int z = b.minZ(); z <= b.maxZ(); z++) {
                        es.setBlock(x, y, z, state);
                    }
                }
            }
        }
    }

    private BlueprintDefinition define(String id, String file) {
        MemoryConfiguration c = new MemoryConfiguration();
        c.set("schematic", file);
        c.set("placement.allowed-modes", List.of("SURFACE", "CUSTOM_Y", "BEDROCK"));
        c.set("consumption.single-use", true);
        return new BlueprintDefinition(id, c, plugin.settings());
    }

    private void schematicTests() {
        def = define("_selftest", "selftest_bunker.schem");
        plugin.registry().putRuntime(def);
        pitDef = define("_selftest_pit", "selftest_pit.schem");
        BlueprintDefinition cmd = define("_selftest_cmd", "selftest_command.schem");
        BlueprintDefinition corrupt = define("_selftest_corrupt", "selftest_corrupt.schem");
        plugin.validationWorkers().execute(() -> {
            String err = null;
            try {
                schem = plugin.schematics().load(def);
                pit = plugin.schematics().load(pitDef);
            } catch (SchematicException e) {
                err = e.getMessage();
            }
            String cmdResult = expectReject(cmd);
            String corruptResult = expectReject(corrupt);
            String traversal;
            try {
                plugin.schematics().resolve("../config.yml");
                traversal = null;
            } catch (SchematicException e) {
                traversal = e.getMessage();
            }
            String e1 = err;
            String t1 = traversal;
            Bukkit.getScheduler().runTask(plugin, () -> {
                check("schematic load (9x6x9 bunker)", e1 == null && schem != null && schem.sizeX() == 9
                        && schem.sizeY() == 6, e1);
                check("command block schematic rejected", cmdResult != null, cmdResult);
                check("corrupt schematic rejected", corruptResult != null, corruptResult);
                check("path traversal rejected", t1 != null, t1);
                if (schem == null) {
                    finish();
                    return;
                }
                itemTests();
                validate(PlacementMode.CUSTOM_Y, sy, Rotation.CLOCKWISE_90, this::afterUndergroundValidation);
            });
        });
    }

    private String expectReject(BlueprintDefinition d) {
        try {
            plugin.schematics().load(d).close();
            return null;
        } catch (SchematicException e) {
            return e.getMessage();
        }
    }

    private void itemTests() {
        try {
            UUID token = plugin.issueToken(def, null, null, System.currentTimeMillis());
            ItemStack item = plugin.items().create(def, token, null, 1L, null);
            check("blueprint item authenticates", plugin.items().read(item).isPresent(), null);
            ItemStack forged = item.clone();
            ItemMeta meta = forged.getItemMeta();
            meta.getPersistentDataContainer().set(new NamespacedKey("schemfoundry", "blueprint"),
                    PersistentDataType.STRING, "some_other_blueprint");
            forged.setItemMeta(meta);
            check("edited blueprint item rejected", plugin.items().read(forged).isEmpty(), null);
            UUID dep = UUID.randomUUID();
            IssuanceLedger.Status first = plugin.ledger().reserve(token, def.id, null, dep);
            IssuanceLedger.Status second = plugin.ledger().reserve(token, def.id, null, UUID.randomUUID());
            check("concurrent reservation of one token refused", first == IssuanceLedger.Status.OK
                    && second == IssuanceLedger.Status.RESERVED, first + "/" + second);
            plugin.ledger().release(token, dep);
        } catch (IOException e) {
            check("item tests", false, e.toString());
        }
    }

    private void validate(PlacementMode mode, int y, Rotation rot, java.util.function.Consumer<ValidatedPlan> next) {
        // The self-test changes the world with direct block edits (no Bukkit events): never reuse a cached snapshot.
        plugin.validator().invalidateAllSnapshots();
        PlacementRequest req = new PlacementRequest(new UUID(0, 0), def, schem, world, sx, sz, y, mode, rot,
                System.nanoTime(), false);
        plugin.validator().validate(null, req, () -> false, next);
    }

    private static boolean hasIssue(ValidatedPlan p, String code) {
        return p.report().issues().stream().anyMatch(i -> i.code().equals(code));
    }

    private static String issues(ValidatedPlan p) {
        return p.report().issues().stream().map(ValidationIssue::code).toList().toString();
    }

    private void afterUndergroundValidation(ValidatedPlan plan) {
        check("underground CUSTOM_Y validation passes", plan.report().valid(), issues(plan));
        check("excavation volume counted", plan.report().excavations() == 9L * 6 * 9,
                "excavations=" + plan.report().excavations());
        check("rotated bounds 9x6x9 at anchor", plan.bounds().sizeX() == 9 && plan.bounds().minY() == sy,
                plan.bounds().toString());
        if (!plan.report().valid()) {
            finish();
            return;
        }
        try {
            UUID token = plugin.issueToken(def, null, null, System.currentTimeMillis());
            Optional<String> err = plugin.deployments().start(null, new DeploymentActor(new UUID(0, 0), "selftest", true),
                    plan, token);
            check("deployment accepted", err.isEmpty(), err.orElse(""));
            if (err.isPresent()) {
                finish();
                return;
            }
            awaitDeployment(token, r -> r.state.isTerminal(), r -> afterDeployment(r, plan, token));
        } catch (IOException e) {
            check("deployment start", false, e.toString());
            finish();
        }
    }

    private void awaitDeployment(UUID token, Predicate<DeploymentRecord> done,
                                 java.util.function.Consumer<DeploymentRecord> next) {
        long deadline = System.currentTimeMillis() + 120_000;
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            Optional<DeploymentRecord> r = plugin.journal().all().stream()
                    .filter(d -> token.toString().equals(d.token)).findFirst();
            if (r.isPresent() && done.test(r.get())) {
                task.cancel();
                next.accept(r.get());
            } else if (System.currentTimeMillis() > deadline) {
                task.cancel();
                check("deployment finished in time", false, r.map(d -> d.state.name()).orElse("no record"));
                finish();
            }
        }, 5L, 5L);
    }

    private void afterDeployment(DeploymentRecord r, ValidatedPlan plan, UUID token) {
        check("deployment COMPLETED", r.state == DeploymentState.COMPLETED, r.state + " " + r.error);
        if (r.state != DeploymentState.COMPLETED) {
            finish();
            return;
        }
        // Bunker corner (0,0,0) is stone bricks; interior (4,2,4) is air; the north-facing stair at (4,1,1)
        // must face east after a 90 degree clockwise rotation.
        int[] a = schem.anchor();
        Block shell = rotated(plan, 0 - a[0], 0, 0 - a[2]);
        Block interior = rotated(plan, 4 - a[0], 2, 4 - a[2]);
        Block stair = rotated(plan, 4 - a[0], 1, 1 - a[2]);
        check("shell block pasted", shell.getType() == Material.STONE_BRICKS, shell.getType().name());
        check("interior excavated to air", interior.getType().isAir(), interior.getType().name());
        BlockData sd = stair.getBlockData();
        check("stair rotated to face east", sd instanceof Directional d && d.getFacing().name().equals("EAST"),
                sd.getAsString());
        check("no item drops from excavation", countDrops(plan) == 0, "drops=" + countDrops(plan));
        IssuanceLedger.TokenRecord tr = plugin.ledger().get(token);
        check("single-use token redeemed once", tr != null && tr.state == IssuanceLedger.State.EXHAUSTED && tr.used == 1,
                tr == null ? "missing" : tr.state + " used=" + tr.used);
        try {
            check("redeemed token cannot be reserved again",
                    plugin.ledger().reserve(token, def.id, null, UUID.randomUUID()) == IssuanceLedger.Status.EXHAUSTED, null);
        } catch (IOException e) {
            check("redeemed token cannot be reserved again", false, e.toString());
        }
        validate(PlacementMode.CUSTOM_Y, sy, Rotation.NONE, overlap -> {
            check("overlapping placement onto built structure rejected", !overlap.report().valid(), issues(overlap));
            plugin.recovery().rollback(r, false, "selftest", msg -> afterRollback(r, plan, msg));
        });
    }

    private long countDrops(ValidatedPlan plan) {
        BlockBounds b = plan.bounds().expand(3);
        return world.getEntities().stream().filter(e -> e instanceof org.bukkit.entity.Item)
                .filter(e -> b.contains(e.getLocation().getBlockX(), e.getLocation().getBlockY(),
                        e.getLocation().getBlockZ())).count();
    }

    private Block rotated(ValidatedPlan plan, int rx, int y, int rz) {
        Rotation rot = plan.rotation();
        return world.getBlockAt(plan.ax() + rot.rotateX(rx, rz), plan.ay() + y, plan.az() + rot.rotateZ(rx, rz));
    }

    private void afterRollback(DeploymentRecord r, ValidatedPlan plan, String msg) {
        check("rollback ROLLED_BACK without conflicts", r.state == DeploymentState.ROLLED_BACK && r.conflicts == 0, msg);
        int[] a = schem.anchor();
        Block interior = rotated(plan, 4 - a[0], 2, 4 - a[2]);
        check("terrain restored after rollback", interior.getType() == Material.DEEPSLATE, interior.getType().name());
        validate(PlacementMode.CUSTOM_Y, world.getMaxHeight() - 2, Rotation.NONE, high -> {
            check("world height limit enforced", hasIssue(high, "HEIGHT_LIMIT"), issues(high));
            validate(PlacementMode.CUSTOM_Y, world.getMinHeight() - 3, Rotation.NONE, low -> {
                check("world minimum height enforced", hasIssue(low, "HEIGHT_LIMIT"), issues(low));
                containerTest();
            });
        });
    }

    private void containerTest() {
        Block chest = world.getBlockAt(sx, sy + 2, sz);
        chest.setType(Material.CHEST);
        validate(PlacementMode.CUSTOM_Y, sy, Rotation.NONE, plan -> {
            check("protected container blocks excavation", hasIssue(plan, "PROTECTED_CONTAINER"), issues(plan));
            chest.setType(Material.DEEPSLATE);
            validate(PlacementMode.CUSTOM_Y, sy, Rotation.NONE, solid -> {
                Block above = world.getBlockAt(sx, sy + 6, sz);
                above.setType(Material.WATER, false);
                validate(PlacementMode.CUSTOM_Y, sy, Rotation.NONE, roofed -> {
                    check("water above a solid roof is not a hazard", !hasIssue(roofed, "FLUID_EXPOSURE"),
                            issues(roofed));
                    above.setType(Material.DEEPSLATE, false);
                    Block water = world.getBlockAt(sx + 2, sy + 1, sz);
                    water.setType(Material.WATER, false);
                    plugin.validator().invalidateAllSnapshots();
                    PlacementRequest req = new PlacementRequest(new UUID(0, 0), pitDef, pit, world, sx, sz, sy,
                            PlacementMode.CUSTOM_Y, Rotation.NONE, System.nanoTime(), false);
                    plugin.validator().validate(null, req, () -> false, wet -> {
                        check("water next to an open excavation rejected", hasIssue(wet, "FLUID_EXPOSURE"),
                                issues(wet));
                        water.setType(Material.DEEPSLATE, false);
                        validate(PlacementMode.BEDROCK, 0, Rotation.NONE, this::bedrockTest);
                    });
                });
            });
        });
    }

    private void bedrockTest(ValidatedPlan plan) {
        int floorTop = Integer.MIN_VALUE;
        BlockBounds b = plan.bounds();
        for (int x = b.minX(); x <= b.maxX(); x++) {
            for (int z = b.minZ(); z <= b.maxZ(); z++) {
                for (int y = world.getMinHeight(); y < world.getMinHeight() + 8; y++) {
                    if (world.getBlockAt(x, y, z).getType() == Material.BEDROCK) {
                        floorTop = Math.max(floorTop, y);
                    }
                }
            }
        }
        boolean hasBedrockFloor = floorTop != Integer.MIN_VALUE;
        if (!hasBedrockFloor) {
            check("bedrock mode denied without lower bedrock floor", hasIssue(plan, "NO_BEDROCK"), issues(plan));
        } else {
            check("bedrock mode sits directly above the bedrock floor", plan.ay() == floorTop + 1,
                    "anchorY=" + plan.ay() + " floorTop=" + floorTop);
            check("bedrock mode never replaces bedrock", !hasIssue(plan, "BEDROCK"), issues(plan));
        }
        crashRecoveryTest();
    }

    /** Simulates a crash during PASTING and runs the real startup reconciliation path. */
    private void crashRecoveryTest() {
        validate(PlacementMode.CUSTOM_Y, sy, Rotation.CLOCKWISE_180, plan -> {
            if (!plan.report().valid()) {
                check("crash-recovery setup", false, issues(plan));
                finish();
                return;
            }
            try {
                UUID token = plugin.issueToken(def, null, null, System.currentTimeMillis());
                Optional<String> err = plugin.deployments().start(null,
                        new DeploymentActor(new UUID(0, 0), "selftest", true), plan, token);
                if (err.isPresent()) {
                    check("crash-recovery deployment", false, err.get());
                    finish();
                    return;
                }
                awaitDeployment(token, d -> d.state.isTerminal(), r -> {
                    try {
                        r.state = DeploymentState.PASTING; // pretend the server died mid-paste
                        r.redemption = "RESERVED";
                        IssuanceLedger.TokenRecord tr = plugin.ledger().get(token);
                        plugin.journal().save(r);
                        plugin.recovery().reconcileOnStartup();
                        awaitDeployment(token, d -> d.state == DeploymentState.ROLLED_BACK
                                || d.state == DeploymentState.RECOVERY_REQUIRED, rec -> {
                            int[] a = schem.anchor();
                            Block interior = rotated(plan, 4 - a[0], 2, 4 - a[2]);
                            check("interrupted deployment rolled back on startup recovery",
                                    rec.state == DeploymentState.ROLLED_BACK && interior.getType() == Material.DEEPSLATE,
                                    rec.state + " interior=" + interior.getType() + " (token was " + (tr == null ? "?" : tr.state) + ")");
                            entityGuardTest();
                        });
                    } catch (IOException e) {
                        check("crash-recovery", false, e.toString());
                        finish();
                    }
                });
            } catch (IOException e) {
                check("crash-recovery", false, e.toString());
                finish();
            }
        });
    }

    /** 5x6x5 stone-brick tower with an armor stand inside, used for staged construction and entity pasting. */
    private static com.sk89q.worldedit.extent.clipboard.Clipboard tower() throws WorldEditException {
        BlockArrayClipboard c = new BlockArrayClipboard(new CuboidRegion(BlockVector3.at(0, 0, 0), BlockVector3.at(4, 5, 4)));
        c.setOrigin(BlockVector3.at(2, 0, 2));
        for (int x = 0; x <= 4; x++) {
            for (int y = 0; y <= 5; y++) {
                for (int z = 0; z <= 4; z++) {
                    boolean shell = x == 0 || x == 4 || y == 0 || y == 5 || z == 0 || z == 4;
                    c.setBlock(BlockVector3.at(x, y, z), shell ? BlockTypes.STONE_BRICKS.getDefaultState()
                            : BlockTypes.AIR.getDefaultState());
                }
            }
        }
        c.createEntity(new com.sk89q.worldedit.util.Location(c, 3.5, 1.0, 1.5),
                new com.sk89q.worldedit.entity.BaseEntity(com.sk89q.worldedit.world.entity.EntityTypes.ARMOR_STAND));
        return c;
    }

    /** A player or protected entity standing in the build area must block validation. */
    private void entityGuardTest() {
        org.bukkit.entity.ArmorStand stand = world.spawn(new org.bukkit.Location(world, sx + 0.5, sy + 2, sz + 0.5),
                org.bukkit.entity.ArmorStand.class);
        validate(PlacementMode.CUSTOM_Y, sy, Rotation.NONE, plan -> {
            check("armor stand inside the build area blocks placement", hasIssue(plan, "ENTITY"), issues(plan));
            stand.remove();
            validate(PlacementMode.CUSTOM_Y, sy, Rotation.NONE, clear -> {
                check("placement valid again once the entity is gone", clear.report().valid(), issues(clear));
                stagedAndEntityTest();
            });
        });
    }

    /** LAYERED construction plus entity pasting, then rollback must remove the pasted entity. */
    private void stagedAndEntityTest() {
        MemoryConfiguration c = new MemoryConfiguration();
        c.set("schematic", "selftest_tower.schem");
        c.set("placement.allowed-modes", List.of("CUSTOM_Y"));
        c.set("construction.mode", "LAYERED");
        c.set("security.allow-entities", true);
        BlueprintDefinition towerDef = new BlueprintDefinition("_selftest_tower", c, plugin.settings());
        plugin.registry().putRuntime(towerDef);
        plugin.validationWorkers().execute(() -> {
            LoadedSchematic tower;
            try {
                tower = plugin.schematics().load(towerDef);
            } catch (SchematicException e) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    check("tower schematic loads", false, e.getMessage());
                    finish();
                });
                return;
            }
            LoadedSchematic t = tower;
            Bukkit.getScheduler().runTask(plugin, () -> {
                check("schematic entity accepted for pasting", t.pasteEntities().size() == 1,
                        "entities=" + t.pasteEntities().size());
                plugin.validator().invalidateAllSnapshots();
                PlacementRequest req = new PlacementRequest(new UUID(0, 0), towerDef, t, world, sx, sz, sy,
                        PlacementMode.CUSTOM_Y, Rotation.CLOCKWISE_90, System.nanoTime(), false);
                plugin.validator().validate(null, req, () -> false, plan -> {
                    if (!plan.report().valid()) {
                        check("tower placement validates", false, issues(plan));
                        finish();
                        return;
                    }
                    try {
                        UUID token = plugin.issueToken(towerDef, null, null, System.currentTimeMillis());
                        Optional<String> err = plugin.deployments().start(null,
                                new DeploymentActor(new UUID(0, 0), "selftest", true), plan, token);
                        if (err.isPresent()) {
                            check("tower deployment accepted", false, err.get());
                            finish();
                            return;
                        }
                        awaitDeployment(token, d -> d.state.isTerminal(),
                                r -> Bukkit.getScheduler().runTaskLater(plugin, () -> afterTower(r, plan), 10L));
                    } catch (IOException e) {
                        check("tower deployment", false, e.toString());
                        finish();
                    }
                });
            });
        });
    }

    private void afterTower(DeploymentRecord r, ValidatedPlan plan) {
        check("layered deployment COMPLETED", r.state == DeploymentState.COMPLETED, r.state + " " + r.error);
        check("one construction step per schematic layer", r.layersBuilt == 6, "layers=" + r.layersBuilt);
        check("stage timings recorded", r.timings.containsKey("paste") && r.timings.containsKey("snapshot"),
                r.timings.toString());
        BlockBounds b = plan.bounds();
        long stands = world.getNearbyEntities(new org.bukkit.util.BoundingBox(b.minX(), b.minY(), b.minZ(), b.maxX() + 1,
                b.maxY() + 1, b.maxZ() + 1), e -> e instanceof org.bukkit.entity.ArmorStand).size();
        check("schematic armor stand pasted inside the structure", r.entitiesPasted == 1 && stands == 1,
                "pasted=" + r.entitiesPasted + " found=" + stands);
        // Clipboard (3.5, 1, 1.5) relative to the anchor centre (2.5, 2.5) is (+1, -1); rotated 90 -> (+1, +1).
        var standAt = world.getNearbyEntities(new org.bukkit.util.BoundingBox(b.minX(), b.minY(), b.minZ(), b.maxX() + 1,
                b.maxY() + 1, b.maxZ() + 1), e -> e instanceof org.bukkit.entity.ArmorStand).stream().findFirst();
        check("pasted entity position follows the rotation", standAt.isPresent()
                && Math.abs(standAt.get().getLocation().getX() - (plan.ax() + 1.5)) < 0.01
                && Math.abs(standAt.get().getLocation().getZ() - (plan.az() + 1.5)) < 0.01,
                standAt.map(e -> e.getLocation().toVector().toString()).orElse("none"));
        plugin.recovery().rollback(r, false, "selftest", msg -> {
            long left = world.getNearbyEntities(new org.bukkit.util.BoundingBox(b.minX(), b.minY(), b.minZ(), b.maxX() + 1,
                    b.maxY() + 1, b.maxZ() + 1), e -> e instanceof org.bukkit.entity.ArmorStand).size();
            check("rollback removes the pasted entity and restores terrain",
                    r.state == DeploymentState.ROLLED_BACK && left == 0
                            && world.getBlockAt(plan.ax(), plan.ay() + 2, plan.az()).getType() == Material.DEEPSLATE,
                    msg + " standsLeft=" + left);
            plugin.registry().removeRuntime("_selftest_tower");
            finish();
        });
    }

    private void finish() {
        plugin.registry().removeRuntime("_selftest");
        log("Finished: " + passed + " passed, " + failed + " failed");
        lines.add(0, "SchemFoundry self-test " + Instant.now() + " on " + Bukkit.getVersion());
        try {
            Files.write(plugin.dataPath().resolve("selftest-report.txt"), lines);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not write selftest report: " + e);
        }
        for (int cx = (sx >> 4) - 2; cx <= (sx >> 4) + 2; cx++) {
            for (int cz = (sz >> 4) - 2; cz <= (sz >> 4) + 2; cz++) {
                world.removePluginChunkTicket(cx, cz, plugin);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static String version(org.bukkit.plugin.Plugin p) {
        return p.getDescription().getVersion();
    }

    BlueprintItems items() {
        return plugin.items();
    }
}
