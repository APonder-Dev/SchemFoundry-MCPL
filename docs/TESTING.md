# Testing

## 1. Unit tests and compile verification

```
./gradlew build
```

Runs 116 JUnit 5 / MockBukkit / Mockito tests (rotation vs FAWE's AffineTransform, templates, elevation, height
limits, collision/excavation classification, ledger including concurrent reservation, signed items and tampering,
journal persistence, region locks, path traversal, decompression bombs, schematic security policy, fail-closed
protection, settings, MiniMessage injection, pending deliveries) and compiles the plugin against the Paper 1.21.4,
1.21.11, 26.3 and 26.4.1 (beta) APIs. Tests run on Java 25 against Paper 26.3 + MockBukkit; each test class gets its own JVM.

## 2. In-plugin self-test (real server, real FAWE)

```
python scripts/smoke/run_selftest.py <server-dir> <java> [--restart]
```

The server directory needs a Paper jar, FAWE and SchemFoundry in `plugins/`. The script starts the server, runs
`sf admin selftest confirm`, waits for the summary, optionally restarts once, and exits non-zero on any failure.
**The self-test modifies the world** (a deepslate site 2048 blocks from spawn). The report is written to
`plugins/SchemFoundry/selftest-report.txt`. Latest result: [test-results-paper-26.3.txt](test-results-paper-26.3.txt).

### Primary 26.3 target: the DrugRun server

The main 26.3 test server is `C:/Users/Ghost/Desktop/DrugRun` (the real DrugRun plugin set). Stop it first, then run
`scripts/smoke/drugrun-26.3.sh`. It builds the jar, backs up `world` to `run/drugrun-backup/<timestamp>`, installs
the jar and runs the self-test with a restart check. The self-test leaves a deepslate site around X 2048, Z 2048.

### In-game Factions and Vault test on DrugRun 26.3

```
python scripts/smoke/drugrun_bot.py [server-dir] [java25]
```

Two offline-mode mineflayer clients join through ViaVersion/ViaBackwards 5.12.3 (put their jars in
`run/via-download/`). The driver refuses to run while port 25565 is in use, `world/session.lock` is held or
`DrugRun/.test-lock` exists. It creates the lock, backs up the world, plugins and root files, applies test-only
settings (`online-mode=false`, FactionsUUID `playerStarting=10`, a 250-money test blueprint), runs
`scripts/smoke/bot/scenario-drugrun.js`, then restores file by file. It never deletes server folders: files the test
created are moved to `run/drugrun-backup/<ts>/post-test/`. Finally it verifies the server matches the backup.
Kept on purpose: the Via jars, the SchemFoundry jar, `plugins/CrateReloaded-*-mc26.jar` (and the old `crate-bukkit-*-mc26.jar` name) and `plugins/CrateReloaded/`.

ViaBackwards 5.12.3 mistranslates 26.1 movement packets for Paper 26.3 (Paper kicks with "Invalid move player
packet"), so the bots never send position packets and are moved with `/tp`. Latest result:
[test-results-ingame-drugrun-26.3.json](test-results-ingame-drugrun-26.3.json).

### Benchmark

`python scripts/smoke/run_selftest.py <server-dir> <java> --benchmark` also runs `sf admin benchmark confirm`, which
builds a 50x28x35 (49,000-cell) underground structure next to a fresh deepslate site and measures schematic load,
validation (total and main-thread), 10 concurrent validations, every deployment stage, rollback and the real tick
intervals while it runs. Latest result: [benchmark-paper-26.3.txt](benchmark-paper-26.3.txt). The site is uniform
deepslate, so the recovery snapshot compresses unusually well; real terrain produces larger snapshot files.

## 3. In-game client test

```
cd scripts/smoke/bot && npm install
node scenario.js <server-dir> <java> 1.21.11 <port>
```

Use a flat-world server (`level-type=minecraft:flat`, `online-mode=false`) with FAWE, WorldGuard and SchemFoundry.
An offline-mode mineflayer client joins as `SFBot` and plays the scenarios; results go to `bot-results.json`.
mineflayer 4.39 supports up to Minecraft 26.1, so this test cannot join a 26.3 server.
Latest result: [test-results-ingame-1.21.11.json](test-results-ingame-1.21.11.json).

## Not covered

FactionsUUID and KingdomsX adapters are compiled against their real APIs but have not been run against live
installations. Vault costs, multiple concurrent players and performance under load have not been measured; no
benchmark figures are claimed.
