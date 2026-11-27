# Human playtest checklist (DrugRun, Paper 26.3)

The automated bots verify logic and server state, but they cannot judge what the client shows. This checklist is
what a person should look at with a normal Minecraft 26.3 client. Allow about 20 minutes. Use a world you don't
mind building in (blueprints change the world; admins can roll back with `/sf admin rollback <id> confirm`).

Setup (console): `sf give <you> example_cabin 2` and `sf give <you> example_bunker 2`.

## Preview

- [ ] Right-click the cabin blueprint while looking at the ground. A green box appears at the crosshair and
      follows it in real time; the action bar says "Placement valid".
- [ ] The **white arrow** points out of the cabin's front (door side); a **magenta marker** stands at the anchor.
- [ ] Left-click: the box rotates 90° and the arrow turns with it.
- [ ] Look at a steep hillside: the box turns **red**, red markers show the problem, the action bar explains it.
- [ ] While moving, the box is **aqua/yellow** and only turns green once you stop: never green for an old spot.
- [ ] Other players standing nearby do **not** see your box.
- [ ] Aim at the sky (nothing in range): the action bar asks you to look at a block.

## Ghost preview

- [ ] `/sf previewmode ghost`: the cabin's outer walls appear as real-looking blocks, only for you.
- [ ] `/sf ghoststyle accurate`, then `/sf ghoststyle layer` and `/sf layer up` a few times: one layer at a time.
- [ ] Walk into a ghost wall: you walk through it (it is not real). Break a block under it: nothing odd happens.
- [ ] `/sf cancel`: every ghost block disappears and the real terrain is back (no leftover "phantom" blocks,
      also after flying away and back).

## Confirm and build

- [ ] Right-click: the confirmation screen opens. Check the numbers look plausible (size 7×5×7, position, rotation,
      blocks to place, cost "none").
- [ ] Click **CANCEL**: nothing is built, the blueprint stays in your inventory.
- [ ] Confirm again and click **CONFIRM**: the cabin appears, the chat says "completed", the blueprint is gone.
- [ ] The door, stairs and windows face the way the arrow pointed.
- [ ] Stand inside the area of a new preview: it refuses ("A player or protected entity is inside the build
      area").

## Underground

- [ ] Bunker blueprint, `/sf y -40` somewhere below your feet, confirm. Dig down: the bunker sits in a clean
      excavated hole, rooms are open air, no stone left inside, no items dropped, no XP gained.
- [ ] `/sf mode bedrock`: the box drops to just above bedrock; it never replaces bedrock.

## Factions and money (on DrugRun)

- [ ] Try to preview inside another faction's claim: red, "land claimed by <faction>".
- [ ] If a blueprint has a cost: the confirmation screen shows it, your balance drops only after it builds.

## Library and admin

- [ ] `/sf library`: blueprint list with size, modes, uses, cost; arrows page through; clicking (admin) gives one.
- [ ] `/sf admin history`, `/sf admin inspect <id>`, `/sf admin rollback <id> confirm`: the area returns to how it
      was.

Report anything that looks wrong with a screenshot and the output of `/sf status`.
