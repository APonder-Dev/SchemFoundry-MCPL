package dev.aponder.schemfoundry.deployment;

import dev.aponder.schemfoundry.SchemFoundryPlugin;
import dev.aponder.schemfoundry.api.model.DeploymentState;
import dev.aponder.schemfoundry.item.IssuanceLedger;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.bukkit.Bukkit;

/** Startup reconciliation of interrupted deployments and administrative rollback / recovery. */
public final class RecoveryService {
    private final SchemFoundryPlugin plugin;
    private final Logger log;

    public RecoveryService(SchemFoundryPlugin plugin) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
    }

    /** Called once during enable, before players can start new deployments. */
    public List<String> reconcileOnStartup() {
        List<String> report = new ArrayList<>();
        DeploymentJournal journal = plugin.journal();
        DeploymentService deployments = plugin.deployments();
        for (DeploymentRecord r : journal.all()) {
            if (r.format > DeploymentRecord.FORMAT) {
                continue;
            }
            switch (r.state) {
                case CREATED, RESERVING, SNAPSHOTTING -> {
                    // No world modification happened.
                    r.error = "interrupted before construction (" + r.state + ")";
                    journal.transitionQuietly(r, DeploymentState.CANCELLED, "server stopped before construction");
                    deployments.releaseQuietly(r);
                    deployments.refundQuietly(r);
                    deployments.deleteSnapshot(r.uuid());
                    report.add(DeploymentService.shortId(r) + ": cancelled (no world changes)");
                }
                case EXCAVATING, PASTING, VERIFYING, FAILED, ROLLING_BACK -> {
                    plugin.locks().tryLock(r.uuid(), r.worldUuid(), r.boundsValue());
                    if (plugin.settings().autoRecoverInterrupted) {
                        report.add(DeploymentService.shortId(r) + ": interrupted during " + r.state
                                + ", automatic rollback scheduled");
                        scheduleRollback(r);
                    } else {
                        r.error = "interrupted during " + r.state;
                        journal.transitionQuietly(r, DeploymentState.RECOVERY_REQUIRED, "interrupted; auto recovery off");
                        report.add(DeploymentService.shortId(r) + ": RECOVERY_REQUIRED (interrupted during " + r.state + ")");
                    }
                }
                case COMMITTING -> {
                    // The world was fully built and verified. Finish redemption; never paste again.
                    try {
                        IssuanceLedger.TokenRecord tr = plugin.ledger().get(r.tokenUuid());
                        if (tr != null && r.id.equals(tr.reservedBy)) {
                            plugin.ledger().redeem(r.tokenUuid(), r.uuid(), r.playerUuid(), r.blueprintId);
                        }
                        r.redemption = "REDEEMED";
                        journal.transition(r, DeploymentState.COMPLETED, "commit finished during startup recovery");
                        report.add(DeploymentService.shortId(r) + ": commit completed after restart");
                    } catch (IOException e) {
                        plugin.locks().tryLock(r.uuid(), r.worldUuid(), r.boundsValue());
                        journal.transitionQuietly(r, DeploymentState.RECOVERY_REQUIRED, "commit reconciliation failed");
                        report.add(DeploymentService.shortId(r) + ": RECOVERY_REQUIRED (ledger error)");
                    }
                }
                case RECOVERY_REQUIRED -> {
                    plugin.locks().tryLock(r.uuid(), r.worldUuid(), r.boundsValue());
                    report.add(DeploymentService.shortId(r) + ": still RECOVERY_REQUIRED");
                }
                default -> {
                }
            }
        }
        purgeExpired();
        try {
            java.util.Set<String> known = new java.util.HashSet<>();
            journal.all().forEach(rec -> known.add(rec.id));
            int orphans = plugin.ledger().releaseOrphans(known);
            if (orphans > 0) {
                report.add(orphans + " orphaned blueprint reservation(s) released (no journal record)");
            }
        } catch (IOException e) {
            report.add("could not release orphaned reservations: " + e.getMessage());
        }
        int archived = journal.archiveOlderThan(plugin.settings().journalRetentionDays);
        if (archived > 0) {
            report.add(archived + " finished deployment record(s) archived");
        }
        return report;
    }

    private void scheduleRollback(DeploymentRecord r) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> rollback(r, false, "startup-recovery", msg -> {
            plugin.notifyAdmins("admin.recovery-result", "id", DeploymentService.shortId(r), "result", msg);
        }), 100L);
    }

    /**
     * Restores a deployment's region (admin rollback, recovery, startup recovery). Runs on a worker thread.
     * The reserved blueprint token is released when the deployment never committed; a committed (redeemed)
     * blueprint is not refunded here.
     */
    public boolean rollback(DeploymentRecord r, boolean force, String actor, Consumer<String> feedback) {
        DeploymentState s = r.state;
        boolean allowed = s == DeploymentState.COMPLETED || s == DeploymentState.RECOVERY_REQUIRED
                || s == DeploymentState.FAILED || s == DeploymentState.ROLLING_BACK || s == DeploymentState.EXCAVATING
                || s == DeploymentState.PASTING || s == DeploymentState.VERIFYING;
        if (!allowed) {
            feedback.accept("Deployment is " + s + "; nothing to roll back.");
            return false;
        }
        if (!Files.exists(plugin.deployments().snapshotDir(r.uuid()).resolve("before.schem"))) {
            feedback.accept("The recovery snapshot for this deployment no longer exists.");
            return false;
        }
        if (!plugin.locks().tryLock(r.uuid(), r.worldUuid(), r.boundsValue())) {
            feedback.accept("Another deployment holds this region; try again later.");
            return false;
        }
        plugin.audit().record(actor, force ? "ROLLBACK_FORCE" : "ROLLBACK", "deployment=" + r.id + " state=" + s);
        boolean wasCommitted = s == DeploymentState.COMPLETED;
        plugin.deployments().executor().execute(() -> {
            WorldEditor.RestoreResult res = plugin.deployments().rollbackNow(r, null, null, null, force);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (r.state == DeploymentState.ROLLED_BACK) {
                    if (!wasCommitted) {
                        plugin.deployments().releaseQuietly(r);
                        plugin.deployments().refundQuietly(r);
                    }
                    plugin.locks().unlock(r.uuid());
                }
                String msg = res == null ? "rollback failed: " + r.error
                        : r.state + " (restored " + res.restored() + ", unchanged " + res.unchanged() + ", conflicts "
                        + res.conflicts() + ")";
                plugin.audit().record(actor, "ROLLBACK_RESULT", "deployment=" + r.id + " " + msg);
                feedback.accept(msg);
            });
        });
        return true;
    }

    /** Deletes recovery snapshots of finished deployments older than the retention period. */
    public int purgeExpired() {
        long cutoff = System.currentTimeMillis() - Duration.ofDays(plugin.settings().recoveryRetentionDays).toMillis();
        int purged = 0;
        for (DeploymentRecord r : plugin.journal().all()) {
            boolean finished = r.state == DeploymentState.COMPLETED || r.state == DeploymentState.ROLLED_BACK
                    || r.state == DeploymentState.CANCELLED;
            if (finished && r.completedAt > 0 && r.completedAt < cutoff
                    && Files.exists(plugin.deployments().snapshotDir(r.uuid()))) {
                plugin.deployments().deleteSnapshot(r.uuid());
                purged++;
            }
        }
        return purged;
    }
}
