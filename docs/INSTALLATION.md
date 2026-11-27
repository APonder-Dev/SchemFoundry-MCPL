# Installation

## Requirements

| Component | Requirement |
|---|---|
| Server | Paper (Spigot and Folia are **not** supported, see [COMPATIBILITY.md](COMPATIBILITY.md)) |
| Java runtime | 21 or newer (Minecraft 26.x servers already require Java 25) |
| FastAsyncWorldEdit | Required. Built against FAWE 2.16.3; use the FAWE build matching your Minecraft version |
| WorldGuard | Optional (7.0.x) |
| FactionsUUID | Optional, **4.x only** (`dev.kitteh.factions`, Minecraft 26.1.2+) |
| KingdomsX | Optional (built against 1.17.18.1-BETA) |
| Vault + an economy plugin | Optional, only for money costs |

## Steps

1. Install FastAsyncWorldEdit and start the server once.
2. Copy `SchemFoundry-<version>.jar` into `plugins/`.
3. Start the server. SchemFoundry creates:

```
plugins/SchemFoundry/
├── config.yml            global settings
├── messages.yml          all player-facing text (MiniMessage)
├── blueprints.yml        blueprint definitions
├── protection.yml        protection provider settings
├── schematics/           managed schematic library (example_cabin.schem, example_bunker.schem)
├── data/                 issuance ledger, signing key, pending deliveries, audit log
├── deployments/          one JSON journal record per deployment
└── recovery/             per-deployment recovery snapshots (before.schem, plan.schem)
```

4. Give yourself a blueprint: `/sf give <you> example_cabin`.
5. Right-click it, look at the ground, left-click to rotate, right-click to confirm.

## Important files

- `data/secret.key` signs every blueprint item. **Back it up and never share it.** If it is lost, every
  existing blueprint item becomes invalid; if it leaks, items can be forged (they would still need a matching
  ledger record to be usable).
- `data/issuance-ledger.json` is the authoritative record of which blueprints exist and were used.
- `deployments/` and `recovery/` are needed for rollback and crash recovery. Do not delete them while a
  deployment is in progress or marked `RECOVERY_REQUIRED`.

## Optional: in-server self-test

On a **test** server only, run `sf admin selftest confirm` from the console. It fills a 25×25 deepslate site
2048 blocks from spawn and exercises the real FAWE pipeline (see [TESTING.md](TESTING.md)).
