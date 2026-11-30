# Underground excavation and collision rules

When a placement excavates (custom-Y or bedrock mode on an excavating blueprint), the **entire** schematic volume
is cleared, including the air that forms rooms and hallways, before the structure is pasted. Optional
`excavation.additional-clearance` widens the cleared volume on the sides and top; those cells go through exactly
the same validation.

## Per-position classification

Every position the deployment touches is checked against the current world:

| Current block | Excavating policy (`EXCAVATE_ALLOWED_TERRAIN`) | Strict policy (`STRICT`) |
|---|---|---|
| Air / cave air | placed (or nothing to do) | placed |
| `excavation.replaceable-materials` (grass, snow, …) | allowed | allowed |
| `excavation.allowed-materials` (stone, deepslate, dirt, …) | allowed | **collision** |
| Anything else (ores, planks, player builds, …) | **denied** | **denied** |
| Bedrock | always denied | always denied |
| Containers (chests, barrels, shulkers, hoppers, furnaces, …) | denied (`protect-containers`) | denied |
| Sensitive blocks (spawners, command/structure blocks, beacons, portals, beds, signs, banners, heads, …) | denied (`protect-sensitive-blocks`) | denied |
| Water / lava inside the volume | denied (`fluid-policy: REJECT`) | denied |

Material alone cannot prove a block is natural terrain, so anything not explicitly allowed is refused and land
protection plugins are consulted separately (see [PROTECTION_INTEGRATIONS.md](PROTECTION_INTEGRATIONS.md)).

Outside the volume:

- a fluid next to any position that will be open (air or a non-solid block) after deployment → `FLUID_EXPOSURE`;
- sand, gravel, concrete powder, anvils, … directly above an open top position → `GRAVITY`.

Unloaded or unknown positions fail closed (`UNLOADED`). `excavation.max-affected-blocks` (and the per-blueprint
limit) caps the number of removed blocks.

## Staged construction

`construction.mode: LAYERED` (globally or per blueprint) builds bottom to top, one schematic layer per step, with
`layer-delay-ticks` between layers and optional orange particles along each new layer. Excavation still happens in one
step first. Each layer is journaled, so a crash mid-build is recovered exactly like an instant paste. Make sure
`deployment.max-duration-seconds` covers `layers x layer-delay-ticks / 20` seconds.

## No mining exploits

Excavation writes air with a FAWE EditSession. It never fires block-break events, never drops items, never awards
experience and never puts blocks in an inventory. `suppress-drops` / `suppress-mining-xp` cannot be turned off.
There is no refund-of-terrain mechanic.

## Physics

FAWE's default side-effect handling is used for the edit itself. Rather than disabling physics, SchemFoundry
refuses placements that would expose fluids or unsupported gravity blocks, and verifies the paste afterwards.
Blocks inside the schematic itself (for example sand placed over air in the schematic) behave as they would after a
normal FAWE paste.

## Block entities in the world

Containers and other block entities are protected from excavation by default. The pre-deployment recovery
snapshot stores full block-entity data (inventories, signs, spawner data), so a rollback restores them.

## Keeping terrain with structure void

`structure_void` cells in a schematic mean "leave the world as it is". They are never excavated or placed, and the
schematic security scan ignores them. Use them to bury a build without opening a pit above it: for example,
fill everything except a 1x1 ladder shaft above an underground base with structure void.
