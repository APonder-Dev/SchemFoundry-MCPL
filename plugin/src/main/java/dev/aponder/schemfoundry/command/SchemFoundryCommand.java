package dev.aponder.schemfoundry.command;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.model.DeploymentView;
import dev.aponder.schemfoundry.api.model.PlacementMode;
import dev.aponder.schemfoundry.config.BlueprintDefinition;
import dev.aponder.schemfoundry.config.Settings;
import dev.aponder.schemfoundry.deployment.DeploymentRecord;
import dev.aponder.schemfoundry.preview.PreviewSession;
import dev.aponder.schemfoundry.schematic.LoadedSchematic;
import dev.aponder.schemfoundry.schematic.SchematicException;
import dev.aponder.schemfoundry.selftest.SelfTest;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/** /schemfoundry (alias /sf). */
public final class SchemFoundryCommand implements TabExecutor {
    private static final List<String> PLAYER_SUBS = List.of("help", "list", "library", "previewmode", "ghoststyle",
            "layer", "mode", "y", "rotate", "lock", "cancel", "confirm", "status", "claim");
    private static final List<String> ADMIN_SUBS = List.of("reload", "register", "unregister", "info", "history",
            "inspect", "rollback", "recover", "purge", "revoke", "selftest", "benchmark", "perf");

    private final SchemFoundryPlugin plugin;

    public SchemFoundryCommand(SchemFoundryPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!plugin.isReady()) {
            sender.sendMessage("SchemFoundry is not ready.");
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        try {
            switch (sub) {
                case "help" -> help(sender, label);
                case "list" -> list(sender);
                case "give" -> give(sender, args);
                case "claim" -> {
                    if (sender instanceof Player p) {
                        plugin.deliverPending(p, true);
                    }
                }
                case "library" -> {
                    if (!(sender instanceof Player p)) {
                        plugin.messages().send(sender, "command.players-only");
                    } else if (!p.hasPermission("schemfoundry.library")) {
                        plugin.messages().send(p, "no-permission");
                    } else {
                        dev.aponder.schemfoundry.gui.LibraryGui.open(plugin, p, 0);
                    }
                }
                case "admin" -> admin(sender, label, args);
                default -> session(sender, sub, args);
            }
        } catch (RuntimeException e) {
            plugin.messages().send(sender, "command.error", "error", String.valueOf(e.getMessage()));
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Command error", e);
        }
        return true;
    }

    private void help(CommandSender s, String label) {
        plugin.messages().send(s, "help.header");
        for (String line : List.of("help.preview", "help.controls", "help.library", "help.mode", "help.y", "help.rotate",
                "help.lock",
                "help.previewmode", "help.ghoststyle", "help.layer", "help.confirm", "help.cancel", "help.claim")) {
            s.sendMessage(plugin.messages().get(line, "label", label));
        }
        if (s.hasPermission("schemfoundry.admin")) {
            s.sendMessage(plugin.messages().get("help.admin", "label", label));
        }
    }

    private void list(CommandSender s) {
        if (!s.hasPermission("schemfoundry.use")) {
            plugin.messages().send(s, "no-permission");
            return;
        }
        plugin.messages().send(s, "list.header", "count", plugin.registry().all().size());
        for (BlueprintDefinition d : plugin.registry().all()) {
            String modes = d.allowedModes.stream().map(PlacementMode::key).sorted().collect(Collectors.joining(", "));
            s.sendMessage(plugin.messages().get("list.entry", "id", d.id, "schematic", d.schematic, "modes", modes,
                    "state", d.enabled ? "enabled" : "disabled"));
        }
    }

    private void give(CommandSender s, String[] args) {
        if (!s.hasPermission("schemfoundry.admin.give")) {
            plugin.messages().send(s, "no-permission");
            return;
        }
        if (args.length < 3) {
            plugin.messages().send(s, "command.usage", "usage", "/sf give <player> <blueprint> [amount] [owner|-]");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            plugin.messages().send(s, "command.player-offline", "player", args[1]);
            return;
        }
        Optional<BlueprintDefinition> def = plugin.registry().get(args[2]);
        if (def.isEmpty()) {
            plugin.messages().send(s, "command.unknown-blueprint", "blueprint", args[2]);
            return;
        }
        int amount = 1;
        if (args.length > 3) {
            amount = parseInt(args[3], 1);
            if (amount < 1 || amount > 64) {
                plugin.messages().send(s, "command.invalid-number", "value", args[3]);
                return;
            }
        }
        UUID owner = null;
        if (args.length > 4 && !args[4].equals("-")) {
            OfflinePlayer o = Bukkit.getOfflinePlayer(args[4]);
            owner = o.getUniqueId();
        }
        int queuedBefore = plugin.pending().count(target.getUniqueId());
        plugin.issue(def.get(), amount, owner, target);
        int queued = plugin.pending().count(target.getUniqueId()) - queuedBefore;
        plugin.audit().record(s.getName(), "GIVE", "player=" + target.getName() + " blueprint=" + def.get().id
                + " amount=" + amount + (owner == null ? "" : " owner=" + owner));
        plugin.messages().send(s, "give.success", "amount", amount, "blueprint", def.get().id, "player", target.getName());
        plugin.messages().send(target, "give.received", "amount", amount, "blueprint", def.get().id);
        if (queued > 0) {
            plugin.messages().send(target, "give.queued", "count", queued);
            plugin.messages().send(s, "give.queued-admin", "count", queued);
        }
    }

    private void session(CommandSender sender, String sub, String[] args) {
        if (!(sender instanceof Player p)) {
            plugin.messages().send(sender, "command.players-only");
            return;
        }
        if (!PLAYER_SUBS.contains(sub)) {
            plugin.messages().send(p, "command.unknown");
            return;
        }
        Optional<PreviewSession> os = plugin.sessions().get(p.getUniqueId());
        if (os.isEmpty()) {
            plugin.messages().send(p, "preview.none");
            return;
        }
        PreviewSession s = os.get();
        plugin.sessions().touch(s);
        switch (sub) {
            case "cancel" -> plugin.sessions().end(s, "CANCELLED", true);
            case "rotate" -> plugin.controls().rotate(p, s);
            case "lock" -> plugin.controls().toggleLock(p, s);
            case "confirm" -> {
                if (args.length > 1 && s.currentPlan().isPresent()) {
                    plugin.controls().deploy(p, s, s.currentPlan().get().id());
                } else {
                    plugin.controls().confirm(p, s);
                }
            }
            case "mode" -> {
                if (args.length < 2) {
                    plugin.messages().send(p, "command.usage", "usage", "/sf mode <surface|customy|bedrock>");
                    return;
                }
                try {
                    plugin.controls().setMode(p, s, PlacementMode.parse(args[1]));
                } catch (IllegalArgumentException e) {
                    plugin.messages().send(p, "command.usage", "usage", "/sf mode <surface|customy|bedrock>");
                }
            }
            case "y" -> {
                if (args.length < 2) {
                    plugin.messages().send(p, "command.usage", "usage", "/sf y <y|+n|~n|~-n>");
                    return;
                }
                plugin.controls().setY(p, s, args[1]);
            }
            case "previewmode" -> {
                Settings.PreviewMode m = args.length < 2 ? null : Settings.parseEnum(Settings.PreviewMode.class, args[1], null);
                if (m == null) {
                    plugin.messages().send(p, "command.usage", "usage", "/sf previewmode <wireframe|ghost>");
                    return;
                }
                plugin.controls().setPreviewMode(p, s, m);
            }
            case "ghoststyle" -> {
                Settings.GhostStyle g = args.length < 2 ? null : Settings.parseEnum(Settings.GhostStyle.class, args[1], null);
                if (g == null) {
                    plugin.messages().send(p, "command.usage", "usage", "/sf ghoststyle <accurate|simplified|layer|cutaway>");
                    return;
                }
                plugin.controls().setGhostStyle(p, s, g);
            }
            case "layer" -> {
                if (args.length < 2) {
                    plugin.messages().send(p, "command.usage", "usage", "/sf layer <n|up|down>");
                    return;
                }
                plugin.controls().setLayer(p, s, args[1]);
            }
            case "status" -> status(p, s);
            default -> plugin.messages().send(p, "command.unknown");
        }
    }

    private void status(Player p, PreviewSession s) {
        var b = s.bounds();
        plugin.messages().send(p, "status.detail", "blueprint", s.def.id, "mode", s.mode.key(), "rotation",
                s.rotation.degrees(), "x", s.anchor().x(), "y", s.anchor().y(), "z", s.anchor().z(), "size",
                b.sizeX() + "x" + b.sizeY() + "x" + b.sizeZ(), "locked", s.locked);
        s.currentPlan().ifPresentOrElse(plan -> {
            if (plan.report().valid()) {
                plugin.messages().send(p, "status.detail-valid", "excavate", plan.report().excavations(), "place",
                        plan.report().placements());
            } else {
                plan.report().issues().forEach(i -> plugin.messages().send(p, "status.detail-issue", "code", i.code(),
                        "message", i.message()));
            }
        }, () -> plugin.messages().send(p, "status.pending"));
    }

    private void admin(CommandSender s, String label, String[] args) {
        if (!s.hasPermission("schemfoundry.admin")) {
            plugin.messages().send(s, "no-permission");
            return;
        }
        String sub = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                if (perm(s, "schemfoundry.admin.reload")) {
                    List<String> errors = plugin.reload();
                    plugin.audit().record(s.getName(), "RELOAD", errors.size() + " errors");
                    plugin.messages().send(s, "admin.reloaded", "count", plugin.registry().all().size(), "errors",
                            errors.size());
                    errors.forEach(e -> plugin.messages().send(s, "admin.reload-error", "error", e));
                }
            }
            case "register" -> {
                if (!perm(s, "schemfoundry.admin.register")) {
                    return;
                }
                if (args.length < 4) {
                    plugin.messages().send(s, "command.usage", "usage", "/sf admin register <id> <file.schem>");
                    return;
                }
                register(s, args[2].toLowerCase(Locale.ROOT), args[3]);
            }
            case "unregister" -> {
                if (!perm(s, "schemfoundry.admin.register") || args.length < 3) {
                    return;
                }
                try {
                    boolean ok = plugin.registry().unregister(args[2], plugin.settings());
                    plugin.audit().record(s.getName(), "UNREGISTER", args[2] + " ok=" + ok);
                    plugin.messages().send(s, ok ? "admin.unregistered" : "command.unknown-blueprint", "blueprint", args[2]);
                } catch (IOException e) {
                    plugin.messages().send(s, "command.error", "error", e.getMessage());
                }
            }
            case "info" -> info(s, args);
            case "history" -> {
                if (perm(s, "schemfoundry.admin.history")) {
                    history(s, args.length > 2 ? parseInt(args[2], 1) : 1);
                }
            }
            case "inspect" -> {
                if (perm(s, "schemfoundry.admin.history") && args.length > 2) {
                    inspect(s, args[2]);
                }
            }
            case "rollback", "recover" -> rollback(s, sub, args);
            case "purge" -> {
                if (perm(s, "schemfoundry.admin.recover")) {
                    int n = plugin.recovery().purgeExpired();
                    plugin.audit().record(s.getName(), "PURGE", n + " snapshots");
                    plugin.messages().send(s, "admin.purged", "count", n);
                }
            }
            case "revoke" -> {
                if (!perm(s, "schemfoundry.admin.give") || args.length < 3) {
                    return;
                }
                try {
                    UUID token = UUID.fromString(args[2]);
                    plugin.ledger().revoke(token);
                    plugin.audit().record(s.getName(), "REVOKE", "token=" + token);
                    plugin.messages().send(s, "admin.revoked", "token", token);
                } catch (IllegalArgumentException | IOException e) {
                    plugin.messages().send(s, "command.error", "error", e.getMessage());
                }
            }
            case "selftest" -> {
                // The console (server owner) may always run it; players need the explicit, default-false node.
                if (!(s instanceof ConsoleCommandSender) && !perm(s, "schemfoundry.admin.selftest")) {
                    return;
                }
                if (!plugin.settings().selftestEnabled) {
                    plugin.messages().send(s, "selftest.disabled");
                    return;
                }
                if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
                    plugin.messages().send(s, "selftest.warning", "label", label);
                    return;
                }
                World w = args.length > 3 ? Bukkit.getWorld(args[3]) : Bukkit.getWorlds().get(0);
                if (w == null) {
                    plugin.messages().send(s, "command.error", "error", "unknown world");
                    return;
                }
                plugin.audit().record(s.getName(), "SELFTEST", "world=" + w.getName());
                new SelfTest(plugin, s, w).start();
            }
            case "perf" -> {
                long main = dev.aponder.schemfoundry.validation.PlacementValidator.MAIN_THREAD_NANOS.get();
                String report = dev.aponder.schemfoundry.util.PerfStats.report(main, plugin.sessions().all().size());
                plugin.messages().send(s, "admin.perf", "report", report);
                if (args.length > 2 && args[2].equalsIgnoreCase("reset")) {
                    dev.aponder.schemfoundry.util.PerfStats.reset(main);
                }
            }
            case "benchmark" -> {
                if (!(s instanceof ConsoleCommandSender) && !perm(s, "schemfoundry.admin.selftest")) {
                    return;
                }
                if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
                    plugin.messages().send(s, "selftest.benchmark-warning", "label", label);
                    return;
                }
                World w = args.length > 3 ? Bukkit.getWorld(args[3]) : Bukkit.getWorlds().get(0);
                if (w == null) {
                    plugin.messages().send(s, "command.error", "error", "unknown world");
                    return;
                }
                plugin.audit().record(s.getName(), "BENCHMARK", "world=" + w.getName());
                new dev.aponder.schemfoundry.selftest.Benchmark(plugin, s, w).start();
            }
            default -> {
                for (String a : ADMIN_SUBS) {
                    s.sendMessage(plugin.messages().get("help.admin-entry", "label", label, "sub", a));
                }
            }
        }
    }

    private void register(CommandSender s, String id, String file) {
        if (!BlueprintDefinition.ID.matcher(id).matches()) {
            plugin.messages().send(s, "command.error", "error", "Blueprint ids may only contain a-z, 0-9, _ and -");
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String result;
            try {
                var path = plugin.schematics().resolve(file);
                try (LoadedSchematic ls = plugin.schematics().read(id, path,
                        dev.aponder.schemfoundry.config.AnchorMode.BASE_CENTER, new int[] {0, 0, 0},
                        new dev.aponder.schemfoundry.schematic.SecurityPolicy(plugin.settings().allowCommandBlocks,
                                plugin.settings().allowSpawners, plugin.settings().allowContainerData,
                                plugin.settings().stripSignCommands))) {
                    result = ls.sizeX() + "x" + ls.sizeY() + "x" + ls.sizeZ() + ", " + ls.nonAirBlocks() + " blocks"
                            + (ls.warnings().isEmpty() ? "" : "; " + String.join("; ", ls.warnings()));
                }
                String finalResult = result;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    try {
                        plugin.registry().register(id, file, plugin.settings());
                        plugin.audit().record(s.getName(), "REGISTER", id + " -> " + file);
                        plugin.messages().send(s, "admin.registered", "blueprint", id, "info", finalResult);
                    } catch (IOException | IllegalArgumentException e) {
                        plugin.messages().send(s, "command.error", "error", e.getMessage());
                    }
                });
            } catch (SchematicException e) {
                Bukkit.getScheduler().runTask(plugin, () -> plugin.messages().send(s, "admin.register-rejected",
                        "error", e.getMessage()));
            }
        });
    }

    private void info(CommandSender s, String[] args) {
        if (args.length < 3) {
            plugin.messages().send(s, "command.usage", "usage", "/sf admin info <blueprint>");
            return;
        }
        Optional<BlueprintDefinition> def = plugin.registry().get(args[2]);
        if (def.isEmpty()) {
            plugin.messages().send(s, "command.unknown-blueprint", "blueprint", args[2]);
            return;
        }
        BlueprintDefinition d = def.get();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                LoadedSchematic ls = plugin.schematics().load(d);
                int[] o = ls.origin();
                int[] a = ls.anchor();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    plugin.messages().send(s, "admin.info", "blueprint", d.id, "schematic", d.schematic, "size",
                            ls.sizeX() + "x" + ls.sizeY() + "x" + ls.sizeZ(), "blocks", ls.nonAirBlocks(), "origin",
                            o[0] + "," + o[1] + "," + o[2], "anchor", a[0] + "," + a[1] + "," + a[2] + " (" + d.anchorMode + ")",
                            "hash", ls.hash().substring(0, 16), "uses", d.uses == 0 ? "unlimited" : String.valueOf(d.uses),
                            "modes", d.allowedModes.toString(), "excavation", d.excavation);
                    ls.warnings().forEach(w -> plugin.messages().send(s, "admin.info-warning", "warning", w));
                });
            } catch (SchematicException e) {
                Bukkit.getScheduler().runTask(plugin, () -> plugin.messages().send(s, "admin.register-rejected",
                        "error", e.getMessage()));
            }
        });
    }

    private void history(CommandSender s, int page) {
        List<DeploymentView> all = plugin.journal().history(page * 10);
        int from = (page - 1) * 10;
        plugin.messages().send(s, "admin.history-header", "page", page);
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        for (int i = from; i < all.size(); i++) {
            DeploymentView v = all.get(i);
            s.sendMessage(plugin.messages().get("admin.history-entry", "id", v.id().toString().substring(0, 8),
                    "time", fmt.format(new Date(v.createdAt())), "player", String.valueOf(v.playerName()),
                    "blueprint", v.blueprintId(), "state", v.state().name(), "world", v.worldName(), "pos",
                    v.anchor().toString()));
        }
    }

    private void inspect(CommandSender s, String id) {
        Optional<DeploymentRecord> r = plugin.journal().find(id);
        if (r.isEmpty()) {
            plugin.messages().send(s, "admin.not-found", "id", id);
            return;
        }
        DeploymentRecord d = r.get();
        plugin.messages().send(s, "admin.inspect", "id", d.id, "state", d.state.name(), "player", d.playerName,
                "blueprint", d.blueprintId, "token", d.token, "world", d.worldName, "pos", d.ax + ", " + d.ay + ", " + d.az,
                "rotation", d.rotation.degrees(), "mode", d.mode.key(), "bounds", d.boundsValue().toString(),
                "excavations", d.excavations, "placements", d.placements, "redemption", d.redemption, "error",
                d.error == null || d.error.isEmpty() ? "-" : d.error, "restored", d.restored, "conflicts", d.conflicts,
                "hash", d.schematicHash == null ? "-" : d.schematicHash.substring(0, Math.min(16, d.schematicHash.length())));
        for (DeploymentRecord.Transition t : d.transitions) {
            s.sendMessage(plugin.messages().get("admin.inspect-transition", "state", t.state.name(), "time",
                    new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date(t.at)), "note",
                    t.note == null ? "" : t.note));
        }
    }

    private void rollback(CommandSender s, String sub, String[] args) {
        String node = sub.equals("rollback") ? "schemfoundry.admin.rollback" : "schemfoundry.admin.recover";
        if (!perm(s, node)) {
            return;
        }
        if (args.length < 3) {
            plugin.messages().send(s, "command.usage", "usage", "/sf admin " + sub + " <id> confirm [force]");
            return;
        }
        Optional<DeploymentRecord> r = plugin.journal().find(args[2]);
        if (r.isEmpty()) {
            plugin.messages().send(s, "admin.not-found", "id", args[2]);
            return;
        }
        if (args.length < 4 || !args[3].equalsIgnoreCase("confirm")) {
            plugin.messages().send(s, "admin.rollback-confirm", "id", r.get().id.substring(0, 8), "sub", sub, "state",
                    r.get().state.name());
            return;
        }
        boolean force = args.length > 4 && args[4].equalsIgnoreCase("force");
        String actor = s instanceof ConsoleCommandSender ? "CONSOLE" : s.getName();
        plugin.messages().send(s, "admin.rollback-started", "id", r.get().id.substring(0, 8));
        plugin.recovery().rollback(r.get(), force, actor,
                msg -> plugin.messages().send(s, "admin.rollback-result", "id", r.get().id.substring(0, 8), "result", msg));
    }

    private boolean perm(CommandSender s, String node) {
        if (s.hasPermission(node)) {
            return true;
        }
        plugin.messages().send(s, "no-permission");
        return false;
    }

    private static int parseInt(String v, int def) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(PLAYER_SUBS);
            if (s.hasPermission("schemfoundry.admin.give")) {
                out.add("give");
            }
            if (s.hasPermission("schemfoundry.admin")) {
                out.add("admin");
            }
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "give" -> Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
                case "mode" -> out.addAll(List.of("surface", "customy", "bedrock"));
                case "previewmode" -> out.addAll(List.of("wireframe", "ghost"));
                case "ghoststyle" -> out.addAll(List.of("accurate", "simplified", "layer", "cutaway"));
                case "layer" -> out.addAll(List.of("up", "down", "0"));
                case "y" -> out.addAll(List.of("-55", "-32", "64", "~5", "~-5"));
                case "admin" -> {
                    if (s.hasPermission("schemfoundry.admin")) {
                        out.addAll(ADMIN_SUBS);
                    }
                }
                default -> {
                }
            }
        } else if (args.length == 3) {
            String a0 = args[0].toLowerCase(Locale.ROOT);
            String a1 = args[1].toLowerCase(Locale.ROOT);
            if (a0.equals("give") || a0.equals("admin") && (a1.equals("info") || a1.equals("unregister"))) {
                plugin.registry().all().forEach(d -> out.add(d.id));
            } else if (a0.equals("admin") && List.of("inspect", "rollback", "recover").contains(a1)) {
                plugin.journal().history(20).forEach(v -> out.add(v.id().toString().substring(0, 8)));
            }
        }
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return out.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(last)).sorted().toList();
    }
}
