# Changelog

## 1.0.0-SNAPSHOT (unreleased)

Initial implementation: blueprint items with HMAC-signed identity and an authoritative issuance ledger; schematic
library with path confinement, size/decompression limits and block-entity security; surface, custom-Y and
bedrock-floor placement with exact height and world-border validation; per-position collision/excavation
classification with fluid and gravity checks; particle wireframe and client-side ghost previews; confirmation GUI
bound to the validated plan; WorldGuard, FactionsUUID 4.x and KingdomsX adapters (fail closed); FAWE excavation and
paste with verification; persistent deployment journal, recovery snapshots, conflict-aware rollback and startup
recovery; optional Vault/XP/item costs; public API and events; in-server self-test; Gradle build, scripts and CI.

### Fixed during in-game testing

- Schematics using `structure_void` as a "keep the terrain" marker were rejected as restricted blocks. Structure void
  is never placed or excavated, so the security scan now skips it.
- A preview started without a block under the crosshair (for example aiming beyond the interaction range) used the
  player's own position as the target and could build on top of the player. It now waits and asks the player to
  aim at a block; nothing is validated or confirmable until a target exists.
- The console could not run the self-test because its permission defaulted to false.

### Added

- GPL-3.0-only license.
- Deployments are refused while a player or protected entity (armor stands, item frames, paintings, vehicles, tamed,
  named and villager mobs by default) stands in a cell that would be modified; re-checked right before building.
- Layered (bottom-to-top) construction mode with optional particle effects.
- Optional entity pasting (armor stands, item frames, glow item frames, paintings by default), with protection checks
  (`ProtectionAction.ENTITY_PLACE`) and removal of pasted entities on rollback.
- Protection adapters for GriefPrevention, Lands, Towny, Residence, BentoBox and GriefDefender.
- PlaceholderAPI expansion (`%schemfoundry_...%`) and a paginated blueprint library GUI (`/sf library`).
- Per-stage deployment timings in the journal and `/sf admin benchmark confirm`.
- Spigot-compatible text and chunk loading (MiniMessage bundled and relocated); SchemFoundry disables itself with a
  clear message when FAWE is installed but not working.
- Test-only fault injection via JVM properties, used to verify refunds after failed builds and crashes.

### Changed

- Uses FAWE's non-deprecated `EditSession.setBlock(int, int, int, block)`.
