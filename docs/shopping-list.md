# Shopping list (roadmap step 4)

Status: **4a built** (planner + `@plan`, `@get` is not planned yet), unit tested. In game (1.21.1, 2026-11-29): `@plancheck`
657 of 666 fine, `@plan` diamond / iron tools / wooden pickaxe as expected. The 9 others led to section 7; after the fixes 667 of 667
fine. **Open:** a placed station nearby in game; `@get` itself with the fixed choice.
4b–4d open. Branch `feature/shopping-list`.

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
| 4b | `@get` carries out the plan and plans anew when the inventory changes; setting to switch it off for comparison | new |
| 4c | Order by pickaxe level, dimension and distance; pick up what is needed and close by (coal while mining iron) | new |
| 4d | Armor as a prerequisite for combat targets; then the variant task (2.4c) | new |

## 3. Parts

Package `adris.altoclef.planning`, Minecraft-free like `recipes/`.

| Class | What |
|---|---|
| `ResourceInfo` | What the planner knows about a catalogue entry: items, kind, pickaxe level, dimension, inputs, tools, station |
| `ShoppingPlanner` | Goals + inventory + stations nearby → `ShoppingPlan` |
| `ShoppingPlan` | Steps in a workable order, `raw()` (what to collect), `check()` (plays the plan through), problems |
| `util/ShoppingPlans` | Boundary to the game: inventory, fuel settings, placed stations within 32 blocks |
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
   played through. This makes one iron trip out of "3 for the pickaxe" and later "3 for the bucket".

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
- **Stations**: "within 32 blocks" is rough, `DoStuffInContainerTask` decides by walking cost. A placed table counts as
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
