# Compatibility

Only combinations listed as **tested** were actually run. Everything else is unverified.

| Minecraft / Paper | Java | FAWE | Status |
|---|---|---|---|
| **26.3 (Paper 26.3-259), primary target** | 25 | 2.16.3 | **Tested on the DrugRun server** (WorldGuard 7.0.21, FactionsUUID 4.7.2, Vault 1.7.3, LuckPerms, EssentialsX and the other DrugRun plugins): self-test 32/32 pass, both protection adapters active, Vault economy hooked, clean re-enable after restart; in-game client test 21/21 (FactionsUUID claims, Vault charge/refusal, player-in-the-way, library GUI, PlaceholderAPI, refund after an injected failure, refund after a real mid-build crash). See [test-results-paper-26.3.txt](test-results-paper-26.3.txt) and [test-results-ingame-drugrun-26.3.json](test-results-ingame-drugrun-26.3.json) |
| 26.3 (Paper 26.3-262, clean) | 25 | 2.16.3 | Tested: self-test 39/39 pass with WorldGuard 7.0.21 (incl. entity guard, layered construction, entity pasting and removal on rollback); benchmark in [benchmark-paper-26.3.txt](benchmark-paper-26.3.txt) |
| 26.4.1 (Paper, beta) | 25 | none yet | **Compile-verified against the API only (build 94); not runnable yet**: FAWE has no 26.4 release (2.16.3 stops at 26.3; support is in progress in [FAWE #3761](https://github.com/IntellectualSites/FastAsyncWorldEdit/pull/3761), checked 2026-12-29). The FactionsUUID adapter is still compiled against 26.3 only |
| 26.3 (**Spigot** 26.3-R0.1, BuildTools) | 25 | Bukkit 2.16.1 | **Blocked by FAWE**: FAWE-Bukkit 2.16.1's 26.3 adapter calls Paper-only server internals and its block registry fails to initialise, so no WorldEdit operation works. SchemFoundry detects this and disables itself with a clear message. SchemFoundry's own Spigot code paths (legacy text, synchronous chunk loading) are implemented and compile-verified but not yet run end to end |
| 26.1.2 (**Spigot** 26.1.2-R0.1, BuildTools) | 25 | Bukkit 2.15.4 | **Blocked by FAWE**: FAWE-Bukkit 2.15.4 fails inside its own block-registry setup (`BlockTypesCache`: ArrayIndexOutOfBoundsException) before any other plugin code runs. SchemFoundry detects it and disables itself with one clear message (verified on three starts) |
| 1.21.11 (Paper 132) | 21 | 2.16.3 | **Tested**: self-test 29/29 pass; in-game client test 21/21 pass with WorldGuard 7.0.15 (controls, wireframe, ghost, GUI, deployment, bedrock mode, region denial/membership/flags). See [test-results-ingame-1.21.11.json](test-results-ingame-1.21.11.json) |
| 1.20.4 (Paper 499) | 21 | 2.16.3 | **Not runnable with this FAWE**: FAWE 2.16.3 refuses to load ("Unsupported API version 1.21"), so SchemFoundry (which depends on it) does not load. An older, 1.20-compatible FAWE build is needed and is untested |
| 1.21.4 | 21 | — | Compile-verified against the API only |
| 1.20.1 | 21 | — | Shipped jar is compiled against the 1.20.1 API; never run. Requires Java 21 runtime |
| 26.1.x, 26.2, other 1.20/1.21 patches | — | — | Untested |

Notes

- The jar is Java 21 bytecode (FAWE 2.16.x itself requires Java 21).
- `./gradlew compatCompile` compiles the same sources against Paper 1.21.4, 1.21.11, 26.3 and 26.4.1 (build 94, beta) APIs (passes).
- FactionsUUID adapter: 4.x only (Java 25, Minecraft 26.1.2+); compiled against 4.6.0; loads and makes correct claim
  decisions on 4.7.2 (tested in game on DrugRun). Legacy `com.massivecraft` Factions → fail closed.
- KingdomsX adapter compiled against 1.17.18.1-BETA; not run against a live KingdomsX server.
- Spigot: SchemFoundry no longer needs Paper APIs (MiniMessage is bundled and relocated; text is sent as legacy
  strings; chunks load synchronously on Spigot). It needs a FAWE Spigot build that works on the server version; on
  Spigot 26.3 and 26.1.2 there currently is none (FAWE 2.16.1 and 2.15.4 both fail to start; see above).
- Folia: not possible today: FastAsyncWorldEdit 2.16.3 does not declare Folia support, so SchemFoundry (which needs
  FAWE) cannot run there regardless of its own scheduling.

WorldGuard on 1.21.11 was tested with a jar assembled from EngineHub's published 7.0.15 Maven artifacts (bukkit, core, libs) plus their runtime dependencies, not the official distribution jar; WorldGuard 7.0.21 requires API 26.3.

Re-run a server test: `python scripts/smoke/run_selftest.py <server-dir> <java> [--restart]`.
