# Commands and permissions

`/schemfoundry` — alias `/sf`.

## Player controls (holding the blueprint item)

| Input | Action |
|---|---|
| Right-click (not previewing) | Start a preview session |
| Look around | Move the placement target (crosshair, up to `preview.interaction-range`) |
| Left-click | Rotate 90° clockwise |
| Right-click | Open the confirmation screen (only when the current placement is validated) |
| Sneak + right-click | Cycle placement mode (surface → custom Y → bedrock) |
| Sneak + left-click | Cancel the preview |

Clicks are only intercepted while holding a blueprint item. Blueprint items can never be placed as blocks,
break blocks, or be used in crafting.

## Player commands

| Command | Description |
|---|---|
| `/sf help` | Help |
| `/sf list` | List blueprints |
| `/sf mode <surface\|customy\|bedrock>` | Set placement mode |
| `/sf y <y\|+n\|~n\|~-n>` | Set the base Y (switches to custom Y). `-55` is absolute; `+5`, `~5`, `~-5` are relative |
| `/sf rotate` | Rotate 90° |
| `/sf lock` | Freeze/unfreeze the target so you can walk around it |
| `/sf previewmode <wireframe\|ghost>` | Switch preview renderer |
| `/sf ghoststyle <accurate\|simplified\|layer\|cutaway>` | Ghost preview style |
| `/sf layer <n\|up\|down>` | Show one schematic layer (ghost layer style) |
| `/sf status` | Show position, size and validation details |
| `/sf confirm` | Open the confirmation screen |
| `/sf cancel` | Leave the preview |
| `/sf claim` | Collect blueprints/refunds that did not fit in your inventory |
| `/sf library` | Browse blueprints (`schemfoundry.library`, default true) |

## Administration

| Command | Permission | Description |
|---|---|---|
| `/sf give <player> <blueprint> [amount] [owner\|-]` | `schemfoundry.admin.give` | Issue new blueprint items (each gets its own ledger token). Overflow is queued, never dropped |
| `/sf admin reload` | `schemfoundry.admin.reload` | Reload config, messages and blueprints |
| `/sf admin register <id> <file.schem>` | `schemfoundry.admin.register` | Validate a schematic in `schematics/` and add a blueprint |
| `/sf admin unregister <id>` | `schemfoundry.admin.register` | Remove a blueprint definition (file is kept) |
| `/sf admin info <id>` | `schemfoundry.admin` | Dimensions, origin, anchor, hash, warnings |
| `/sf admin history [page]` | `schemfoundry.admin.history` | Deployment history |
| `/sf admin inspect <id>` | `schemfoundry.admin.history` | Full journal record incl. every state transition |
| `/sf admin rollback <id> confirm [force]` | `schemfoundry.admin.rollback` | Restore the area from the snapshot |
| `/sf admin recover <id> confirm [force]` | `schemfoundry.admin.recover` | Retry recovery of a failed deployment |
| `/sf admin purge` | `schemfoundry.admin.recover` | Delete snapshots past `recovery.retention-days` |
| `/sf admin revoke <token>` | `schemfoundry.admin.give` | Permanently invalidate a blueprint token |
| `/sf admin selftest confirm [world]` | console, or `schemfoundry.admin.selftest` | Destructive integration test (test servers only) |
| `/sf admin benchmark confirm [world]` | console, or `schemfoundry.admin.selftest` | Destructive near-limit performance measurement (test servers only) |

Deployment ids accept the 8-character prefix shown in history. Destructive commands require the literal
`confirm` argument and every administrative action is appended to `data/audit.log`.

## Permission nodes

| Node | Default | Notes |
|---|---|---|
| `schemfoundry.use` | true | Use blueprint items |
| `schemfoundry.preview` | true | Enter preview |
| `schemfoundry.preview.wireframe` / `.ghost` / `.layers` | true | Preview renderers |
| `schemfoundry.place` | true | Confirm deployments |
| `schemfoundry.place.surface` / `.customy` / `.bedrock` | true | Per-mode placement |
| `schemfoundry.place.underground` | true | Parent of `customy` + `bedrock` |
| `schemfoundry.rotate` | true | Rotate |
| `schemfoundry.admin` and `schemfoundry.admin.*` | op | Administration |
| `schemfoundry.admin.selftest` | false | Players need it explicitly; the console is always allowed |
| `schemfoundry.bypass.limits` | false | Bypass excavation-size, chunk-count, cooldown and usage limits only |
| `schemfoundry.bypass.protection` | false | Skips land checks **only if** `protection.allow-bypass-permission: true`; every use is audited |

No permission (including op and `schemfoundry.admin`) bypasses protected-block rules (bedrock, containers,
sensitive blocks) or the transaction journal. Blueprints may require an extra node through
`restrictions.permission`. Any permissions plugin (for example LuckPerms) works through Bukkit permissions.
