package dev.aponder.schemfoundry.schematic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.aponder.schemfoundry.schematic.SecurityPolicy.Decision;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class SecurityPolicyTest {
    final SecurityPolicy strict = new SecurityPolicy(false, false, false, true);
    final SecurityPolicy permissive = new SecurityPolicy(true, true, true, false);

    @Test
    void commandCapableBlocksRequireAuthorization() {
        for (Material m : new Material[] {Material.COMMAND_BLOCK, Material.CHAIN_COMMAND_BLOCK,
                Material.REPEATING_COMMAND_BLOCK, Material.STRUCTURE_BLOCK, Material.JIGSAW}) {
            assertEquals(Decision.REJECT, strict.decide(m, false, null), m.name());
            assertEquals(Decision.ALLOW, permissive.decide(m, true, "x"), m.name());
        }
    }

    @Test
    void spawnersRequireAuthorization() {
        assertEquals(Decision.REJECT, strict.decide(Material.SPAWNER, true, "{}"));
        assertEquals(Decision.ALLOW, permissive.decide(Material.SPAWNER, true, "{}"));
    }

    @Test
    void containerInventoriesAreStrippedByDefault() {
        assertEquals(Decision.STRIP_DATA, strict.decide(Material.CHEST, true, "{Items:[...]}"));
        assertEquals(Decision.STRIP_DATA, strict.decide(Material.SHULKER_BOX, true, "{}"));
        assertEquals(Decision.ALLOW, strict.decide(Material.CHEST, false, null));
        assertEquals(Decision.ALLOW, permissive.decide(Material.BARREL, true, "{}"));
    }

    @Test
    void commandSignsAreStripped() {
        assertEquals(Decision.STRIP_DATA, strict.decide(Material.OAK_SIGN, true,
                "{front_text:{messages:['{\"clickEvent\":{\"action\":\"run_command\"}}']}}"));
        assertEquals(Decision.ALLOW, strict.decide(Material.OAK_SIGN, true, "{front_text:{messages:['hello']}}"));
    }

    @Test
    void ordinaryBlocksAreAllowed() {
        assertEquals(Decision.ALLOW, strict.decide(Material.STONE_BRICKS, false, null));
    }
}
