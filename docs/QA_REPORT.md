# SchemFoundry QA report (2026-11-27)

Scope: the complete player workflow (blueprint item → preview → validation → confirmation → deployment → commit →
rollback/recovery), with attention to timing, main-thread cost, network traffic, concurrency between players, and
crash safety. Method: code review of every stage, then measurement on real servers with real clients (mineflayer):
a 10-player load test, the in-plugin self-test, and the DrugRun bot test. All numbers below were measured on this
machine; none are estimates.

## 1. Workflow and timings (defaults)

| Step | What happens | Thread | Measured / configured time |
|---|---|---|---|
| Right-click blueprint | Item signature + ledger check, session created | main | < 1 ms |
| First load of a schematic | File checks, FAWE parse, security scan (cached afterwards) | worker | 50–80 ms (cabin/bunker); 81 ms for a 49,000-cell schematic |
| Following the crosshair | Ray trace, snap to grid; each session on its own tick phase | main | every 5 ticks (`wireframe.refresh-ticks`) |
| Validation starts | Once the target has been still for 10 ticks (`validate-delay-ticks`) | — | 0.5 s after the player stops moving |
| Validation | Template (cached per rotation) → chunk snapshots (shared 2 s cache) → per-cell classification → protection, entities | main + worker | 100 ms total for 49,000 cells, **4 ms** on the main thread; typical previews 0.35–0.45 ms main |
| Feedback | Box turns green/red, action bar updated (only on change or every 30 ticks) | main | about 0.6–0.7 s after the player stops |
| Idle re-check | A valid preview is re-validated every 20 s (`revalidate-seconds`) and immediately when a block inside it changes | worker | keeps "green" honest |
| Confirmation | GUI bound to the validated plan id; reading it counts as activity | main | — |
| Start | Token reservation (one small append), region lock, cost, one journal write | main | ~ms; reported as `start-main` |
| Queue | Beyond `deployment.max-concurrent` (2), builds wait (`max-queued` 20) instead of being refused | worker | starts automatically |
| Snapshot + final checks | FAWE copy of the area, re-classification against the snapshot, protection/entity re-check | worker + main | 49 ms snapshot for 49,000 blocks |
| Excavate + paste | FAWE EditSessions (no drops, no XP) | worker | 98 + 97 ms for 49,000 blocks; LAYERED: + `layer-delay-ticks` per layer |
| Verify + commit | Read-back; ledger redeem off the main thread; main thread only updates the item and unlocks | worker + main | 11 ms verify; commit has no disk I/O on the main thread |
| Rollback | Conflict-aware restore from the snapshot | worker | 192 ms for 49,000 blocks |

A full 49,000-block underground deployment took 400 ms end to end, and the worst server tick during it was 56.9 ms
(one slightly long tick). See [benchmark-paper-26.3.txt](benchmark-paper-26.3.txt).

## 2. Defects found and fixed

Severity: **High** = wrong behaviour or lag a player would notice; **Medium** = degraded experience under load or
edge cases; **Low** = efficiency.

| # | Sev. | Area | Defect | Fix | Verified by |
|---|---|---|---|---|---|
| 1 | High | Schematics | Several players starting a preview of the same blueprint at once loaded it twice; the second load **closed the first copy while sessions used it** → "could not be prepared", previews and builds failed. Same during `/sf admin reload`. | One load per blueprint (re-checked under the lock); replaced schematics are retired and closed only after no session can hold them | Load test: was 8/10 previews and 0/5 builds → 10/10 and 5/5, 0 errors |
| 2 | High | Ledger | Every ledger change **rewrote the whole file twice with a disk sync on the main thread** (deploy start, commit, release, every item of `/sf give`). Cost grew with the number of blueprints ever issued. | Append-only change log, one small line per change, compaction every 2,000 changes and on shutdown | Unit tests (replay, crash tail, compaction, rollback); DrugRun run |
| 3 | High | Preview | A valid plan was never re-checked while the player stood still: after 120 s CONFIRM was refused as "expired", and a green box could hide later world changes | Idle plans re-validate every 20 s; any block placed/broken inside a preview re-validates it immediately; plan expiry raised to 300 s | Code path + bot runs |
| 4 | High | Preview | Reading the confirmation screen did not count as activity → session could time out with the GUI open | Confirming/deploying counts as activity; inactivity default 60 → 120 s | Code path |
| 5 | High | Validation | An unexpected error in a validation stage left the session "Checking…" forever | Every stage completes with a clear INTERNAL/PROTECTION issue on error | Code path |
| 6 | Medium | Deploy | Confirming while 2 builds were running was **refused** ("too many deployments") | Builds queue (`max-queued`, default 20) with a position message and start automatically | Load test: 5 simultaneous → 3 queued, 5/5 completed |
| 7 | Medium | Preview | Right-click spam during loading created several sessions; older ones were overwritten without cleanup (stuck ghost blocks) | One load per player; any older session is ended before the new one starts | Code path |
| 8 | Medium | Confirm | A double click on CONFIRM attempted two deployments (second refused noisily) | Deploy is idempotent per session | Code path |
| 9 | Medium | Ghost | Fake blocks are solid on the player's own client: a ghost wall drawn inside the player could trap their movement | Ghost cells overlapping the player's body are never drawn | Code path; playtest checklist updated |
| 10 | Medium | Ghost | Ghost cells (including hull detection) were recomputed in full on every validation on the main thread | Computed once per template/style/layer and translated per plan | Load test: ghost phase 0.5 ms/tick average |
| 11 | Medium | Main thread | All sessions did their render, status and inventory checks on the same tick | Each session has its own phase | Load test: worst preview tick 3.5 ms with 10 ghost previews |
| 12 | Medium | Network | Particle traffic grew linearly with players; action bar re-sent every 5 ticks | Global particle budget per tick (`global-max-particles-per-tick`); action bar only on change or every 30 ticks | Load test: ~400 particles per player per second |
| 13 | Medium | Validation | Repeated previews in the same area re-captured every chunk snapshot | Snapshots shared for 2 s (`snapshot-cache-ticks`), dropped when a block in the chunk changes | Load test: 0.35–0.45 ms main thread per validation |
| 14 | Low | Validation | A request that went stale while queued still ran the full classification | Stale check before classification | Code path |
| 15 | Low | Items | HMAC engine created for every item check (several times per second per session) | Reused per thread | Unit tests |
| 16 | Low | Storage | Deployment journal grew forever | Finished records older than 90 days move to `deployments/archive/` | Code path |
| 17 | Low | Admin | Unresolved RECOVERY_REQUIRED deployments were only reported once | Admins are reminded when they join | Code path |
| 18 | Low | Start | A crash between the token reservation and the first journal write would leave the blueprint reserved forever | Startup releases reservations that have no journal record | Unit test |
| 19 | Medium | Validation | (Introduced by fix 13, caught by the self-test.) World changes that fire no Bukkit events, such as SchemFoundry's own FAWE builds and rollbacks, were not reflected in previews for up to 2 s | The snapshot cache is dropped and nearby previews re-validate after SchemFoundry's builds and rollbacks, explosions and pistons. Edits by other plugins without events can lag a preview by up to 2 s, never a build (builds re-check a fresh snapshot) | Paper 26.3 self-test 36/39 → 39/39 |

Earlier in this project the in-game tests also found and fixed: previews targeting the player's own feet when nothing
was in range, building over a player standing in the area, and entity pastes one block off under rotation.

## 3. Load test (10 real clients, Paper 1.21.11)

Each client previews a cabin; during the churn phases every client moves its crosshair every 0.7 s and rotates every
~2 s, which is the worst case for re-validation. `/mspt` is the whole server; "SchemFoundry" is the plugin's own
main-thread time from `/sf admin perf`.

| Phase | Server mspt avg / max (5 s) | SchemFoundry preview loop avg / worst | Validations | Per player per second |
|---|---|---|---|---|
| Idle, 10 online | 11.0 / 109.2 (joins, world generation) | – | – | – |
| 10 wireframe previews, churning | 11.7 / 91.1 | 1.14 / 16.6 ms (one-off at session start) | 11.2/s, 0.44 ms main each | 404 particles |
| 10 ghost previews, churning | 4.4 / 9.3 | 0.50 / 3.5 ms | 11.3/s, 0.42 ms main each | 404 particles, 245 block updates |
| 5 simultaneous builds | 4.6 / 8.7 | 0.24 / 1.6 ms | – | – |

Builds: 5/5 completed, 3 waited in the queue first, 0 refused, 0 errors. Raw data:
[test-results-load-1.21.11.json](test-results-load-1.21.11.json). The server-wide spikes in the first two phases
come from players joining and chunk generation (SchemFoundry's own worst tick in those windows was 16.6 ms, at the
moment ten sessions started on the same tick).

## 4. Tuning guide

| Server | Recommended changes |
|---|---|
| Small (< 30 players) | Defaults. |
| Medium (30–100) | `preview.max-active-sessions: 100`, `performance.validation-threads: 3`; keep `global-max-particles-per-tick: 1500`. |
| Large (100+) or weak CPU | `wireframe.refresh-ticks: 8`, `validate-delay-ticks: 15`, `ghost.updates-per-tick: 250`, `ghost.max-blocks: 3000`, `global-max-particles-per-tick: 1000`; consider `preview.default-mode: WIREFRAME` and the ghost permission only for ranks. |
| Large builds | Raise `excavation.max-affected-blocks` only together with `limits.max-recovery-snapshot-blocks`; use `construction.mode: LAYERED` for dramatic effect, not performance (FAWE already builds off the main thread). |
| Busy economy servers | `deployment.max-concurrent: 2` is a good default; queueing (`max-queued`) keeps everyone served. |

Watch live cost with `/sf admin perf` (add `reset` to start a new window) and measure a test server with
`/sf admin benchmark confirm`.

## 5. Still not verified

- A human client (see [PLAYTEST.md](PLAYTEST.md)): visual quality of the wireframe/ghost, comfort of the timings.
- GriefPrevention, Lands, Towny, Residence, BentoBox, GriefDefender and KingdomsX against live installs.
- Spigot (FAWE's Spigot builds fail on Spigot 26.3 and 26.1.2) and Folia (not supported by FAWE).
- More than 10 simultaneous players; very slow disks (journal writes are small but synchronous).
