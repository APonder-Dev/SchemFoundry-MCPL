package dev.aponder.schemfoundry.protection;

import dev.aponder.schemfoundry.protection.kingdomsx.KingdomsXProvider;
import dev.aponder.schemfoundry.protection.worldguard.WorldGuardProvider;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;

/**
 * Detects installed protection plugins and registers adapters. Adapter classes are only loaded after
 * the dependency is confirmed present, so a missing plugin never causes class-loading errors.
 */
public final class ProtectionLoader {
    private ProtectionLoader() {
    }

    public static void load(ProtectionService service, ConfigurationSection cfg, Logger log) {
        tryLoad(service, cfg, log, "worldguard", "WorldGuard", "com.sk89q.worldguard.WorldGuard",
                () -> new WorldGuardProvider(section(cfg, "worldguard")));
        Plugin factions = Bukkit.getPluginManager().getPlugin("Factions");
        if (factions == null) {
            factions = Bukkit.getPluginManager().getPlugin("FactionsUUID");
        }
        if (factions != null && factions.isEnabled() && enabled(cfg, "factionsuuid")) {
            if (classPresent("dev.kitteh.factions.Board")) {
                // Compiled separately for Java 25 (FactionsUUID 4.x bytecode level); loaded reflectively.
                register(service, log, "factionsuuid", () -> reflect(
                        "dev.aponder.schemfoundry.protection.factionsuuid.FactionsUuidProvider", section(cfg, "factionsuuid")));
            } else {
                String why = "installed Factions " + factions.getDescription().getVersion()
                        + " does not expose the FactionsUUID 4.x API (dev.kitteh.factions)";
                log.warning("Factions adapter unavailable: " + why + ". Placements in this server will be denied.");
                service.register(new FailClosedProvider("factionsuuid", why));
            }
        }
        tryLoad(service, cfg, log, "kingdomsx", "Kingdoms", "org.kingdoms.constants.land.Land",
                () -> new KingdomsXProvider(section(cfg, "kingdomsx")));
        tryLoad(service, cfg, log, "griefprevention", "GriefPrevention", "me.ryanhamshire.GriefPrevention.GriefPrevention",
                () -> new dev.aponder.schemfoundry.protection.griefprevention.GriefPreventionProvider(section(cfg, "griefprevention")));
        tryLoad(service, cfg, log, "lands", "Lands", "me.angeschossen.lands.api.LandsIntegration",
                () -> new dev.aponder.schemfoundry.protection.lands.LandsProvider(section(cfg, "lands")));
        tryLoad(service, cfg, log, "towny", "Towny", "com.palmergames.bukkit.towny.utils.PlayerCacheUtil",
                () -> new dev.aponder.schemfoundry.protection.towny.TownyProvider(section(cfg, "towny")));
        tryLoad(service, cfg, log, "residence", "Residence", "com.bekvon.bukkit.residence.Residence",
                () -> new dev.aponder.schemfoundry.protection.residence.ResidenceProvider(section(cfg, "residence")));
        tryLoad(service, cfg, log, "bentobox", "BentoBox", "world.bentobox.bentobox.BentoBox",
                () -> new dev.aponder.schemfoundry.protection.bentobox.BentoBoxProvider(section(cfg, "bentobox")));
        tryLoad(service, cfg, log, "griefdefender", "GriefDefender", "com.griefdefender.api.GriefDefender",
                () -> new dev.aponder.schemfoundry.protection.griefdefender.GriefDefenderProvider(section(cfg, "griefdefender")));
    }

    private static void tryLoad(ProtectionService service, ConfigurationSection cfg, Logger log, String id,
                                String pluginName, String probeClass,
                                Supplier<dev.aponder.schemfoundry.api.protection.ProtectionProvider> factory) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(pluginName);
        if (plugin == null || !plugin.isEnabled()) {
            return;
        }
        if (!enabled(cfg, id)) {
            log.warning(pluginName + " is installed but its SchemFoundry adapter is disabled in protection.yml;"
                    + " its land protection is NOT checked.");
            return;
        }
        if (!classPresent(probeClass)) {
            String why = pluginName + " " + plugin.getDescription().getVersion() + " has an unsupported API";
            log.warning(why + "; placements will be denied.");
            service.register(new FailClosedProvider(id, why));
            return;
        }
        register(service, log, id, factory);
    }

    private static void register(ProtectionService service, Logger log, String id,
                                 Supplier<dev.aponder.schemfoundry.api.protection.ProtectionProvider> factory) {
        try {
            service.register(factory.get());
        } catch (Throwable t) {
            log.warning("Could not initialise the " + id + " adapter (" + t + "); placements will be denied.");
            service.register(new FailClosedProvider(id, "adapter failed to initialise"));
        }
    }

    private static dev.aponder.schemfoundry.api.protection.ProtectionProvider reflect(String cls,
                                                                                     ConfigurationSection cfg) {
        try {
            return (dev.aponder.schemfoundry.api.protection.ProtectionProvider) Class.forName(cls)
                    .getConstructor(ConfigurationSection.class).newInstance(cfg);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create " + cls, e);
        }
    }

    private static boolean enabled(ConfigurationSection cfg, String id) {
        return cfg == null || cfg.getBoolean(id + ".enabled", true);
    }

    private static ConfigurationSection section(ConfigurationSection cfg, String id) {
        ConfigurationSection s = cfg == null ? null : cfg.getConfigurationSection(id);
        return s != null ? s : new org.bukkit.configuration.MemoryConfiguration();
    }

    private static boolean classPresent(String name) {
        try {
            Class.forName(name, false, ProtectionLoader.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
