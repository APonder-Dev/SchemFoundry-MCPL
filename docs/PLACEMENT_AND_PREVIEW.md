# Placement and preview

## Placement modes

| Mode | Base Y | Excavates by default |
|---|---|---|
| `SURFACE` | One above the supporting surface of the whole footprint | No (`placement.surface.excavation: false`) |
| `CUSTOM_Y` | Exactly the Y you choose (`/sf y -55`) — the Y of the blueprint's base anchor | Yes, if the blueprint allows excavation and `placement.custom-y.allow-underground` |
| `BEDROCK` | Directly above the highest block of the lower bedrock floor under the footprint | Yes, if the blueprint allows excavation |

**Surface.** Every footprint column is sampled (leaves are ignored as support). The base uses
`placement.surface.alignment` (`HIGHEST` default, `LOWEST`, `AVERAGE`). Placement is denied if the terrain varies
by more than `max-height-variance` blocks or fewer than `min-support-ratio` of the columns have a solid block
directly below the base.

**Bedrock.** Only the lowest `placement.bedrock.scan-height` layers above the world minimum are searched, so the
Nether roof is never mistaken for the floor. On uneven bedrock the base is placed above the *highest* bedrock
block, so bedrock is never replaced. With `require-valid-foundation` every column must have a solid block directly
below the base. Worlds or footprints without a lower bedrock floor (for example the End) are denied.

Changing position, Y, mode or rotation always produces a new plan that is validated from scratch; the old result
is never shown as valid for the new destination.

## World height

The full transformed volume (including any configured clearance) must satisfy
`minY >= world.getMinHeight()` and `maxY < world.getMaxHeight()` (the maximum is exclusive). Builds are never
truncated; the denial message states the needed and the allowed Y range. The world border is checked as well.

## One plan for everything

A schematic is rotated once per rotation into an immutable *placement template* (cells relative to the anchor).
Every destination is a translation of that template, and the same template is used by the wireframe bounds, the
ghost preview, validation, the recovery snapshot, excavation, paste, verification and rollback. Block states
(stairs, doors, …) are rotated with FAWE's own transform; a unit test proves the position math equals FAWE's
`AffineTransform.rotateY(-degrees)`.

## Validation pipeline

1. *Worker thread:* build or fetch the rotated template.
2. *Main thread:* world/mode restrictions, world border, chunk count; capture `ChunkSnapshot`s (unloaded chunks
   are loaded asynchronously by Paper, ungenerated ones are reported as unloaded).
3. *Worker thread:* surface/bedrock elevation, height limits, and classification of **every** affected position
   (see [UNDERGROUND_EXCAVATION.md](UNDERGROUND_EXCAVATION.md)); region reservation conflicts.
4. *Main thread:* protection providers, API restrictions, `BlueprintPlacementValidateEvent`.

Validation only starts once the target has been stable for `preview.validate-delay-ticks`, and stale results are
discarded, so moving the camera does not rebuild plans continuously. Chunk snapshots are shared between validations
for `preview.snapshot-cache-ticks` (2 s). The cache is dropped, and affected previews re-validate, when players place
or break blocks, on explosions and pistons, and after SchemFoundry's own builds and rollbacks. Edits by other plugins
that fire no Bukkit events (for example WorldEdit `//set`) can take up to 2 s to appear in a preview. They can never
cause a wrong build: the deployment re-checks the area against a fresh snapshot right before the first block changes.

## Players and entities in the way

A deployment is refused while a player or protected entity overlaps a cell that will be modified (excavated or
written); otherwise they would be trapped or destroyed. The check runs during validation and again on the main thread
immediately before the first block changes. `collision.blocking-entities` controls what counts: `PLAYER`,
`ARMOR_STAND`, `HANGING` (item frames, paintings), `VEHICLE`, `TAMED`, `NAMED`, `VILLAGER`, `LIVING` (all mobs), or
exact entity type names. Wild mobs do not block by default. A player standing *on top of* an untouched area (for
example above a surface build that does not excavate) does not block.

## Wireframe preview (default)

Sent with `Player#spawnParticle`, so only the previewing player sees it. It draws the 12 edges and 8 corners of the
exact transformed bounds, footprint diagonals, a white arrow toward the schematic's front (its original north
side), a magenta anchor marker, and up to `max-conflict-markers` red markers at offending positions.

| Colour | Meaning |
|---|---|
| Green | The current plan passed every check |
| Red | The current plan is invalid (markers show why) |
| Yellow | Validation pending |
| Aqua | You are moving the placement (optional) |

Particle spacing grows automatically so one update never exceeds `max-particles-per-update`; points further than
`max-distance` are skipped. A single repeating task drives all sessions.

## Ghost preview (optional)

`/sf previewmode ghost` sends client-only block changes (`Player#sendBlockChange`) for the validated plan. The
server world, collision and physics are never touched.

| Style | Shows |
|---|---|
| `ACCURATE` | Every placed block with its real state |
| `SIMPLIFIED` (default) | Only the outer hull of the structure |
| `LAYER` | One schematic layer (`/sf layer n\|up\|down`) |
| `CUTAWAY` | Accurate blocks, plus terrain that will be excavated shown as air (disabled by default) |

Updates are diffed and limited to `ghost.updates-per-tick`; positions beyond `max-distance`, in unloaded chunks or
beyond `max-chunks` are skipped. If a plan exceeds `ghost.max-blocks` the preview falls back to the wireframe.
Restoration always re-sends the block **currently** in the world, never a cached copy, on cancel, confirm, mode
switch, teleport, world change and plugin shutdown; the fake set is periodically re-sent because clients drop it
when chunks reload. Vanilla clients cannot render arbitrary blocks translucently, so the ghost is opaque.

## Confirmation

The confirmation screen shows blueprint, mode, world, position, rotation, dimensions, Y range, excavation /
placement / replacement counts, protection and collision status, blueprint item consumption and costs — all from
the validated plan. The CONFIRM button is bound to that plan's id; if anything changed meanwhile the click is
refused and you must confirm again.

## Sessions end when

You cancel, confirm, change world, log out, drop/move the blueprint item away, stay inactive for
`inactivity-timeout-seconds`, exceed `session-timeout-seconds`, or the plugin shuts down.
