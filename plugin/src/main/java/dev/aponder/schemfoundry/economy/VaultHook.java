package dev.aponder.schemfoundry.economy;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

/** Isolated Vault access; only loaded when Vault is installed. */
final class VaultHook {
    private final Economy economy;

    private VaultHook(Economy economy) {
        this.economy = economy;
    }

    static VaultHook create() {
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        return rsp == null ? null : new VaultHook(rsp.getProvider());
    }

    boolean has(OfflinePlayer p, double amount) {
        return economy.has(p, amount);
    }

    boolean withdraw(OfflinePlayer p, double amount) {
        return economy.withdrawPlayer(p, amount).transactionSuccess();
    }

    boolean deposit(OfflinePlayer p, double amount) {
        return economy.depositPlayer(p, amount).transactionSuccess();
    }
}
