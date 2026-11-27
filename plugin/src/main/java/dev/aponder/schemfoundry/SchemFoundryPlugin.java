package dev.aponder.schemfoundry;

import dev.aponder.schemfoundry.api.SchemFoundryApi;
import dev.aponder.schemfoundry.command.SchemFoundryCommand;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.config.BlueprintRegistry;
import dev.aponder.schemfoundry.config.Messages;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.deployment.DeploymentJournal;
import dev.aponder.schemfoundry.deployment.DeploymentService;
import dev.aponder.schemfoundry.deployment.RecoveryService;
import dev.aponder.schemfoundry.deployment.RegionLocks;
import dev.aponder.schemfoundry.economy.CostService;
import dev.aponder.schemfoundry.gui.GuiListener;
import dev.aponder.schemfoundry.item.BlueprintItems;
import dev.aponder.schemfoundry.item.IssuanceLedger;
import dev.aponder.schemfoundry.item.PendingDeliveries;
import dev.aponder.schemfoundry.item.SecretStore;
import dev.aponder.schemfoundry.preview.PlacementControls;
import dev.aponder.schemfoundry.preview.PreviewListener;
import dev.aponder.schemfoundry.preview.SessionManager;
import dev.aponder.schemfoundry.protection.ProtectionLoader;
import dev.aponder.schemfoundry.protection.ProtectionService;
import dev.aponder.schemfoundry.schematic.ExampleSchematics;
import dev.aponder.schemfoundry.schematic.SchematicService;
import dev.aponder.schemfoundry.service.ApiImpl;
import dev.aponder.schemfoundry.util.AuditLog;
import dev.aponder.schemfoundry.validation.PlacementValidator;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/** SchemFoundry entry point and service container. */
public final class SchemFoundryPlugin extends JavaPlugin {
    private Settings settings;
    private Messages messages;
    private AuditLog audit;
    private BlueprintRegistry registry;
    private SchematicService schematics;
    private BlueprintItems items;
    private IssuanceLedger ledger;
    private PendingDeliveries pending;
    private CostService costs;
    private ProtectionService protection;
    private RegionLocks locks;
    private PlacementValidator validator;
    private DeploymentJournal journal;
    private DeploymentService deployments;
    private RecoveryService recovery;
    private SessionManager sessions;
    private PlacementControls controls;
    private ExecutorService validationWorkers;
    private boolean ready;

    @Override
    public void onEnable() {
        long started = System.currentTimeMillis();
        String faweProblem = faweProblem();
        if (faweProblem != null) {
            getLogger().severe("FastAsyncWorldEdit is installed but not working on this server (" + faweProblem
                    + "). SchemFoundry needs a FAWE build that supports " + Bukkit.getName() + " " + Bukkit.getBukkitVersion()
                    + "; disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            saveDefaultConfig();
            saveIfMissing("blueprints.yml");
            saveIfMissing("protection.yml");
            settings = new Settings(getConfig(), getLogger());
            messages = new Messages(this);
            Path data = dataPath();
            Files.createDirectories(data.resolve("data"));
            Files.createDirectories(data.resolve("deployments"));
            Files.createDirectories(data.resolve("recovery"));
            Path schemDir = data.resolve("schematics");
            Files.createDirectories(schemDir);
            audit = new AuditLog(data.resolve("data").resolve("audit.log"), getLogger());

            schematics = new SchematicService(schemDir, settings, getLogger());
            ExampleSchematics.writeIfAbsent(schemDir, getLogger());
            registry = new BlueprintRegistry(new File(getDataFolder(), "blueprints.yml"), getLogger());
            registry.load(settings);

            items = new BlueprintItems("schemfoundry", SecretStore.loadOrCreate(data.resolve("data").resolve("secret.key")));
            ledger = new IssuanceLedger(data.resolve("data").resolve("issuance-ledger.json"));
            ledger.load();
            pending = new PendingDeliveries(data.resolve("data").resolve("pending-deliveries.json"));
            pending.load();
            costs = new CostService(getLogger(), pending);
            costs.hook();

            locks = new RegionLocks();
            protection = new ProtectionService(settings, getLogger(), audit);
            ProtectionLoader.load(protection, YamlConfiguration.loadConfiguration(
                    new File(getDataFolder(), "protection.yml")).getConfigurationSection("providers"), getLogger());
            if (!settings.protectionEnabled) {
                getLogger().warning("protection.enabled is false: land protection plugins are NOT consulted.");
            }

            AtomicInteger n = new AtomicInteger();
            int threads = settings.validationThreads;
            validationWorkers = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(256), r -> {
                Thread t = new Thread(r, "SchemFoundry-Validate-" + n.incrementAndGet());
                t.setDaemon(true);
                return t;
            });
            validator = new PlacementValidator(this, validationWorkers, protection, locks, settings);
            journal = new DeploymentJournal(data.resolve("deployments"), getLogger());
            journal.load();
            deployments = new DeploymentService(this, settings.maxConcurrentDeployments);
            recovery = new RecoveryService(this);
            List<String> recovered = recovery.reconcileOnStartup();
            recovered.forEach(line -> getLogger().info("Recovery: " + line));

            sessions = new SessionManager(this);
            controls = new PlacementControls(this);
            sessions.start();
            getServer().getPluginManager().registerEvents(new PreviewListener(this), this);
            getServer().getPluginManager().registerEvents(new GuiListener(this), this);

            SchemFoundryCommand command = new SchemFoundryCommand(this);
            PluginCommand pc = getCommand("schemfoundry");
            if (pc != null) {
                pc.setExecutor(command);
                pc.setTabCompleter(command);
            }
            getServer().getServicesManager().register(SchemFoundryApi.class, new ApiImpl(this), this,
                    ServicePriority.Normal);
            hookPlaceholderApi();
            ready = true;
            getLogger().info("SchemFoundry " + getDescription().getVersion() + " enabled on " + Bukkit.getVersion()
                    + " with " + registry.all().size() + " blueprints, " + protection.providers().size()
                    + " protection providers, FAWE " + fawe() + " (" + (System.currentTimeMillis() - started) + " ms)");
        } catch (IOException | RuntimeException e) {
            getLogger().log(Level.SEVERE, "SchemFoundry failed to start; disabling to protect world data", e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (sessions != null) {
            sessions.stop();
        }
        if (deployments != null) {
            deployments.shutdown();
        }
        if (validationWorkers != null) {
            validationWorkers.shutdownNow();
        }
        if (schematics != null) {
            schematics.closeAll();
        }
        if (ledger != null) {
            try {
                ledger.close();
            } catch (IOException e) {
                getLogger().warning("Could not compact the blueprint ledger: " + e.getMessage());
            }
        }
        getServer().getServicesManager().unregisterAll(this);
    }

    /** Kept in its own method so the expansion class is only loaded when PlaceholderAPI is installed. */
    private void hookPlaceholderApi() {
        var papi = getServer().getPluginManager().getPlugin("PlaceholderAPI");
        if (papi == null || !papi.isEnabled()) {
            return;
        }
        try {
            if (new dev.aponder.schemfoundry.integration.PlaceholderHook(this).register()) {
                getLogger().info("Registered PlaceholderAPI expansion %schemfoundry_...%");
            }
        } catch (LinkageError e) {
            getLogger().warning("PlaceholderAPI is installed but its API is incompatible: " + e);
        }
    }

    /** @return null if FAWE's block registry works, otherwise a short description of the failure */
    private static String faweProblem() {
        try {
            com.sk89q.worldedit.world.block.BlockState air = com.sk89q.worldedit.world.block.BlockTypes.AIR.getDefaultState();
            return air == null ? "block registry is empty" : null;
        } catch (Throwable t) {
            Throwable root = t;
            while (root.getCause() != null) {
                root = root.getCause();
            }
            return root.getClass().getSimpleName() + ": " + root.getMessage();
        }
    }

    private static String fawe() {
        var p = Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit");
        return p == null ? "missing" : p.getDescription().getVersion();
    }

    private void saveIfMissing(String name) {
        if (!new File(getDataFolder(), name).exists()) {
            saveResource(name, false);
        }
    }

    /** Reloads configuration files. Running deployments keep the settings they started with. */
    public List<String> reload() {
        reloadConfig();
        settings = new Settings(getConfig(), getLogger());
        messages = new Messages(this);
        schematics.updateSettings(settings);
        protection.updateSettings(settings);
        validator.updateSettings(settings);
        return registry.load(settings);
    }

    public boolean isReady() {
        return ready;
    }

    public Path dataPath() {
        return getDataFolder().toPath();
    }

    public Settings settings() { return settings; }

    public Messages messages() { return messages; }

    public AuditLog audit() { return audit; }

    public BlueprintRegistry registry() { return registry; }

    public SchematicService schematics() { return schematics; }

    public BlueprintItems items() { return items; }

    public IssuanceLedger ledger() { return ledger; }

    public PendingDeliveries pending() { return pending; }

    public CostService costs() { return costs; }

    public ProtectionService protection() { return protection; }

    public RegionLocks locks() { return locks; }

    public PlacementValidator validator() { return validator; }

    public DeploymentJournal journal() { return journal; }

    public DeploymentService deployments() { return deployments; }

    public RecoveryService recovery() { return recovery; }

    public SessionManager sessions() { return sessions; }

    public PlacementControls controls() { return controls; }

    public ExecutorService validationWorkers() { return validationWorkers; }

    public String usesLine(IssuanceLedger.TokenRecord r) {
        if (r == null || r.maxUses == 1) {
            return null;
        }
        if (r.maxUses == 0) {
            return messages.raw("item.lore-reusable");
        }
        return messages.raw("item.lore-uses").replace("<remaining>", String.valueOf(r.remaining()))
                .replace("<max>", String.valueOf(r.maxUses));
    }

    /** Creates a new server-side issuance record and returns its token. */
    public UUID issueToken(BlueprintDefinition def, UUID owner, UUID issuedTo, long issuedAt) throws IOException {
        UUID token = UUID.randomUUID();
        ledger.issue(token, def.id, owner, issuedTo, issuedAt, def.uses);
        return token;
    }

    /**
     * Issues {@code amount} blueprint items. When {@code target} is given they are added to the inventory and
     * anything that does not fit is queued (never dropped or deleted).
     *
     * @return the created items (for API callers when target is null)
     */
    public List<ItemStack> issue(BlueprintDefinition def, int amount, UUID owner, Player target) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < amount; i++) {
            long now = System.currentTimeMillis();
            UUID token;
            try {
                token = issueToken(def, owner, target == null ? null : target.getUniqueId(), now);
            } catch (IOException e) {
                throw new IllegalStateException("Could not record issuance: " + e.getMessage(), e);
            }
            ItemStack item = items.create(def, token, owner, now, usesLine(ledger.get(token)));
            if (target == null) {
                out.add(item);
                continue;
            }
            Map<Integer, ItemStack> left = target.getInventory().addItem(item);
            if (!left.isEmpty()) {
                PendingDeliveries.Entry e = new PendingDeliveries.Entry();
                e.type = "BLUEPRINT";
                e.blueprintId = def.id;
                e.token = token.toString();
                e.owner = owner == null ? null : owner.toString();
                e.issuedAt = now;
                e.reason = "inventory full";
                try {
                    pending.add(target.getUniqueId(), e);
                } catch (IOException ex) {
                    throw new IllegalStateException("Could not queue undeliverable blueprint: " + ex.getMessage(), ex);
                }
            }
            out.add(item);
        }
        return out;
    }

    /** Delivers queued blueprints and refunds that fit into the player's inventory. */
    public int deliverPending(Player p, boolean explicit) {
        List<PendingDeliveries.Entry> queue = pending.peek(p.getUniqueId());
        if (queue.isEmpty()) {
            if (explicit) {
                messages.send(p, "claim.none");
            }
            return 0;
        }
        List<PendingDeliveries.Entry> remaining = new ArrayList<>();
        int delivered = 0;
        for (PendingDeliveries.Entry e : queue) {
            boolean ok = false;
            if ("BLUEPRINT".equals(e.type)) {
                var def = registry.get(e.blueprintId);
                UUID token = UUID.fromString(e.token);
                IssuanceLedger.TokenRecord tr = ledger.get(token);
                if (def.isPresent() && tr != null && p.getInventory().firstEmpty() >= 0) {
                    p.getInventory().addItem(items.create(def.get(), token,
                            e.owner == null ? null : UUID.fromString(e.owner), e.issuedAt, usesLine(tr)));
                    ok = true;
                }
            } else if ("REFUND".equals(e.type)) {
                ok = costs.applyQueued(p, e);
            }
            if (ok) {
                delivered++;
            } else {
                remaining.add(e);
            }
        }
        try {
            pending.set(p.getUniqueId(), remaining);
        } catch (IOException ex) {
            getLogger().severe("Could not update pending deliveries for " + p.getName() + ": " + ex.getMessage());
        }
        if (delivered > 0 || explicit) {
            messages.send(p, "claim.delivered", "count", delivered, "remaining", remaining.size());
        }
        return delivered;
    }

    public void notifyAdmins(String key, Object... kv) {
        getLogger().warning(messages.plain(key, kv));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("schemfoundry.admin")) {
                messages.send(p, key, kv);
            }
        }
    }

    public static String lower(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }
}
