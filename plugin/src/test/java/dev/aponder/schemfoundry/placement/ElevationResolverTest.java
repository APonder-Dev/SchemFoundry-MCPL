package dev.aponder.schemfoundry.placement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.config.Settings.Alignment;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class ElevationResolverTest {
    static final BlockBounds FOOT = new BlockBounds(0, -64, 0, 3, -64, 3);

    @BeforeAll
    static void server() {
        MockBukkit.mock();
    }

    @AfterAll
    static void stop() {
        MockBukkit.unmock();
    }

    @Test
    void surfaceUsesHighestColumnOfUnevenTerrain() {
        FakeWorld w = new FakeWorld(-64, 320).fill(0, -64, 0, 3, 62, 3, Material.STONE).fill(0, 63, 0, 1, 63, 3,
                Material.GRASS_BLOCK);
        ElevationResolver.Result r = ElevationResolver.surface(w, FOOT, Alignment.HIGHEST, 4, 0.5, 8);
        assertTrue(r.ok(), r.failureMessage());
        assertEquals(64, r.baseY());
    }

    @Test
    void surfaceRejectsInsufficientSupport() {
        FakeWorld w = new FakeWorld(-64, 320).fill(0, -64, 0, 3, 62, 3, Material.STONE).set(0, 63, 0, Material.STONE);
        ElevationResolver.Result r = ElevationResolver.surface(w, FOOT, Alignment.HIGHEST, 4, 0.6, 8);
        assertEquals("SURFACE_SUPPORT", r.failureCode());
    }

    @Test
    void surfaceRejectsSteepTerrain() {
        FakeWorld w = new FakeWorld(-64, 320).fill(0, -64, 0, 3, 62, 3, Material.STONE).fill(3, 63, 3, 3, 80, 3,
                Material.STONE);
        assertEquals("SURFACE_UNEVEN", ElevationResolver.surface(w, FOOT, Alignment.HIGHEST, 4, 0, 8).failureCode());
    }

    @Test
    void surfaceIgnoresLeaves() {
        FakeWorld w = new FakeWorld(-64, 320).fill(0, -64, 0, 3, 62, 3, Material.STONE).fill(0, 70, 0, 3, 70, 3,
                Material.OAK_LEAVES);
        assertEquals(63, ElevationResolver.surface(w, FOOT, Alignment.HIGHEST, 4, 1, 8).baseY());
    }

    @Test
    void bedrockFloorUsesHighestBedrockOfUnevenFloor() {
        FakeWorld w = new FakeWorld(-64, 320).fill(0, -63, 0, 3, 0, 3, Material.DEEPSLATE)
                .fill(0, -64, 0, 3, -64, 3, Material.BEDROCK).set(2, -61, 2, Material.BEDROCK);
        ElevationResolver.Result r = ElevationResolver.bedrock(w, FOOT, 8, true, 8);
        assertTrue(r.ok(), r.failureMessage());
        assertEquals(-60, r.baseY(), "directly above the highest bedrock, so no bedrock is ever replaced");
    }

    @Test
    void netherRoofIsNotMistakenForTheFloor() {
        // Nether-like world: floor bedrock at 0..4, roof bedrock at 123..127.
        BlockBounds foot = new BlockBounds(0, 0, 0, 3, 0, 3);
        FakeWorld w = new FakeWorld(0, 256).fill(0, 0, 0, 3, 0, 3, Material.BEDROCK).fill(0, 1, 0, 3, 30, 3,
                Material.NETHERRACK).fill(0, 123, 0, 3, 127, 3, Material.BEDROCK);
        ElevationResolver.Result r = ElevationResolver.bedrock(w, foot, 8, true, 8);
        assertEquals(1, r.baseY());
    }

    @Test
    void missingBedrockFloorIsDenied() {
        FakeWorld end = new FakeWorld(0, 256).fill(0, 40, 0, 3, 60, 3, Material.END_STONE);
        BlockBounds foot = new BlockBounds(0, 0, 0, 3, 0, 3);
        ElevationResolver.Result r = ElevationResolver.bedrock(end, foot, 8, true, 8);
        assertFalse(r.ok());
        assertEquals("NO_BEDROCK", r.failureCode());
    }

    @Test
    void cavesOverBedrockFailFoundationCheck() {
        FakeWorld w = new FakeWorld(-64, 320).fill(0, -64, 0, 3, -64, 3, Material.BEDROCK)
                .set(0, -62, 0, Material.BEDROCK);
        assertEquals("BEDROCK_SUPPORT", ElevationResolver.bedrock(w, FOOT, 8, true, 8).failureCode());
        w.fill(1, -63, 0, 3, -62, 3, Material.DEEPSLATE).fill(0, -63, 1, 0, -62, 3, Material.DEEPSLATE);
        assertTrue(ElevationResolver.bedrock(w, FOOT, 8, true, 8).ok());
    }
}
