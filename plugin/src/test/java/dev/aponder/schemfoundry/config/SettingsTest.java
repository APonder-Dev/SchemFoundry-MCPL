package dev.aponder.schemfoundry.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.api.model.PlacementMode;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class SettingsTest {
    @BeforeAll
    static void server() {
        MockBukkit.mock();
    }

    @AfterAll
    static void stop() {
        MockBukkit.unmock();
    }

    static Settings bundled() {
        YamlConfiguration c = YamlConfiguration.loadConfiguration(new InputStreamReader(
                SettingsTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
        return new Settings(c, Logger.getLogger("t"));
    }

    @Test
    void bundledConfigMatchesDocumentedDefaults() {
        Settings s = bundled();
        assertEquals(5, s.wireRefreshTicks);
        assertEquals(200, s.wireMaxParticles);
        assertEquals(1.5, s.wireSpacing);
        assertEquals(64, s.wireMaxDistance);
        assertEquals(120, s.inactivityTimeoutSeconds);
        assertEquals(20, s.revalidateSeconds);
        assertEquals(50000, s.maxExcavationBlocks);
        assertTrue(s.excavatable.contains(Material.DEEPSLATE));
        assertFalse(s.excavatable.contains(Material.BEDROCK));
        assertFalse(s.allowCommandBlocks);
        assertTrue(s.denyUnknown);
        assertFalse(s.allowBypassPermission);
        assertEquals(Settings.CollisionPolicy.STRICT, s.surfacePolicy);
        assertTrue(s.blockingEntities.containsAll(java.util.Set.of("PLAYER", "ARMOR_STAND", "TAMED")));
        assertEquals(Settings.ConstructionMode.INSTANT, s.constructionMode);
        assertFalse(s.allowEntityPasting);
        assertTrue(s.allowedEntities.contains("minecraft:armor_stand"));
        assertFalse(s.allowedEntities.stream().anyMatch(e -> e.contains("zombie")));
    }

    @Test
    void valuesAreClamped() throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString("preview:\n  wireframe:\n    max-particles-per-update: 999999\n    refresh-ticks: 0\n");
        Settings s = new Settings(c, Logger.getLogger("t"));
        assertEquals(5000, s.wireMaxParticles);
        assertEquals(1, s.wireRefreshTicks);
    }

    @Test
    void blueprintDefinitionsParseAndRespectGlobalSwitches() throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString("placement:\n  bedrock:\n    enabled: false\n");
        Settings s = new Settings(c, Logger.getLogger("t"));
        MemoryConfiguration b = new MemoryConfiguration();
        b.set("schematic", "lab.schem");
        b.set("placement.allowed-modes", List.of("CUSTOM_Y", "BEDROCK"));
        b.set("consumption.single-use", false);
        b.set("consumption.uses", 5);
        b.set("restrictions.require-claim-permission", false);
        BlueprintDefinition d = new BlueprintDefinition("lab", b, s);
        assertEquals(java.util.Set.of(PlacementMode.CUSTOM_Y), d.allowedModes);
        assertEquals(5, d.uses);
        assertTrue(d.requireClaimPermission, "opt-out is ignored unless protection.allow-blueprint-opt-out");
    }

    @Test
    void invalidBlueprintIdsAreRejected() {
        MemoryConfiguration b = new MemoryConfiguration();
        b.set("schematic", "x.schem");
        Settings s = new Settings(new YamlConfiguration(), Logger.getLogger("t"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new BlueprintDefinition("../evil", b, s));
    }
}
