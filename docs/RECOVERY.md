# Deployment transactions and recovery

A world edit and an inventory change can never be one atomic transaction, so SchemFoundry uses a durable,
recoverable workflow instead. Every state transition is written to `deployments/<id>.json` (atomic replace +
fsync) before the next stage begins.

```
CREATED → RESERVING → SNAPSHOTTING → EXCAVATING → PASTING → VERIFYING → COMMITTING → COMPLETED
   └─────────┴────────────┴──→ CANCELLED            (nothing in the world changed)
                 EXCAVATING..COMMITTING ──→ FAILED → ROLLING_BACK → ROLLED_BACK | RECOVERY_REQUIRED
```

| Stage | What happens |
|---|---|
| RESERVING | Token reserved in the ledger, region locked against other deployments, costs charged, `BlueprintDeploymentStartEvent` |
| SNAPSHOTTING | Region (+1 block shell) copied with FAWE to `recovery/<id>/before.schem` including block entities; the expected end state is written to `plan.schem`; the snapshot is re-classified, then protection is re-checked on the main thread and `BlueprintExcavationStartEvent` fires |
| EXCAVATING | Volume set to air |
| PASTING | Schematic blocks written |
| VERIFYING | Every modified position compared with the plan (`verify-max-mismatch-ratio`) |
| COMMITTING | Ledger redemption, blueprint item removed (or its use count updated), region unlocked |

Failures before EXCAVATING cancel without touching the world. Failures afterwards roll back automatically
(`deployment.rollback-on-failure`). The blueprint is only consumed at COMMITTING; cancelled and rolled-back
deployments release the reservation and refund costs, so items are never lost or duplicated.

## Conflict-aware rollback

For every position: if it still holds the original block nothing is done; if it holds exactly what the deployment
wrote, the original (including inventories and other block-entity data) is restored; anything else changed after the
deployment and is a **conflict**, left untouched. Any conflict leaves the deployment `RECOVERY_REQUIRED` and keeps the
region locked. `force` restores conflicting positions too.

## Server restart

On enable, before any player can start a new deployment:

| Interrupted in | Action |
|---|---|
| CREATED, RESERVING, SNAPSHOTTING | CANCELLED, token released, costs refunded, partial snapshot deleted |
| EXCAVATING, PASTING, VERIFYING, FAILED, ROLLING_BACK | Region locked; rolled back 5 s after startup (`auto-recover-interrupted`) or marked RECOVERY_REQUIRED |
| COMMITTING | The structure was fully built and verified: redemption is completed. The paste is **never** repeated |
| RECOVERY_REQUIRED | Region stays locked; administrators are notified |

Rollback is idempotent, so an interruption during rollback is safe to retry.

## Administration

```
/sf admin history [page]
/sf admin inspect <id>
/sf admin rollback <id> confirm [force]
/sf admin recover <id> confirm [force]
/sf admin purge
```

An administrative rollback of a COMPLETED deployment does not hand the blueprint back (it was consumed). Issue a
new one with `/sf give` if appropriate — the old token stays exhausted, so no duplicate is created.

Snapshots of finished deployments are kept for `recovery.retention-days` (default 14) and are required for
rollback. `limits.max-recovery-storage-mb` refuses new deployments when the recovery folder is full.
