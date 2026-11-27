package dev.aponder.schemfoundry.economy;

import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.item.PendingDeliveries;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Optional per-blueprint costs (Vault money, XP levels, items). Costs are never taken during preview;
 * they are charged when a deployment starts and refunded if it is cancelled or rolled back. Economy
 * plugins are not transactional with world edits: the charge is recorded in the deployment journal and
 * reconciled on failure and after restarts. Main thread only.
 */
public final class CostService {
    private final Logger log;
    private final PendingDeliveries pending;
    private VaultHook vault;

    public CostService(Logger log, PendingDeliveries pending) {
        this.log = log;
        this.pending = pending;
    }

    public void hook() {
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            try {
                vault = VaultHook.create();
            } catch (LinkageError e) {
                log.warning("Vault is installed but its economy API is unavailable: " + e);
            }
            if (vault != null) {
                log.info("Hooked into Vault economy.");
            }
        }
    }

    public boolean hasEconomy() {
        return vault != null;
    }

    /** @return a description of what is missing, or empty if the player can pay */
    public Optional<String> missing(Player p, BlueprintDefinition def) {
        if (def.costMoney > 0) {
            if (vault == null) {
                return Optional.of("money costs are configured but no Vault economy is available");
            }
            if (!vault.has(p, def.costMoney)) {
                return Optional.of(String.format(Locale.ROOT, "%.2f money", def.costMoney));
            }
        }
        if (def.costXpLevels > 0 && p.getLevel() < def.costXpLevels) {
            return Optional.of(def.costXpLevels + " XP levels");
        }
        for (Map.Entry<Material, Integer> e : def.costItems.entrySet()) {
            if (!p.getInventory().containsAtLeast(new ItemStack(e.getKey()), e.getValue())) {
                return Optional.of(e.getValue() + "x " + e.getKey().name().toLowerCase(Locale.ROOT));
            }
        }
        return Optional.empty();
    }

    /** Takes the cost. Partially taken costs are refunded before an exception is thrown. */
    public Charge charge(Player p, BlueprintDefinition def) {
        if (!def.hasCost()) {
            return Charge.NONE;
        }
        Optional<String> miss = missing(p, def);
        if (miss.isPresent()) {
            throw new IllegalStateException("Missing cost: " + miss.get());
        }
        double money = 0;
        if (def.costMoney > 0) {
            if (!vault.withdraw(p, def.costMoney)) {
                throw new IllegalStateException("The economy refused the payment");
            }
            money = def.costMoney;
        }
        int xp = 0;
        if (def.costXpLevels > 0) {
            p.setLevel(p.getLevel() - def.costXpLevels);
            xp = def.costXpLevels;
        }
        Map<String, Integer> items = new HashMap<>();
        for (Map.Entry<Material, Integer> e : def.costItems.entrySet()) {
            Map<Integer, ItemStack> left = p.getInventory().removeItem(new ItemStack(e.getKey(), e.getValue()));
            int notRemoved = left.values().stream().mapToInt(ItemStack::getAmount).sum();
            items.put(e.getKey().name(), e.getValue() - notRemoved);
            if (notRemoved > 0) {
                Charge partial = new Charge(money, xp, items);
                refund(p.getUniqueId(), partial, "partial charge");
                throw new IllegalStateException("Inventory changed while charging");
            }
        }
        return new Charge(money, xp, items);
    }

    public void refund(UUID playerId, Charge charge, String reason) {
        if (charge == null || charge.isEmpty()) {
            return;
        }
        OfflinePlayer off = Bukkit.getOfflinePlayer(playerId);
        Player online = off.getPlayer();
        PendingDeliveries.Entry queued = new PendingDeliveries.Entry();
        queued.type = "REFUND";
        queued.reason = reason;
        if (charge.money() > 0) {
            if (vault == null || !vault.deposit(off, charge.money())) {
                queued.money = charge.money();
            }
        }
        if (online != null) {
            online.setLevel(online.getLevel() + charge.xpLevels());
            if (charge.items() != null) {
                charge.items().forEach((name, amount) -> {
                    Material m = Material.matchMaterial(name);
                    if (m != null && amount > 0) {
                        Map<Integer, ItemStack> left = online.getInventory().addItem(new ItemStack(m, amount));
                        left.values().forEach(it -> queued.items.merge(name, it.getAmount(), Integer::sum));
                    }
                });
            }
        } else {
            queued.xpLevels = charge.xpLevels();
            if (charge.items() != null) {
                queued.items.putAll(charge.items());
            }
        }
        if (queued.money > 0 || queued.xpLevels > 0 || !queued.items.isEmpty()) {
            try {
                pending.add(playerId, queued);
            } catch (IOException e) {
                log.severe("Could not queue refund for " + playerId + " (" + reason + "): " + e.getMessage());
            }
        }
    }

    /** Applies a queued REFUND entry to an online player. */
    public boolean applyQueued(Player p, PendingDeliveries.Entry e) {
        if (e.money > 0) {
            if (vault == null || !vault.deposit(p, e.money)) {
                return false;
            }
        }
        p.setLevel(p.getLevel() + e.xpLevels);
        e.items.forEach((name, amount) -> {
            Material m = Material.matchMaterial(name);
            if (m != null) {
                p.getInventory().addItem(new ItemStack(m, amount)).values()
                        .forEach(it -> p.getWorld().dropItemNaturally(p.getLocation(), it));
            }
        });
        return true;
    }
}
