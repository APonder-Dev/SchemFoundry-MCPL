package dev.aponder.schemfoundry.gui;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.schematic.LoadedSchematic;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Paginated blueprint library. Everyone with schemfoundry.library sees the blueprints they may use, with size,
 * modes, uses, cooldown and cost. Players with schemfoundry.admin.give can click an entry to receive one (audited).
 */
public final class LibraryGui implements InventoryHolder {
    public static final int PAGE_SIZE = 45;
    public static final int SLOT_PREV = 45;
    public static final int SLOT_CLOSE = 49;
    public static final int SLOT_NEXT = 53;

    private final int page;
    private final List<String> ids;
    private Inventory inventory;

    private LibraryGui(int page, List<String> ids) {
        this.page = page;
        this.ids = ids;
    }

    public int page() {
        return page;
    }

    /** Blueprint id shown in a slot of this page, or null. */
    public String idAt(int slot) {
        int i = page * PAGE_SIZE + slot;
        return slot >= 0 && slot < PAGE_SIZE && i < ids.size() ? ids.get(i) : null;
    }

    public int pages() {
        return Math.max(1, (ids.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public static List<BlueprintDefinition> visible(SchemFoundryPlugin plugin, Player p) {
        List<BlueprintDefinition> out = new ArrayList<>();
        boolean admin = p.hasPermission("schemfoundry.admin.give");
        for (BlueprintDefinition d : plugin.registry().all()) {
            if (d.id.startsWith("_")) {
                continue;
            }
            if (admin || d.enabled && (d.permission.isEmpty() || p.hasPermission(d.permission))) {
                out.add(d);
            }
        }
        return out;
    }

    public static void open(SchemFoundryPlugin plugin, Player p, int page) {
        List<BlueprintDefinition> defs = visible(plugin, p);
        List<String> ids = defs.stream().map(d -> d.id).toList();
        LibraryGui holder = new LibraryGui(0, ids);
        int pages = holder.pages();
        int pg = Math.max(0, Math.min(page, pages - 1));
        holder = new LibraryGui(pg, ids);
        Inventory inv = ConfirmGui.createInventory(holder, 54, plugin.messages().get("library.title", "page", pg + 1,
                "pages", pages));
        holder.inventory = inv;
        boolean admin = p.hasPermission("schemfoundry.admin.give");
        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            String id = holder.idAt(slot);
            if (id == null) {
                break;
            }
            BlueprintDefinition d = plugin.registry().get(id).orElse(null);
            if (d == null) {
                continue;
            }
            inv.setItem(slot, entry(plugin, p, d, admin));
        }
        ItemStack filler = ConfirmGui.item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = PAGE_SIZE; slot < 54; slot++) {
            inv.setItem(slot, filler);
        }
        if (pg > 0) {
            inv.setItem(SLOT_PREV, ConfirmGui.item(Material.ARROW, plugin.messages().item("library.prev"), List.of()));
        }
        if (pg < pages - 1) {
            inv.setItem(SLOT_NEXT, ConfirmGui.item(Material.ARROW, plugin.messages().item("library.next"), List.of()));
        }
        inv.setItem(SLOT_CLOSE, ConfirmGui.item(Material.BARRIER, plugin.messages().item("library.close"), List.of()));
        p.openInventory(inv);
    }

    private static ItemStack entry(SchemFoundryPlugin plugin, Player p, BlueprintDefinition d, boolean admin) {
        List<String> lore = new ArrayList<>();
        LoadedSchematic ls = plugin.schematics().cached(d.id);
        lore.add(plugin.messages().item("library.line.size", "value",
                ls == null ? "not loaded yet" : ls.sizeX() + " x " + ls.sizeY() + " x " + ls.sizeZ()));
        lore.add(plugin.messages().item("library.line.modes", "value",
                d.allowedModes.stream().map(PlacementMode::key).sorted().collect(Collectors.joining(", "))));
        lore.add(plugin.messages().item("library.line.uses", "value", d.uses == 0 ? "reusable"
                : d.uses == 1 ? "single use" : d.uses + " uses"));
        int used = plugin.ledger().usage(p.getUniqueId(), d.id);
        lore.add(plugin.messages().item("library.line.used", "value",
                used + (d.maxUsesPerPlayer > 0 ? " / " + d.maxUsesPerPlayer : "")));
        if (d.cooldownSeconds > 0) {
            long left = plugin.ledger().lastUse(p.getUniqueId(), d.id) + d.cooldownSeconds * 1000L - System.currentTimeMillis();
            lore.add(plugin.messages().item("library.line.cooldown", "value",
                    left > 0 ? (left / 1000 + 1) + "s left" : "ready"));
        }
        List<String> costs = d.costDescription();
        lore.add(plugin.messages().item("library.line.cost", "value", costs.isEmpty() ? "none" : String.join(", ", costs)));
        if (!d.enabled) {
            lore.add(plugin.messages().item("library.line.disabled"));
        }
        if (admin) {
            lore.add(plugin.messages().item("library.line.admin-give"));
        }
        ItemStack it = ConfirmGui.item(d.itemMaterial, dev.aponder.schemfoundry.config.Messages.itemText(d.itemName), lore);
        return it;
    }
}
