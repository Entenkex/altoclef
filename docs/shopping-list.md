# Shopping list (roadmap step 4)

Status: **4a built** (planner + `@plan`), **4b built** (`@get` works through the plan, sections 8–10; checked in game, see section 10).
4a in game (1.21.1, 2026-11-29): `@plancheck`
657 of 666 fine, `@plan` diamond / iron tools / wooden pickaxe as expected. The 9 others led to section 7; after the fixes 667 of 667
fine, `@get torch` from coal. **Open:** a placed station nearby in game.
**4c and 4d built** (sections 11 and 15; 4d checked in game, `@plancheck` open, 4c open). Branch `feature/shopping-list`.

Since P2 of `docs/procurement.md` the plan chooses between several ways (offers), and mining and crafting steps run their own process; sections 8 and 11
still hold otherwise.

## 1. Why

`@get` works on demand: `CollectRecipeCataloguedResourcesTask` looks at one recipe, every tick, and returns the first
missing item. Nobody knows the whole demand, so:
- items are counted twice: sticks and planks of one recipe are checked separately, the planks turned into sticks are missing afterwards;
- the same raw material is fetched in several trips (`CataloguedResourceTask` only merges crafting and smithing tasks of
  the top level, never mining);
- a missing pickaxe is noticed at the ore.

## 2. Steps

| Step | Content | Behaviour |
|---|---|---|
| 4a ✓ | Planner, `@plan`, `@plancheck` | unchanged |
| 4b ✓ | `@get` carries out the plan and plans anew when the inventory changes; setting to switch it off for comparison | new |
| 4c ✓ | Order by pickaxe level, dimension and distance; pick up what is needed and close by (coal while mining iron) | new |
| 4d ✓ | Variant task (2.4c), see section 15. Armor: moved to the TODO ("Fleeing and gear") | new |

## 3. Parts

Package `adris.altoclef.planning`, Minecraft-free like `recipes/`.

| Class | What |
|---|---|
| `ResourceInfo` | What the planner knows about a catalogue entry: items, kind, pickaxe level, dimension, inputs, tools, station |
| `ShoppingPlanner` | Goals + inventory + stations nearby → `ShoppingPlan` |
| `ShoppingPlan` | Steps in a workable order, `raw()` (what to collect), `check()` (plays the plan through), problems |
| `util/ShoppingPlans` | Boundary to the game: inventory (with open crafting grids), fuel settings, placed stations nearby |
| `StationCosts` | Walk to a table / furnace or make a new one; same numbers for planner and container tasks |
| `CollectOrder` | What to collect first, detours (4c, Minecraft-free) |
| `PlanProgress` | Which step to work on while the plan is made anew (4b, Minecraft-free) |
| `tasks/ShoppingListTask` | Carries out the plan (4b) |
| `PlanCommand`, `PlanCheckCommand` | `@plan <item> [count]`, `@plan [a, b 3]`; `@plancheck` |

The information comes from the catalogue: `TaskCatalogue.resourceInfos()`. The helpers (`mine`, `crafted`, `smelted`,
`smith`, `mob`, `shear`, `crop`) set it themselves. Entries with a task of their own (`simple(...)`) are `OTHER` unless
they say otherwise:
- `.plannedAs(Kind.CRAFT)`: its own task, but for the planner a recipe (planks, sticks, beds, iron ingot as SMELT);
- `.planned(Kind.MINE, requirement)`: needs a pickaxe (cobblestone, obsidian);
- `.uses("bucket")`: used up per item; `.needsTool("shears")`: needed, not used up; `.needsStation(...)`.

These only inform the planner, the tasks don't change. **A new entry with its own task needs one of these** if it has
prerequisites, otherwise the plan shows it as a single step without any.

## 4. How it plans

Recursive and greedy, `ShoppingPlanner.Run`:
1. **Goals**: first everything that is already there is set aside, so that one goal doesn't use up another one. A goal
   means "this many in the inventory", as in `@get`.
2. **Need**: take from the stock (all allowed items together, e.g. oak and birch planks), make only what is missing.
   What is made too much (4 sticks, 2 needed) stays in the stock for later.
3. **CRAFT / SMELT**: one recipe, chosen by `RecipeRegistry.choose` as today, ingredients mapped by the same
   `IngredientResolver` (which prefers the alternative with the fewest crafting steps, `CraftDepth`). Not allowed: recipes whose ingredients are being made right now (ingot ↔ block).
   Multi-item entries ("any bed") use the recipe of all variants united per slot.
4. **Others**: pickaxe first, then tools, inputs, station, then the step itself.
5. **Stations** are placed once (the block is used up) and used by all later steps. A station nearby costs nothing.
6. **Pickaxes and tools** are not used up. The best pickaxe is never used as an ingredient, except for smithing.
7. **Fuel**: coal / charcoal from the inventory, then coal, counted over all smelting steps (leftover heat included).
8. **Merging**: steps that do the same work are combined into the earliest one, if the plan still works out when it is
   played through. What the later one needs to be collected first is moved along. This makes one iron trip out of "3 for the pickaxe" and later "3 for the bucket".

Whatever can't be worked out becomes an `UNKNOWN` step plus a line in `problems()`; the rest is planned anyway.
In the end every plan is played through once more (`check`); if that fails, it is a problem too (a planner bug).

## 5. Limits (4a)

- **Variants**: what is collected ("any wool") counts as the right colour; if it isn't, the next plan collects more (section 15).
- **Greedy**: one recipe for the whole amount; no comparison of ways (iron from a chest, obsidian by casting).
- **Dimensions** are shown, but a portal (obsidian, flint and steel) is not planned.
- **Not in the plan**: shovels / axes / swords, armor, inventory space (food and durability: `docs/procurement.md` 4.11, 4.12).
- **Chance**: flint from gravel, mob drops etc. are one step with a count; the task knows how often it has to try.
- **Fuel**: "burn everything" (`limitFuelsToSupportedFuels` off) is not used, planks may be needed for something else.
  `CollectFuelTask` collects one smelt more than needed, so it may fetch one coal more than planned.
- **Stations**: "nearby" is a walking estimate (`StationCosts`), not a path. A placed table counts as
  used up, so `@plan [wooden_pickaxe, crafting_table]` makes two.
- Smoker, blast furnace, stonecutter are not used (as today).

## 6. Tests

`ShoppingPlannerTest`: shipped fallback recipes + a small catalogue. Every plan is played through with `check`.
The real catalogue needs the running game (Minecraft's registries don't start in a unit test): **`@plancheck`** plans
every entry from an empty inventory and writes `altoclef/plan_check.txt`. Run it after changing the catalogue.

To check in game: `@plancheck`; `@plan diamond` with an empty inventory, then with a stone pickaxe;
`@plan [iron_pickaxe, iron_sword, bucket]` (one iron step: 8); next to a crafting table (no table in the plan).

## 7. Found by `@plancheck` (2026-11-29)

All three came from `IngredientResolver`, which took the alphabetically first alternative. `@get` uses it too:
- slabs of sandstone / red sandstone / quartz from the chiseled block, which is made from the slab (a circle, 9 entries);
- torches from charcoal, smelted with the coal that could have been used directly;
- charcoal from acacia logs (no catalogue entry for "any log that burns").

Fixed: alternatives are chosen by crafting steps from raw materials (`CraftDepth`), new entry `overworld_log`.
Still open: suspicious stew takes the first flower (allium); `stripped_logs` shows neither the axe nor the log.

## 8. Carrying it out (4b)

`@get` → `ShoppingListTask.getItems`: the shopping list if the plan is complete and `core.useShoppingList` is on (default),
otherwise the plain catalogue task as before. Nothing else uses it: `BeatMinecraftTask` and all other tasks are unchanged.

- **A step** is the catalogue task for its entry with a total: what is in the inventory + what the step brings. The
  tasks themselves are unchanged, so if a step lacks something (wrong wool colours, a table out of reach), they get it as before.
- **The plan is made anew** when a step is finished, and every 5 ticks while one is running (under 1 ms), but not while a
  container is open or something is on the cursor. `PlanProgress` decides:
  - step finished, the new plan goes on with one of the planned steps → at once;
  - step finished, the new plan starts with something unexpected → only if it stays that way for 20 ticks;
  - step running, the new plan also works out if it is finished first → it is finished (all 8 iron, even if 3 are enough for now);
  - step running, the new plan starts with something else (tool broken, death, items picked up) → also after 20 ticks.
    Reason: items are missing from the inventory for a moment while they are moved (2 ticks "lost" pickaxe, `@get torch` 2026-11-29);
  - smelting and smithing are never interrupted by the plan: what is in the furnace isn't in the inventory.
- **Stations** nearby are looked up when a step ends and kept while it runs, else walking away from the table would change the plan.
  A station just used counts as there even if the block scanner hasn't seen it yet.
- **Protected**: everything planned except throwaway blocks (the bot may bridge with its cobblestone and gets new one).
- **Falling back** to the plain task: plan incomplete, a step fails, or nothing left to do for 100 ticks without the goal
  being reached. Logged as `plan_fallback`; every step as `plan_step` (with inputs and what is left to collect).

Known: the furnace's leftover heat is forgotten between two plans, so one more coal may be collected than `@plan` showed.

To check in game: `@get iron_pickaxe` from nothing (one wood, one stone, one iron trip), `@get [iron_pickaxe, iron_sword, bucket]`
(iron once), eating / fighting in between (goes on with the same step), dying (starts over). Compare with
`@set useShoppingList false`.

## 9. First runs (2026-11-29 13:37, 1.21.1) and what changed

| | with the list | without |
|---|---|---|
| `@get iron_pickaxe` | 2:23 | 2:33 |
| `@get [iron_pickaxe, iron_sword, bucket]` | **5:40** | 3:29 |

(one run each, same world, different ores and stations: rough)

- **The iron trip fell apart**: with 3 of 8 iron the new plan smelted those for the pickaxe and put the other 5 behind it, then
  again with 2 of 5: three trips, three smelts. Fixed twice: a running step is finished if the plan works out that way, and merging
  moves what has to be collected in front (so the plan is the same whether the first part is there or not).
- **Climb out of the cave for a furnace** (44 s, 24 blocks up, although the furnace there was used afterwards): a table
  within 40 blocks was always walked to, height didn't count, and a new furnace was nearly free with 9 cobblestone although it needs
  a table. Now `StationCosts`: height costs extra, a table in the inventory is placed instead of walking far, a new furnace includes
  the way to a table. **All tasks that use tables and furnaces are affected, also `@gamer`.**
- **A table comes along** on trips: first by making one more beforehand, now by taking the own one along (section 10).

Whole runs are now simulated in `ShoppingPlannerTest` (`wholeRun...`): collected piece by piece, planned anew each time, away from all
stations after an ore trip. With the fixes switched off these tests fail like the real run did.

Second run (14:05, list only, new place): 4:08 for the three iron things, iron and smelting once. Two more things from it:
- **The table to take along dropped out**: at 3 of 4 logs the rest was covered, and "no wood only for the table" removed it. Then the
  bot went for a log out of the cave. Now the decision is kept until the first trip (still used for found tables, section 10).
- **Height weighs more than length** (`StationCosts.walk`). Measured over 12 walks to tables / furnaces: about 5 ticks per block to the
  side, 10 to 30 per block up. Up: 15 extra per block, down: 6, the first 4 blocks are free. Without wood a new table counts as
  450 (the wood is usually up there too), so the bot climbs to the table, not to a tree first.

## 10. Taking tables and furnaces along

Idea from `BeatMinecraftTask` ("portable crafting table", `rePickupCraftingTable` / `rePickupFurnace`): break the station after
use and place it again where it is needed. Costs no wood or stone, works for every further trip and for the furnace too.

`ShoppingListTask.takeStationAlong`: when a trip starts (`Step.isTrip`: ore, mobs, special tasks) and a station is needed again
afterwards, `TakeBlockAlongTask` breaks exactly that block and picks it up. Setting `core.takeStationsAlong` (default off).
- **Any station close by**, like the speedrun, which would be somebody else's on a server: off by default, `areasToProtect` stays (section 14).
- Only if the way back costs at most 100 (`StationCosts`), and a furnace only with a pickaxe.
- **A found table** stays; then the plan makes one to take along (kept until the first trip, afterwards only if the wood is there).
- Failing or 20 s without success: the trip starts without it.

The speedrun also blacklists all other tables while it carries one, so that none is walked to. Not needed here:
`StationCosts` places the one in the inventory if the other one is further than about 17 blocks.

In game (2026-11-29, 15:34, 1.21.1): `@get [iron_pickaxe, iron_sword, bucket]` in **3:05**, the table came along and was placed at
the iron, every step once, no fallback. Then `@get [diamond_pickaxe, bucket]` in 1:45 (wood and a table first, table
placed at Y 5 next to the diamonds). Without the list at another place 3:10: about 80 s of each is smelting, so the rest is down to the
place (here the iron was close, there two fights). Compare at the same place and with longer goals before
concluding anything. Not seen yet: a furnace taken along, a found table, dying on the way.

## 11. Order and detours (4c), which block to mine

**Order.** When a step ends and the plan goes on with collecting, everything that could be collected right now (`readyToCollect`: pickaxe
there, uses nothing up, right dimension) is compared, the closest goes first; the planned one has a small bonus. Unknown places
count as infinitely far, so without any knowledge the order of the plan stays. Only between steps, a running one isn't turned around.

**Detours.** While something is mined, every 20 ticks: is there something else from the list within a walking cost of 30 (about 8
blocks, height counts) and, by Baritone's estimate, at most 60 ticks away? Then that vein first, only as much as is there, and then on with the old step. Each block once, at
most 20 s.

**Dimensions**: steps for another dimension aren't pulled forward. The order across dimensions (all nether things in
one go) and the way there are still open.

**Which block** (TODO step 12, all tasks that mine, `@gamer` too; setting `core.chooseBlockByTime`). Before: the nearest by a straight
line, so ore behind 20 blocks of stone won against ore 25 blocks along a cave. Now:
- `MineTargets` starts for the nearest one at once; `PathEstimate` asks **Baritone's own path finder** (`AStarPathFinder` with a
  `GoalComposite` over the nearest blocks, 3 per vein, up to 16) which is reached soonest. Nothing is walked, it runs on its own
  thread (0.4 s, at most 1.2 s per path) and knows tools, placing, lava and falls with the costs Baritone walks with.
- `TargetChoice`: changed only if the other one is at least 25 % and 40 ticks better, or the current one isn't reached at all.
- Again every 100 ticks or with a new block; not within 5 blocks. A result is dropped if the bot moved on by 12 blocks.
- Logged: `mine_target` (both estimates, distances, time of the search), `mine_done` (estimate against real ticks).

Considered and dropped: a search of our own over the blocks. Baritone's public API only estimates the running path
(`estimatedTicksToGoal`, `ticksRemainingInSegment`); the path finder itself isn't part of the API, its constructor differs between
Baritone builds (`//#if` in `PathEstimate`; the build for 1.21 is an old one).

To check in game: `@get [iron_pickaxe, iron_sword, bucket]` in a cave (coal on the way; `mine_target` changes make sense; no turning
back and forth), frame rate while mining, `mine_done` estimate against reality. Compare with `@set chooseBlockByTime false`.

## 12. First runs with 4c (2026-11-29 16:05) and what changed

`@get [iron_pickaxe, iron_sword, bucket]` 3:23, then `@get [diamond_pickaxe, bucket]` 2:19, then (block choice off) stopped after 4:02, going in
circles. The path finder's estimates were good (estimate → real ticks): 697 → 689, 432 → 458, 157 → 212, 67 → 81, 42 → 54. The rest was not:
- **Back and forth between the table and the wood** until stopped: "walk 100 blocks to a table" and "find wood for a new one" cost
  about the same and swapped places with every few steps (in small at the first table, too: place / walk / place / walk). Now
  `StationCosts.preferWalking`: once decided, the other one has to be clearly better.
- **The own table was broken** to place the furnace in a narrow cave, the item was lost. One that is gone is forgotten by the plan (the protection of own
  stations built then is gone again, section 14).
- **After a detour** the plan went on with the next thing for which 3 of 8 iron were enough (table, furnace, take the table along, 100
  ticks). Now the interrupted step goes on.
- **Detours by distance**: 6 blocks took 286 ticks. Now Baritone's estimate decides (60 ticks).
- **One block per vein** as candidate: the top of a tree out of reach → another tree 20 blocks away. Now 3 per vein.
- **Around the vein instead of into it**: at the first iron the bot stood on the ore, the drop below was too deep, it ran away (67 ticks),
  twice, then went down for the first drop and did the rest from below. Now a block that can be mined from where the bot stands
  (5 blocks, in reach and in sight, not a dangerous one under its feet) is taken at once without looking for a way, also in passing,
  and drops wait until then, unless they are all that is needed (`MineTargets.findDirect`, `DropOrMine.mineFirst`).

## 13. Run of 2026-11-29 16:32

`@get [iron_pickaxe, iron_sword, bucket]` in 4:00, every step once, no back and forth, no fights. Mining veins from one place works (5 iron in
116 ticks, then picked up). Estimates: 373 → 384, 451 → 480. Two mistakes, about 35 s:
- **The table was left behind**: coal close by came first, so the first step was no trip; when the iron trip started the table was already too
  far away. In the cave a log had to be found (546 ticks). Now `takeAlong` looks ahead: a trip before the next use.
- **A second log** while the table placed a moment ago was being opened: in the plan it was neither in the inventory nor standing.
  Now a station that has just been placed counts (the placing was possibly refused by the server, the table was in the
  inventory again afterwards).

## 14. Runs of 2026-11-29 20:59 and 22:00: simplified again

20:59: 3:57 and 1:41 (iron things, diamond pickaxe). 22:00: 4:07 and 0:40. Estimates stay good.
- **Taken along too eagerly** (86 to 151 ticks each, also for a few blocks; a second table although one was in the inventory). Now only if the trip leads away
  (about 25 blocks, less up or down) and none is in the inventory.
- **No ownership of the bot's own stations any more** (where it placed them, protecting them): the furnace stood on the table, the bot on the furnace, and it
  wasn't allowed to dig, 2 × 121 ticks. Ownership belongs to protected areas and other players. So `takeStationsAlong` takes any station close by; **default off**,
  on for singleplayer and speedruns.
- **Ran from one mob three times** with 20 health (an ore estimated at 137 ticks took 834): without sword and armor the fighting value was 0. Now `LoneFight`:
  a single grown up zombie with empty hands is fought from `defense.loneFightHealth` (12) on, until 10. Anything else as before.

From here on: what runs show is collected in the TODO, no rule per run.

## 15. Any of several items (4d, TODO 2.4c)

"Any bed", "any stairs": recipes laid out the same way that differ in one material, which has to be the same within a craft.
`recipes/VariantFamily` works that out from the recipes: variants, material, amount, and what becomes the material in one
slot (log → planks; not dyeing). New woods need no code, only an entry in the catalogue list.
- **Task** (`CraftVariantTask`): collect any material until all that is missing can be made, then make the variant there is most
  material for, stay with it, make planks from the logs of that wood first. Without recipes in this version it fails (hanging
  signs threw an exception before 1.19).
- **Planner**: each variant as often as its material is there, the rest from the one there is most of; other colours / woods are left
  alone. Own planks are planned by name (`oak_planks`), else the planks step may use the wrong log. One per craft (buttons): any mix.
- **What to collect** (`IngredientResolver.anyOf`): the catalogue entry that covers most of the materials, also if it collects others
  ("planks" for boats, though there is no crimson boat; the planner took acacia planks for that).
