# SchemFoundry

Paper plugin by Anthony Ponder that turns FastAsyncWorldEdit schematics into interactive blueprint items:
preview (particle wireframe or client-side ghost), rotate, choose surface / custom-Y / bedrock-floor placement,
confirm, and SchemFoundry excavates and builds it through FAWE with land-protection checks, a durable transaction
journal and conflict-aware rollback.

- Build: `scripts/build.sh` or `scripts\build.bat` (needs JDK 21 and JDK 25; Gradle toolchains detect them)
- Output: `plugin/build/libs/SchemFoundry-<version>.jar` (API classes included), `api/build/libs/api-<version>.jar`

## Documentation

| Topic | File |
|---|---|
| Installation | [docs/INSTALLATION.md](docs/INSTALLATION.md) |
| Commands & permissions | [docs/COMMANDS_AND_PERMISSIONS.md](docs/COMMANDS_AND_PERMISSIONS.md) |
| Blueprints, schematics, item security | [docs/BLUEPRINTS_AND_SCHEMATICS.md](docs/BLUEPRINTS_AND_SCHEMATICS.md) |
| Placement modes, height, wireframe & ghost preview, confirmation | [docs/PLACEMENT_AND_PREVIEW.md](docs/PLACEMENT_AND_PREVIEW.md) |
| Excavation, collision, fluids, anti-exploit | [docs/UNDERGROUND_EXCAVATION.md](docs/UNDERGROUND_EXCAVATION.md) |
| WorldGuard / FactionsUUID / KingdomsX | [docs/PROTECTION_INTEGRATIONS.md](docs/PROTECTION_INTEGRATIONS.md) |
| Transactions, rollback, crash recovery | [docs/RECOVERY.md](docs/RECOVERY.md) |
| Developer API & events | [docs/API.md](docs/API.md) |
| Compatibility & test results | [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) |
| Security model | [docs/SECURITY.md](docs/SECURITY.md) |
| Human playtest checklist | [docs/PLAYTEST.md](docs/PLAYTEST.md) |
| Testing | [docs/TESTING.md](docs/TESTING.md) |
| Configuration | commented [config.yml](plugin/src/main/resources/config.yml), [blueprints.yml](plugin/src/main/resources/blueprints.yml), [protection.yml](plugin/src/main/resources/protection.yml) |

## Status (1.0.0-SNAPSHOT)

Verified:

- 124 unit tests (`./gradlew build`), plus compile verification against Paper 1.21.4, 1.21.11, 26.3 and 26.4.1 (beta) APIs.
- In-plugin self-test on real servers: a clean Paper 26.3 server (39/39), the DrugRun Paper 26.3 server (with
  WorldGuard 7.0.21, FactionsUUID 4.7.2 and Vault adapters active) and Paper 1.21.11. Covers schematic security,
  signed items and ledger, rotation, elevation, height limits, excavation, collision, fluids, players/entities in the
  way, FAWE excavation and paste, layered construction, entity pasting, single redemption, conflict-aware rollback
  (which also removes pasted entities) and crash recovery.
- In-game client tests: Paper 1.21.11 (21/21: controls, wireframe, ghost, GUI, WorldGuard regions) and the DrugRun
  26.3 server (21/21: FactionsUUID claims, Vault charge/refusal, player in the way, library GUI, PlaceholderAPI,
  refund after an injected failure, refund after a real mid-build crash).
- Benchmark: a 49,000-block underground build deploys in about 0.4 s with no tick above 57 ms
  ([docs/benchmark-paper-26.3.txt](docs/benchmark-paper-26.3.txt)).

Not verified: the GriefPrevention, Lands, Towny, Residence, BentoBox, GriefDefender and KingdomsX adapters against
live installations (compiled against their APIs and unit-tested); a human client ([docs/PLAYTEST.md](docs/PLAYTEST.md)).

Not possible yet: Spigot (FAWE's Spigot builds fail to start on both Spigot 26.3 and 26.1.2) and Folia (FAWE does not support Folia).

See [docs/TESTING.md](docs/TESTING.md) for how to re-run every test.

## License

SchemFoundry is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
License version 3 (GPL-3.0-only) as published by the Free Software Foundation. See
[LICENSE](LICENSE). Copyright (C) 2026 Anthony Ponder.
