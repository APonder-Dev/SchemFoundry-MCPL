package dev.aponder.schemfoundry.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.config.Settings;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class BlueprintItemsTest {
    static BlueprintDefinition def;
    static final byte[] KEY = new byte[32];

    @BeforeAll
    static void setUp() {
        MockBukkit.mock();
        Settings settings = new Settings(new YamlConfiguration(), Logger.getLogger("test"));
        MemoryConfiguration c = new MemoryConfiguration();
        c.set("schematic", "lab.schem");
        c.set("item.material", "MAP");
        c.set("item.name", "<gold>Lab");
        c.set("item.lore", List.of("<gray>line"));
        def = new BlueprintDefinition("lab", c, settings);
        KEY[0] = 7;
    }

    @AfterAll
    static void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void createdItemsAuthenticate() {
        BlueprintItems items = new BlueprintItems("schemfoundry", KEY);
        UUID token = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        ItemStack it = items.create(def, token, owner, 42L, null);
        assertEquals(Material.MAP, it.getType());
        var data = items.read(it).orElseThrow();
        assertEquals("lab", data.blueprintId());
        assertEquals(token, data.token());
        assertEquals(owner, data.owner());
        assertEquals(42L, data.issuedAt());
    }

    @Test
    void displayNameAndMaterialAloneDoNotMakeABlueprint() {
        BlueprintItems items = new BlueprintItems("schemfoundry", KEY);
        ItemStack fake = new ItemStack(Material.MAP);
        ItemMeta m = fake.getItemMeta();
        BlueprintItems.setName(m, "Lab");
        fake.setItemMeta(m);
        assertFalse(items.isBlueprint(fake));
        assertTrue(items.read(fake).isEmpty());
    }

    @Test
    void tamperedDataIsRejected() {
        BlueprintItems items = new BlueprintItems("schemfoundry", KEY);
        ItemStack it = items.create(def, UUID.randomUUID(), null, 1L, null);
        for (String key : List.of("blueprint", "token")) {
            ItemStack copy = it.clone();
            ItemMeta meta = copy.getItemMeta();
            meta.getPersistentDataContainer().set(new NamespacedKey("schemfoundry", key), PersistentDataType.STRING,
                    key.equals("token") ? UUID.randomUUID().toString() : "other");
            copy.setItemMeta(meta);
            assertTrue(items.read(copy).isEmpty(), "tampered " + key);
        }
        ItemStack owner = it.clone();
        ItemMeta meta = owner.getItemMeta();
        meta.getPersistentDataContainer().set(new NamespacedKey("schemfoundry", "owner"), PersistentDataType.STRING,
                UUID.randomUUID().toString());
        owner.setItemMeta(meta);
        assertTrue(items.read(owner).isEmpty(), "added owner");
    }

    @Test
    void itemsFromAnotherServerKeyAreRejected() {
        ItemStack it = new BlueprintItems("schemfoundry", KEY).create(def, UUID.randomUUID(), null, 1L, null);
        byte[] other = KEY.clone();
        other[1] = 9;
        assertTrue(new BlueprintItems("schemfoundry", other).read(it).isEmpty());
    }

    @Test
    void duplicatedItemsShareOneToken() {
        BlueprintItems items = new BlueprintItems("schemfoundry", KEY);
        ItemStack it = items.create(def, UUID.randomUUID(), null, 1L, null);
        ItemStack dupe = it.clone();
        assertEquals(items.read(it).orElseThrow().token(), items.read(dupe).orElseThrow().token(),
                "a creative-mode copy carries the same token, so the ledger admits only one redemption");
    }
}
