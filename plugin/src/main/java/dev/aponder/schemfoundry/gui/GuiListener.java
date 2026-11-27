package dev.aponder.schemfoundry.gui;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.preview.PreviewSession;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** All clicks in SchemFoundry GUIs are cancelled; only the confirm/cancel buttons act. */
public final class GuiListener implements Listener {
    private final SchemFoundryPlugin plugin;

    public GuiListener(SchemFoundryPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof LibraryGui lib) {
            e.setCancelled(true);
            if (e.getWhoClicked() instanceof Player p && e.getClickedInventory() == e.getView().getTopInventory()) {
                library(p, lib, e.getRawSlot());
            }
            return;
        }
        if (!(e.getView().getTopInventory().getHolder() instanceof ConfirmGui gui)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) {
            return;
        }
        int slot = e.getRawSlot();
        if (slot != ConfirmGui.SLOT_CONFIRM && slot != ConfirmGui.SLOT_CANCEL) {
            return;
        }
        Optional<PreviewSession> s = plugin.sessions().get(p.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> {
            p.closeInventory();
            if (s.isEmpty()) {
                return;
            }
            if (slot == ConfirmGui.SLOT_CONFIRM) {
                plugin.controls().deploy(p, s.get(), gui.planId());
            } else {
                s.get().confirming = false;
                plugin.messages().send(p, "confirm.cancelled");
            }
        });
    }

    private void library(Player p, LibraryGui lib, int slot) {
        if (slot == LibraryGui.SLOT_PREV || slot == LibraryGui.SLOT_NEXT) {
            int target = lib.page() + (slot == LibraryGui.SLOT_NEXT ? 1 : -1);
            Bukkit.getScheduler().runTask(plugin, () -> LibraryGui.open(plugin, p, target));
            return;
        }
        if (slot == LibraryGui.SLOT_CLOSE) {
            Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
            return;
        }
        String id = lib.idAt(slot);
        if (id == null || !p.hasPermission("schemfoundry.admin.give")) {
            return;
        }
        plugin.registry().get(id).ifPresent(def -> Bukkit.getScheduler().runTask(plugin, () -> {
            plugin.issue(def, 1, null, p);
            plugin.audit().record(p.getName(), "GIVE", "player=" + p.getName() + " blueprint=" + id + " amount=1 (library)");
            plugin.messages().send(p, "give.received", "amount", 1, "blueprint", id);
        }));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof ConfirmGui
                || e.getView().getTopInventory().getHolder() instanceof LibraryGui) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof ConfirmGui) {
            plugin.sessions().get(e.getPlayer().getUniqueId()).ifPresent(s -> s.confirming = false);
        }
    }
}
