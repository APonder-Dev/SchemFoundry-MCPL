package dev.aponder.schemfoundry.gui;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.ValidationReport;
import dev.aponder.schemfoundry.preview.PreviewSession;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Confirmation screen bound to one immutable plan id. */
public final class ConfirmGui implements InventoryHolder {
    public static final int SLOT_CONFIRM = 11;
    public static final int SLOT_INFO = 13;
    public static final int SLOT_CANCEL = 15;

    private final UUID planId;
    private final UUID playerId;
    private Inventory inventory;

    private ConfirmGui(UUID planId, UUID playerId) {
        this.planId = planId;
        this.playerId = playerId;
    }

    public UUID planId() {
        return planId;
    }

    public UUID playerId() {
        return playerId;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public static void open(SchemFoundryPlugin plugin, Player p, PreviewSession s, ValidatedPlan plan) {
        ConfirmGui holder = new ConfirmGui(plan.id(), p.getUniqueId());
        Inventory inv = createInventory(holder, 27, plugin.messages().get("gui.title"));
        holder.inventory = inv;
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, filler);
        }
        ValidationReport r = plan.report();
        BlockBounds b = plan.bounds();
        List<String> lore = new ArrayList<>();
        lore.add(line(plugin, "gui.line.blueprint", "value", plan.def().id));
        lore.add(line(plugin, "gui.line.mode", "value", plan.mode().key()));
        lore.add(line(plugin, "gui.line.world", "value", plan.worldName()));
        lore.add(line(plugin, "gui.line.position", "value", plan.ax() + ", " + plan.ay() + ", " + plan.az()));
        lore.add(line(plugin, "gui.line.rotation", "value", plan.rotation().degrees() + "°"));
        lore.add(line(plugin, "gui.line.size", "value", b.sizeX() + " x " + b.sizeY() + " x " + b.sizeZ()));
        lore.add(line(plugin, "gui.line.range", "value", "Y " + b.minY() + " to " + b.maxY()));
        lore.add(line(plugin, "gui.line.excavate", "value", String.format(Locale.ROOT, "%,d", r.excavations())));
        lore.add(line(plugin, "gui.line.place", "value", String.format(Locale.ROOT, "%,d", r.placements())));
        lore.add(line(plugin, "gui.line.replace", "value", String.format(Locale.ROOT, "%,d", r.replacements())));
        lore.add(line(plugin, "gui.line.protection", "value", "VALID"));
        lore.add(line(plugin, "gui.line.collision", "value", "0 conflicts"));
        lore.add(line(plugin, "gui.line.item", "value", plan.def().singleUse() ? "consumed on success"
                : plan.def().uses == 0 ? "not consumed" : "one use consumed on success"));
        List<String> costs = plan.def().costDescription();
        lore.add(line(plugin, "gui.line.cost", "value", costs.isEmpty() ? "none" : String.join(", ", costs)));
        lore.add(line(plugin, "gui.line.status", "value", "VALID"));
        inv.setItem(SLOT_INFO, item(Material.PAPER, plugin.messages().item("gui.info"), lore));
        inv.setItem(SLOT_CONFIRM, item(Material.LIME_CONCRETE, plugin.messages().item("gui.confirm"),
                List.of(plugin.messages().item("gui.confirm-lore"))));
        inv.setItem(SLOT_CANCEL, item(Material.RED_CONCRETE, plugin.messages().item("gui.cancel"),
                List.of(plugin.messages().item("gui.cancel-lore"))));
        p.openInventory(inv);
    }

    private static String line(SchemFoundryPlugin plugin, String key, Object... kv) {
        return plugin.messages().item(key, kv);
    }

    static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        dev.aponder.schemfoundry.item.BlueprintItems.setName(meta, name);
        dev.aponder.schemfoundry.item.BlueprintItems.setLore(meta, lore);
        it.setItemMeta(meta);
        return it;
    }

    /** Legacy-string title: available on Spigot and Paper. */
    @SuppressWarnings("deprecation")
    static Inventory createInventory(InventoryHolder holder, int size, String title) {
        return Bukkit.createInventory(holder, size, title);
    }
}
