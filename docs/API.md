# Developer API

The API classes ship inside the plugin jar and as a compile-only artifact (`api/build/libs/api-<version>.jar`,
`./gradlew :api:publishToMavenLocal` → `dev.aponder.schemfoundry:schemfoundry-api`).

```kotlin
dependencies { compileOnly("dev.aponder.schemfoundry:schemfoundry-api:1.0.0-SNAPSHOT") }
```

```yaml
# plugin.yml
softdepend: [SchemFoundry]
```

```java
SchemFoundryApi api = SchemFoundryProvider.get(); // or Bukkit ServicesManager
```

## SchemFoundryApi

| Method | Notes |
|---|---|
| `blueprints()`, `blueprint(id)` | Read-only `BlueprintInfo` |
| `issueBlueprint(id, amount, owner)` | Creates ledger records and signed items |
| `startPreview(player)` | Uses the blueprint in the main hand; same checks as a right-click |
| `activePlacement(player)` | Immutable `PlacementView` snapshot (anchor, bounds, mode, rotation, report) |
| `registerProtectionProvider` / `unregisterProtectionProvider` | Add land checks (see PROTECTION_INTEGRATIONS.md) |
| `registerRestriction` / `unregisterRestriction` | Extra rules evaluated during validation |
| `requestDeployment(player)` | Same as the player confirming; full revalidation and transaction path |
| `deployment(id)`, `history(limit)` | Immutable `DeploymentView` records (`history` is thread-safe) |

Call everything on the main thread unless stated. No API method skips validation, protection, the ledger or the
journal, and internal mutable state is never exposed.

Protection providers receive `ProtectionAction.ENTITY_PLACE` positions for schematic entities in addition to
`BREAK`, `PLACE` and `REPLACE`.

## PlaceholderAPI

With PlaceholderAPI installed, `%schemfoundry_<name>%` is available (safe from any thread):

| Placeholder | Value |
|---|---|
| `previewing` | `true` / `false` |
| `session_blueprint`, `session_mode`, `session_rotation` | current preview |
| `session_status` | `valid` / `invalid` / `pending` / `none` |
| `session_reason` | first validation problem, if invalid |
| `active_deployments`, `pending` | deployments in progress, queued deliveries/refunds |
| `blueprints` | number of registered blueprints |
| `uses_<blueprint>`, `cooldown_<blueprint>` | the player's completed uses, seconds of cooldown left |

## Events

All events are synchronous on the main thread.

| Event | Cancellable | When |
|---|---|---|
| `BlueprintPreviewStartEvent` | yes | Before a session starts |
| `BlueprintPreviewEndEvent` | no | Session ended (reason: CANCELLED, CONFIRMED, TIMEOUT, QUIT, WORLD_CHANGE, ITEM_REMOVED, SHUTDOWN, REPLACED) |
| `BlueprintPlacementValidateEvent` | `deny(reason)` | After built-in checks passed; can only add a denial |
| `BlueprintPlacementConfirmEvent` | yes | Player confirmed, before anything is reserved |
| `BlueprintDeploymentStartEvent` | yes | Token and region reserved, before the snapshot; cancel releases them |
| `BlueprintExcavationStartEvent` | yes | After the snapshot and final protection check, immediately before the first change |
| `BlueprintDeploymentCompleteEvent` | no | Committed |
| `BlueprintDeploymentFailEvent` | no | Cancelled, rolled back or recovery required |
| `BlueprintRollbackEvent` | no | A rollback finished (restored and conflict counts) |
