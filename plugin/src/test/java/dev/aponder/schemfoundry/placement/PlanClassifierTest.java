package dev.aponder.schemfoundry.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.api.model.Rotation;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import dev.aponder.schemfoundry.config.Settings.CollisionPolicy;
import dev.aponder.schemfoundry.config.Settings.HazardPolicy;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class PlanClassifierTest {
    static final Set<Material> DIG = Set.of(Material.STONE, Material.DEEPSLATE, Material.DIRT, Material.GRAVEL);
    static final Set<Material> REPLACE = Set.of(Material.SHORT_GRASS);

    @BeforeAll
    static void server() {
        MockBukkit.mock();
    }

    @AfterAll
    static void stop() {
        MockBukkit.unmock();
    }

    /** 3x3x3 hollow room: solid shell, air interior. */
    static PlacementTemplate room(boolean excavate) {
        return PlacementTemplate.build(new int[] {0, 0, 0}, new int[] {2, 2, 2}, new int[] {1, 0, 1}, Rotation.NONE,
                excavate, 0, new PlacementTemplate.CellSource() {
                    @Override
                    public byte kind(int x, int y, int z) {
                        return x == 1 && y == 1 && z == 1 ? CellKind.CLEAR : CellKind.PLACE_SOLID;
                    }

                    @Override
                    public Object block(int x, int y, int z) {
                        return "stone_bricks";
                    }
                }, UnaryOperator.identity());
    }

    static TerrainRules rules(CollisionPolicy p) {
        return new TerrainRules(p, DIG, REPLACE, true, true, HazardPolicy.REJECT, HazardPolicy.REJECT, 1000);
    }

    static boolean has(Classification c, String code) {
        return c.issues().stream().map(ValidationIssue::code).anyMatch(code::equals);
    }

    @Test
    void solidStoneIsFullyExcavated() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -20, -5, 5, 0, 5, Material.STONE);
        Classification c = PlanClassifier.classify(room(true), 0, -10, 0, w, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8);
        assertTrue(c.issues().isEmpty(), c.issues().toString());
        assertEquals(1, c.breaks(), "interior air cell excavated");
        assertEquals(26, c.replaces(), "shell replaces stone");
        assertEquals(27, c.excavations());
        assertEquals(26, c.placements());
    }

    @Test
    void existingCaveAirNeedsNoExcavation() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -20, -5, 5, 0, 5, Material.STONE).set(0, -9, 0, Material.CAVE_AIR);
        Classification c = PlanClassifier.classify(room(true), 0, -10, 0, w, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8);
        assertEquals(0, c.breaks());
        assertTrue(c.issues().isEmpty());
    }

    @Test
    void bedrockIsNeverRemoved() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -64, -5, 5, 0, 5, Material.DEEPSLATE).set(0, -64, 0, Material.BEDROCK);
        Classification c = PlanClassifier.classify(room(true), 0, -64, 0, w, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8);
        assertTrue(has(c, "BEDROCK"));
    }

    @Test
    void containersAndSensitiveBlocksBlockExcavation() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -20, -5, 5, 0, 5, Material.STONE).set(0, -10, 0, Material.CHEST)
                .set(1, -10, 0, Material.SPAWNER);
        Classification c = PlanClassifier.classify(room(true), 0, -10, 0, w, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8);
        assertTrue(has(c, "PROTECTED_CONTAINER"));
        assertTrue(has(c, "PROTECTED_BLOCK"));
    }

    @Test
    void oresAreNotExcavatableByDefault() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -20, -5, 5, 0, 5, Material.STONE).set(1, -9, 1, Material.DIAMOND_ORE);
        Classification c = PlanClassifier.classify(room(true), 0, -10, 0, w, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8);
        assertTrue(has(c, "UNAUTHORIZED_TERRAIN"));
        assertEquals(1, c.conflictSamples().stream().filter(p -> p.x() == 1 && p.y() == -9 && p.z() == 1).count());
    }

    @Test
    void strictSurfacePolicyRejectsOverlapButAllowsGrass() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, 60, -5, 5, 63, 5, Material.DIRT).set(0, 64, 0, Material.SHORT_GRASS);
        Classification ok = PlanClassifier.classify(room(false), 0, 64, 0, w, rules(CollisionPolicy.STRICT), 8);
        assertTrue(ok.issues().isEmpty(), ok.issues().toString());
        assertEquals(1, ok.replaces());
        w.set(1, 65, 0, Material.OAK_PLANKS);
        Classification bad = PlanClassifier.classify(room(false), 0, 64, 0, w, rules(CollisionPolicy.STRICT), 8);
        assertTrue(has(bad, "COLLISION"));
    }

    @Test
    void waterInsideAndBesideTheVolumeIsRejected() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -20, -5, 5, 0, 5, Material.STONE).set(1, -9, 1, Material.WATER);
        assertTrue(has(PlanClassifier.classify(room(true), 0, -10, 0, w,
                rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8), "FLUID"));
        // open-topped variant: a CLEAR cell on the boundary next to lava outside
        PlacementTemplate pit = PlacementTemplate.build(new int[] {0, 0, 0}, new int[] {0, 0, 0}, new int[] {0, 0, 0},
                Rotation.NONE, true, 0, new PlacementTemplate.CellSource() {
                    @Override
                    public byte kind(int x, int y, int z) {
                        return CellKind.CLEAR;
                    }

                    @Override
                    public Object block(int x, int y, int z) {
                        return null;
                    }
                }, UnaryOperator.identity());
        FakeWorld lava = new FakeWorld(-64, 320).fill(-2, -12, -2, 2, -8, 2, Material.STONE).set(1, -10, 0, Material.LAVA);
        assertTrue(has(PlanClassifier.classify(pit, 0, -10, 0, lava, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8),
                "FLUID_EXPOSURE"));
    }

    @Test
    void gravelAboveOpenCellIsRejected() {
        PlacementTemplate pit = PlacementTemplate.build(new int[] {0, 0, 0}, new int[] {0, 0, 0}, new int[] {0, 0, 0},
                Rotation.NONE, true, 0, new PlacementTemplate.CellSource() {
                    @Override
                    public byte kind(int x, int y, int z) {
                        return CellKind.CLEAR;
                    }

                    @Override
                    public Object block(int x, int y, int z) {
                        return null;
                    }
                }, UnaryOperator.identity());
        FakeWorld w = new FakeWorld(-64, 320).fill(-2, -12, -2, 2, -8, 2, Material.STONE).set(0, -9, 0, Material.GRAVEL);
        assertTrue(has(PlanClassifier.classify(pit, 0, -10, 0, w, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8),
                "GRAVITY"));
    }

    @Test
    void excavationLimitIsEnforced() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -20, -5, 5, 0, 5, Material.STONE);
        TerrainRules small = new TerrainRules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN, DIG, REPLACE, true, true,
                HazardPolicy.REJECT, HazardPolicy.REJECT, 10);
        assertTrue(has(PlanClassifier.classify(room(true), 0, -10, 0, w, small, 8), "EXCAVATION_LIMIT"));
    }

    @Test
    void unloadedAreaFailsClosed() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -20, -5, 5, 0, 5, Material.STONE);
        w.loadedMaxX = 0;
        assertTrue(has(PlanClassifier.classify(room(true), 0, -10, 0, w, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 8),
                "UNLOADED"));
    }

    @Test
    void samplesAreBounded() {
        FakeWorld w = new FakeWorld(-64, 320).fill(-5, -20, -5, 5, 0, 5, Material.OBSIDIAN);
        Classification c = PlanClassifier.classify(room(true), 0, -10, 0, w, rules(CollisionPolicy.EXCAVATE_ALLOWED_TERRAIN), 3);
        assertEquals(3, c.issues().get(0).samples().size());
    }
}
