package dev.aponder.schemfoundry.deployment;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.event.BlueprintExcavationStartEvent;
import dev.aponder.schemfoundry.api.model.DeploymentState;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import dev.aponder.schemfoundry.placement.Classification;
import dev.aponder.schemfoundry.util.MainThread;
import dev.aponder.schemfoundry.validation.ValidatedPlan;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Main-thread steps of the deployment pipeline. */
final class MainThreadBridge {
    private MainThreadBridge() {
    }

    /** Final protection revalidation plus the excavation-start event. @return a denial, or null */
    static String revalidate(SchemFoundryPlugin plugin, DeploymentRecord r, ValidatedPlan plan, Classification cls,
                             DeploymentActor actor) throws Exception {
        return MainThread.await(MainThread.call(plugin, () -> {
            World world = Bukkit.getWorld(plan.worldId());
            if (world == null) {
                return "The world is no longer loaded.";
            }
            ValidatedPlan refreshed = plan.withClassification(cls);
            Optional<ValidationIssue> blocked = plugin.validator().checkEntities(world, refreshed);
            if (blocked.isPresent()) {
                return blocked.get().message();
            }
            r.preEntities.clear();
            dev.aponder.schemfoundry.api.model.BlockBounds eb = plan.bounds().expand(2);
            for (org.bukkit.entity.Entity e : world.getNearbyEntities(new org.bukkit.util.BoundingBox(eb.minX(), eb.minY(),
                    eb.minZ(), eb.maxX() + 1, eb.maxY() + 1, eb.maxZ() + 1))) {
                r.preEntities.add(e.getUniqueId().toString());
            }
            if (!actor.skipProtection() && plugin.settings().revalidateBeforePaste) {
                Player p = Bukkit.getPlayer(actor.id());
                if (p == null) {
                    return "You must stay online until construction starts.";
                }
                Optional<ValidationIssue> denial = plugin.validator().checkProtection(p, world, refreshed);
                if (denial.isPresent()) {
                    return "Land permissions changed: " + denial.get().message();
                }
            }
            BlueprintExcavationStartEvent ev = new BlueprintExcavationStartEvent(r.view(), cls.excavations());
            Bukkit.getPluginManager().callEvent(ev);
            return ev.isCancelled() ? "The deployment was cancelled by another plugin." : null;
        }), 30);
    }

    /** Main thread: removes entities of pasted types that were not in the area before the deployment. */
    static int removeSpawnedEntities(SchemFoundryPlugin plugin, DeploymentRecord r) throws Exception {
        if (r.entitiesPasted <= 0) {
            return 0;
        }
        return MainThread.await(MainThread.call(plugin, () -> {
            World world = Bukkit.getWorld(r.worldUuid());
            if (world == null) {
                return 0;
            }
            java.util.Set<String> before = new java.util.HashSet<>(r.preEntities);
            java.util.Set<String> types = plugin.settings().allowedEntities;
            dev.aponder.schemfoundry.api.model.BlockBounds eb = r.boundsValue().expand(2);
            int removed = 0;
            for (org.bukkit.entity.Entity e : world.getNearbyEntities(new org.bukkit.util.BoundingBox(eb.minX(), eb.minY(),
                    eb.minZ(), eb.maxX() + 1, eb.maxY() + 1, eb.maxZ() + 1))) {
                String type = e.getType().getKey().toString();
                if (!(e instanceof Player) && !before.contains(e.getUniqueId().toString()) && types.contains(type)) {
                    e.remove();
                    removed++;
                }
            }
            return removed;
        }), 30);
    }

    static void commit(SchemFoundryPlugin plugin, DeploymentService service, DeploymentRecord r,
                       dev.aponder.schemfoundry.item.IssuanceLedger.TokenRecord tr) throws Exception {
        MainThread.await(MainThread.call(plugin, () -> {
            service.commitOnMain(r, tr);
            return null;
        }), 30);
    }

    /** Reconciles token, costs, locks and notifications after a failure (any thread). */
    static void finishFailure(SchemFoundryPlugin plugin, DeploymentService service, DeploymentRecord r,
                              boolean worldTouched, String reason, long restored, long conflicts) {
        Runnable task = () -> {
            boolean clean = r.state == DeploymentState.CANCELLED || r.state == DeploymentState.ROLLED_BACK;
            if (clean) {
                service.releaseQuietly(r);
                service.refundQuietly(r);
                plugin.locks().unlock(r.uuid());
            }
            service.fireFail(r);
            Player p = r.playerUuid() == null ? null : Bukkit.getPlayer(r.playerUuid());
            if (p != null) {
                if (!worldTouched) {
                    plugin.messages().send(p, "deploy.cancelled", "reason", reason == null ? "" : reason);
                } else if (r.state == DeploymentState.ROLLED_BACK) {
                    plugin.messages().send(p, "deploy.rolled-back", "reason", reason, "id", DeploymentService.shortId(r));
                } else {
                    plugin.messages().send(p, "deploy.recovery-required", "id", DeploymentService.shortId(r));
                }
            }
            if (r.state == DeploymentState.RECOVERY_REQUIRED) {
                plugin.notifyAdmins("admin.recovery-required", "id", DeploymentService.shortId(r), "reason",
                        reason == null ? "" : reason);
            }
        };
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, task);
        } else {
            // Disabled: persist state only; startup recovery will reconcile.
            if (r.state == DeploymentState.CANCELLED || r.state == DeploymentState.ROLLED_BACK) {
                service.releaseQuietly(r);
            }
        }
    }
}
