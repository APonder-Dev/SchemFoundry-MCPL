package dev.aponder.schemfoundry.preview;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Player controls. Vanilla interactions are only intercepted for blueprint items. */
public final class PreviewListener implements Listener {
    private final SchemFoundryPlugin plugin;

    public PreviewListener(SchemFoundryPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        ItemStack hand = e.getPlayer().getInventory().getItemInMainHand();
        if (!plugin.items().isBlueprint(hand)) {
            return;
        }
        e.setCancelled(true);
        Player p = e.getPlayer();
        Action a = e.getAction();
        boolean left = a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK;
        boolean right = a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK;
        SessionManager sessions = plugin.sessions();
        Optional<PreviewSession> session = sessions.get(p.getUniqueId());
        if (session.isEmpty() || !sessions.isHolding(p, session.get())) {
            if (right) {
                sessions.begin(p, hand);
            }
            return;
        }
        PreviewSession s = session.get();
        sessions.touch(s);
        if (left && p.isSneaking()) {
            sessions.end(s, "CANCELLED", true);
        } else if (left) {
            plugin.controls().rotate(p, s);
        } else if (right && p.isSneaking()) {
            plugin.controls().cycleMode(p, s);
        } else if (right) {
            plugin.controls().confirm(p, s);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (plugin.items().isBlueprint(e.getPlayer().getInventory().getItemInMainHand())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (plugin.items().isBlueprint(e.getItemInHand())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlaced(BlockPlaceEvent e) {
        var b = e.getBlock();
        plugin.sessions().worldChanged(b.getWorld(), b.getX(), b.getY(), b.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBroken(BlockBreakEvent e) {
        var b = e.getBlock();
        plugin.sessions().worldChanged(b.getWorld(), b.getX(), b.getY(), b.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(org.bukkit.event.entity.EntityExplodeEvent e) {
        e.blockList().forEach(b -> plugin.sessions().worldChanged(b.getWorld(), b.getX(), b.getY(), b.getZ()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(org.bukkit.event.block.BlockExplodeEvent e) {
        e.blockList().forEach(b -> plugin.sessions().worldChanged(b.getWorld(), b.getX(), b.getY(), b.getZ()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(org.bukkit.event.block.BlockPistonExtendEvent e) {
        e.getBlocks().forEach(b -> plugin.sessions().worldChanged(b.getWorld(), b.getX(), b.getY(), b.getZ()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(org.bukkit.event.block.BlockPistonRetractEvent e) {
        e.getBlocks().forEach(b -> plugin.sessions().worldChanged(b.getWorld(), b.getX(), b.getY(), b.getZ()));
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        if (!plugin.settings().blockCrafting) {
            return;
        }
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (plugin.items().isBlueprint(it)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.sessions().get(e.getPlayer().getUniqueId()).ifPresent(s -> plugin.sessions().end(s, "QUIT", false));
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        plugin.sessions().end(e.getPlayer().getUniqueId(), "WORLD_CHANGE");
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getTo() == null || e.getFrom().getWorld() != e.getTo().getWorld()
                || e.getFrom().distanceSquared(e.getTo()) > 64 * 64) {
            plugin.sessions().get(e.getPlayer().getUniqueId()).ifPresent(s -> {
                if (s.ghost != null) {
                    s.ghost.clear();
                    s.ghost = null;
                }
                if (e.getTo() != null && e.getFrom().getWorld() != e.getTo().getWorld()) {
                    plugin.sessions().end(s, "WORLD_CHANGE", true);
                }
            });
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> plugin.deliverPending(e.getPlayer(), false), 40L);
        if (e.getPlayer().hasPermission("schemfoundry.admin")) {
            long open = plugin.journal().all().stream()
                    .filter(r -> r.state == dev.aponder.schemfoundry.api.model.DeploymentState.RECOVERY_REQUIRED).count();
            if (open > 0) {
                plugin.getServer().getScheduler().runTaskLater(plugin,
                        () -> plugin.messages().send(e.getPlayer(), "admin.recovery-pending", "count", open), 60L);
            }
        }
    }

    static List<String> modes() {
        List<String> out = new ArrayList<>();
        for (PlacementMode m : PlacementMode.values()) {
            out.add(m.key());
        }
        return out;
    }
}
