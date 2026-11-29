# Shopping list (roadmap step 4)

Status: **4a built** (planner + `@plan`), **4b built** (`@get` works through the plan, sections 8–10; checked in game, see section 10).
4a in game (1.21.1, 2026-11-29): `@plancheck`
657 of 666 fine, `@plan` diamond / iron tools / wooden pickaxe as expected. The 9 others led to section 7; after the fixes 667 of 667
fine, `@get torch` from coal. **Open:** a placed station nearby in game.
4c and 4d open. Branch `feature/shopping-list`.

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
| 4c | Order by pickaxe level, dimension and distance; pick up what is needed and close by (coal while mining iron) | new |
| 4d | Armor as a prerequisite for combat targets; then the variant task (2.4c) | new |

## 3. Parts

Package `adris.altoclef.planning`, Minecraft-free like `recipes/`.

| Class | What |
|---|---|
| `ResourceInfo` | What the planner knows about a catalogue entry: items, kind, pickaxe level, dimension, inputs, tools, station |
| `ShoppingPlanner` | Goals + inventory + stations nearby → `ShoppingPlan` |
| `ShoppingPlan` | Steps in a workable order, `raw()` (what to collect), `check()` (plays the plan through), problems |
| `util/ShoppingPlans` | Boundary to the game: inventory (with open crafting grids), fuel settings, placed stations nearby |
| `StationCosts` | Walk to a table / furnace or make a new one; same numbers for planner and container tasks |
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

- **Variants**: "any bed" counts 3 wool of any colour, "any stairs" any planks. Two white and one black wool look like
  enough. Needs the variant task (2.4c).
- **Greedy**: one recipe for the whole amount; no comparison of ways (iron from a chest, obsidian by casting).
- **Dimensions** are shown, but a portal (obsidian, flint and steel) is not planned.
- **Not in the plan**: shovels / axes / swords, food, armor, durability (one pickaxe for 64 diamonds), inventory space.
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
afterwards, `TakeBlockAlongTask` breaks exactly that block and picks it up. Setting `core.takeStationsAlong` (default on).
- **Only stations placed for this list** (one less in the inventory after the step that used it). The speedrun takes any table
  within reach; on a server or in a base that would be somebody else's.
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
