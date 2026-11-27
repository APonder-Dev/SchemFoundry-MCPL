# Security model

| Threat | Mitigation |
|---|---|
| Forged / edited blueprint items | PDC identity signed with HMAC-SHA256 (`data/secret.key`); name, lore and material are never trusted |
| Duplicated items (creative copy, dupe glitches) | Copies share one token; the server-side ledger allows one reservation at a time and counts uses |
| Double confirmation / race | Token reservation is atomic and persisted before construction; confirmation is bound to one plan id |
| Item consumed but build failed | Use is consumed only at commit; failures release the reservation |
| Overlapping deployments | Region locks, also restored for interrupted deployments after a restart |
| Griefing claims | All protection providers must allow; fail closed on errors, unknown results and incompatible adapters; re-checked right before the first change |
| Admin abuse of bypass | `schemfoundry.admin`/op never bypass land protection or protected blocks; the protection bypass node is off by default and audited |
| Mining / resource duplication | Excavation drops nothing, gives no XP, and only removes allow-listed terrain |
| Malicious schematics | Path confinement, size and decompression limits, format allow-list, command/structure/jigsaw/spawner rejection, container and command-sign data stripping, entities never pasted |
| MiniMessage injection | Player-controlled values are inserted as unparsed placeholders |
| Data loss on crash | Atomic journal writes, durable snapshots, conflict-aware rollback, startup reconciliation |

Destructive admin commands require a literal `confirm` and are written to `data/audit.log`.

Keep `data/secret.key` private and backed up. Report vulnerabilities privately to the maintainer rather than in a
public issue.
