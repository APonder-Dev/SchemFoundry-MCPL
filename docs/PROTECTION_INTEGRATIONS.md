# Protection integrations

Every installed, applicable provider must ALLOW. A provider that throws, returns nothing, returns UNKNOWN (with
`protection.deny-unknown-results`), or is listed in `protection.required-providers` but missing, **denies** the
placement. If a protection plugin is installed but its adapter cannot be loaded (unsupported version), a fail-closed
provider is registered that denies everything and logs why. Plugins that are not installed are simply skipped.

Protection runs on the main thread during validation and **again immediately before the first block changes**
(using the exact cells captured in the recovery snapshot). External plugins cannot be locked, so a claim change
between that final check and the end of the paste (normally well under a second) is not detected.

Each check receives the exact positions grouped by action: `BREAK` (excavation), `PLACE` (into air) and `REPLACE`
(over an existing block). FAWE edits do not fire Bukkit block events, so these explicit checks are the only path.

## WorldGuard (7.0.x)

Positions are grouped by the set of regions containing them; for each group WorldGuard's own
`RegionQuery.testBuild` is evaluated with `BLOCK_BREAK` for removals, `BLOCK_PLACE` for placements and both for
replacements. That honours membership, ownership, priorities, flag inheritance, the global region and overlapping
regions exactly. WorldGuard's `/rg bypass` is ignored unless `providers.worldguard.respect-region-bypass: true`.

## FactionsUUID (4.x)

Each modified chunk's claim is checked with the faction permission system: `DESTROY` for removals, `BUILD` for
placements. Wilderness is allowed, safe zones and war zones are denied (configurable). Faction admin bypass is
ignored unless `respect-admin-bypass: true`.

FactionsUUID 4.x targets Minecraft 26.1.2+ and is compiled for Java 25, so this adapter is compiled separately
for Java 25 and loaded only when FactionsUUID is present. **Legacy FactionsUUID (`com.massivecraft.factions`, used on
1.20/1.21) is not supported**: if it is installed SchemFoundry registers a fail-closed provider and denies placements.

## KingdomsX (1.17.x)

Per chunk: unclaimed land is allowed (configurable); own-kingdom land requires the `BUILD` kingdom permission for the
player's rank; foreign land requires the owning kingdom to grant the `BUILD` relation attribute. Any kingdom
structure, turret or kingdom block inside the volume denies (`deny-structures`). Kingdoms admin mode is ignored
unless `respect-admin-mode: true`.

## GriefPrevention, Lands, Towny, Residence, BentoBox, GriefDefender

Each modified position is resolved to its claim, and every (claim, action) pair is checked once. Removing a block
needs "break" rights, writing one needs "place" rights, replacing needs both, and pasted entities need "place".

| Plugin (API version built against) | Rule | Unclaimed land |
|---|---|---|
| GriefPrevention 16.18 | `Build` trust in the claim or subdivision (`claim.checkPermission`) | allowed (`allow-wilderness`) |
| Lands 7.25 | `BLOCK_BREAK` / `BLOCK_PLACE` role flags of the land or sub-area | allowed (`allow-wilderness`) |
| Towny 0.103 | Towny's own cached BUILD / DESTROY decision (`PlayerCacheUtil`) | Towny's wilderness rules decide |
| Residence 6.0 | `destroy` / `place` flags, falling back to `build` like Residence does | allowed (`allow-unclaimed`) |
| BentoBox 2.7 | island `BREAK_BLOCKS` / `PLACE_BLOCKS` flags; only in BentoBox game worlds | denied (space between islands) |
| GriefDefender 2.1 API | claim owner or `BUILDER` trust (flag overrides are not evaluated) | allowed (`allow-wilderness`) |

These six adapters are compiled against the published APIs and unit-tested through a shared base class, but have
**not** been run against live installations of those plugins. Like every adapter they fail closed: an exception or an
incompatible version denies the placement. **ProtectionStones** protects land with WorldGuard regions, so it is
covered by the WorldGuard adapter.

## Custom providers

```java
SchemFoundryProvider.get().registerProtectionProvider(new ProtectionProvider() {
    public String id() { return "myclaims"; }
    public ProtectionResult check(Player player, ProtectionQuery q) {
        // q.forEach(ProtectionAction.BREAK, (x, y, z) -> ...); q.chunks(); q.bounds()
        return ProtectionResult.allow(id());
    }
});
```

Return `deny(...)` or `unknown(...)` whenever authorization cannot be established.

## Bypass

`schemfoundry.bypass.protection` only works when `protection.allow-bypass-permission: true` and is written to the
audit log on every use. `schemfoundry.admin` and op never bypass land protection.
