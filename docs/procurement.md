# Getting items: shopping list, trackers, offers — draft

Agreed with the user on 2026-11-30. P0 to P5 and P5b (food, tools, building blocks) are built (4.1 to 4.13). Builds on requirements (`docs/material-ownership.md`, M1) and the shopping list
(`docs/shopping-list.md`). Goal: as flexible as possible, nothing twice.

## 1. Why

A task should only do its own job and use tasks of lower layers for the rest. Getting items breaks that, because it is recursive (iron pickaxe → iron
→ stone pickaxe → ...) and the recursion is inside the tasks: each one works out amounts, chooses a way and gets the parts itself.

Seen: 10 hay blocks mined for 1 wheat, 3 picked up (run 2026-11-30 16:49). Wrong amounts today (code, not all seen in runs):

| Kind | Where | Effect |
|---|---|---|
| Open end | `CollectWheatTask` (99999999 hay), `CraftVariantTask` (999999), `CollectFoodTask`, `CollectWheatSeedsTask` (999 air) | takes everything in reach before picking up |
| No amount = 1 | `CollectPlanksTask`, `CollectWoolTask`, `CollectStrippedLogTask`, `CollectSandstoneTask`, `CollectRedSandstoneTask`, `CollectCoarseDirtTask`, `CollectAmethystBlockTask`, `CollectDripstoneBlockTask` | goes for every single drop |
| Total or missing? | `CollectGoldNuggetsTask`, `CollectSticksTask` (bamboo), `CollectMagmaCreamTask` (subtracts twice), smelting | stands still or stops too early |
| Converted by hand | all of them: × 4, × 9, / 2 | recipes not used |

Amounts are totals to have in the inventory; only the planner works out what is missing.

## 2. Parts

```
Shopping list   what is wanted, one for everything (user task, requirements, later food and upkeep)
     │ wanted items
Offer sources   blocks · mobs · crops · drops · containers · recipes · special ways
     │ offers
Planner         values them, chooses, plans what they need in turn (the recursion is only here)
     │ one step: process + exact amount
Process (L2)    mine · loot · kill · harvest · shear · craft · smelt · smith · trade · scoop
```

- The planner is a service next to the tasks like `BotState`, no layer. Pure, plays plans through (as today).
- **Sources use shared trackers** (`BlockScanner`, `EntityTracker`, container cache, recipe registry) that know what is wanted, not one tracker per item:
  a chunk is searched once, and "coal next to the iron" follows by itself.
- **Which ways there are is data** in the catalogue: wheat ← ripe crop / recipe from hay; hay ← block / recipe; sandstone ← block / recipe.
- **A new way** (fishing, trading) is a new source, nothing else changes.

### 2.1 Offer

| Field | Meaning |
|---|---|
| item, amount | what and how much of it (a vein, a container's content; a recipe: any) |
| needs | items, tool, station, dimension: planned in turn, or already met |
| cost | ticks: way (`StationCosts` / `PathEstimate` for the last few), work per item, risk later |
| place | if it has one; several at one place are cheaper together |
| process | what carries it out |

- **Unknown is an offer too**: "explore for it", with a high estimated cost by item. It loses as soon as something real turns up.
- **Reachable or not**: what failed is blacklisted for a while (as today) and its offer goes.

### 2.2 Choosing
- Greedy per item with costs, no search over combinations (as today). Amounts may be shared between offers (6 from the chest, 3 from the field).
- Changed only if clearly better (margin, dwell time: `Selector`), and where it makes sense: between steps, at a find close by (the detours of 4c).
- Every choice is logged with the offers that lost.

### 2.3 Requirements
- Before: the planner reads the requirements of the processes it plans (`missingRequirements`).
- On the way: the task stops, what is missing goes onto the same list, the plan is made anew. **One plan**, no getting inside of getting.
  `RequirementProvider` asks the planner instead of the catalogue.

### 2.4 Exceptions
Complicated ways stay tasks (obsidian by casting, blaze rods, honeycomb, food, beds in the world), but as a source with needs and cost, so
the planner can weigh and prepare them. Trackers for the speedrun (its own scheduler) stay until its step.

### 2.5 Who may put something on the list

| Who | Example | Weight |
|---|---|---|
| User task | `@get iron_pickaxe` | high |
| Requirement of a running task | bucket for the water | has to be there, at once |
| Inventory manager | food below the minimum, pickaxe with 10 uses left | what it may cost (4.11 to 4.13) |
| Later: upkeep, swarm | | low |

- An entry = items, amount, weight, who asked; it goes when it is met or withdrawn.
- A wish with little weight is only met in passing (as the detours of 4c). With the need it grows, until it comes first: hunger 18 with a cow next to the way,
  hunger 6 without food before anything else. Emergencies and fights stay with the scheduler.
- The length of the plan counts for food: before a long trip more of it ("Eat first, then plan"). Dropped with 4.11 (user): only the set amount counts.
- The manager only registers; it neither gets nor eats anything. So `FoodSource` / `CollectFoodTask`'s own trigger goes (it can't start with the default
  settings anyway, run 15:33), eating stays with `EatingService`.

## 3. What goes
- Collecting tasks that only are a way + arithmetic: sandstone, red sandstone, coarse dirt, amethyst, dripstone, planks, sticks, gold nuggets / ingots, iron
  ingot, wheat, hay, nether bricks, ..., and `CraftVariantTask` (the variants become offers; `VariantFamily` stays).
- The fixed strategies in `ResourceTask` (pick up, container, mine if present, own): they are offers.
- `CollectRecipeCataloguedResourcesTask`, the squashers, `CollectFuelTask`'s arithmetic.

## 4. Steps

Each compiles on all versions, has tests and an in-game check.

| Step | Content | Behaviour |
|---|---|---|
| P0 | Block scanner reaches every chunk (today: every second one, diagonal neighbours only); measure scan time and memory before / after | more is found |
| P1 | `Offer`, sources for blocks and recipes, planner knows several ways per item, exact amounts; only shown (`@plan`) | unchanged |
| P2 | Processes mine and craft (no `ResourceTask`), the shopping list runs on offers | new |
| P3 | Simple collecting tasks → data, one group per commit (wood, stone, hay / wheat, ...) | exact amounts |
| P4 | Requirements go to the planner; material of a step fixed (birch / oak) | new |
| P5 | Containers, drops, mobs, crops as sources | new: containers are used |
| P5b | Entries with weight, inventory manager: food, tools, blocks (2.5) | new: gets food by itself |
| P6 | Smelting, smithing, storing, stations (M4–M6 of `docs/material-ownership.md`) | see there |
| P7 | Speedrun on the same list (architecture step 6), old classes go | new |

The layer violations go with P2–P6, M2 and M3 become P2 and P4. A scan test keeps open-ended or missing amounts from coming back (from P3 on).

### 4.1 P0: block scanner (checked in game 2026-11-30 17:45)
- `ChunkSweep` (pure, tested): all chunks in the radius that hang together, near to far; goes on behind chunks that aren't due.
- **`core.scanRadius`** (chunks, 4–20, default 16; user). Before: everything the client had loaded (every second chunk of it).
- **A chunk is scanned once** and kept until it is unloaded; again only if a block in it has changed (`World.onBlockChanged`, client world only), it was
  sent again, or after 5 minutes as a net (user's idea), the 13 closest after 10 s. Before: all of them every 4 s.
- `BlockIndex` (pure, tested): positions per chunk and block, the 40 nearest usable ones come out of it. A chunk is replaced as a whole, so mined blocks
  are gone at once (before they stayed among the 40 nearest and pushed others out). Unreachable ones take no place either.
- Only up to the surface of each column (heightmap, more exact than the biome). At most 16 positions per block in 16 layers of a chunk, so stone costs little
  and ores are complete; the 17 blocks around the player are looked at completely every tick, as before.
- Not done: a list of wanted blocks (a chunk without them would cost nothing). Any task may ask for any block at once; with "once per chunk" it isn't needed.
- Measured (3 × `@get iron_pickaxe`, no search, no target that was gone, no lag warning): 609 chunks in range, 5 ms per chunk, the first scan 2 s, then 57–138 ms per
  scan once a second on its own thread. Nearly all of that was the 13 close chunks every time (only 9–22 others per minute when nothing much happens, so changes arrive);
  now every 10 s. 585000 positions kept, about 5 MB. Radius 16 and 20 are the same here: the client had no more loaded.
- Event `block_scan` once a minute: chunks in range / scanned / kept, ms per scan, positions kept.

### 4.2 P1: offers, only shown (looked at in game, corrections not yet)
- `planning/Offer`, `Finder` (what the trackers know, asked by the planner), `WayCosts` (guesses in ticks), all pure and tested.
- **Ways of an item**: the one of its catalogue entry, every crafting / furnace recipe (wheat ← hay without listing it), standing around as a block
  (`alsoMined`: hay, sandstone, ...; otherwise what is "mined if present" today).
- **Cost** of a way: way there + work + everything it needs in turn (pickaxe, tools, station, fuel), each by its own cheapest way. Not known: a guess for
  searching. Known but too little: the same on top. Circles are impossible, estimates are limited in depth and number.
- Sources so far: blocks and ripe crops from the scanner, recipes. Mobs, drops, containers: P5 (they cost "search" until then).
- `@plan` shows the ways where there is a choice, and the plan with the cheapest if it differs (log event `plan_offers`); `@plancheck` compares all entries.
  `@get` still carries out the old plan.
- First look (2026-11-30 22:28, village with hay): 10 wheat → 2 hay, bed standing there before crafting, sandstone before sand. But placed blocks nobody has seen
  (anvil, piston, enchanting table) were "cheaper" than making them, in up to 139 of 667 entries: now only worth it if known, or if nothing else works.
- Second look (22:35): anvil still "to be found" in `@plancheck`: the estimate stopped after 8 levels and called the iron for it impossible. No limit any more, prices are
  remembered during a choice (unless a circle leads out of them).
- `@plancheck` froze the game for 4.7 s: the planning itself takes 0.15 s for 775 entries (test), asking the scanner anew for every plan was the rest. Now once per
  check (0.7 s); recipes, ways and ingredients are remembered, and Baritone's context is made once per question instead of per block. **For P2**: the finder's answers have to be kept for a while, it plans every few ticks.
- Limits: one way for the whole amount, no sharing; what is needed twice in an estimate counts as there twice.

### 4.3 P2a: processes mine and craft (short check in game 2026-11-30 23:18)
- `MineProcess` (L2): what was `MineOrCollectTask`, with pickaxe and dimension as requirements (`Requirements.tool`, `.dimension`; both fetched by the catalogue
  until P4). `MineAndCollectTask` is only the goal around it.
- `CraftProcess` (L2, no `ResourceTask`): several recipes one after the other at the same table, exact totals. Ingredients are requirements, counted together with
  cursor and grid (`recipes/CraftNeeds`, pure, tested); while crafting something is only missing after 20 ticks, items are on the move. Done when the items are in
  the inventory, cursor and grid are empty and the screen is closed. `CraftAtTableTask` opens the table (`DoStuffInContainerTask`, only walks or places).
- **The table is a requirement too** (from P6, user): met if one is in the inventory or worth walking to (`StationCosts`), decided before the start; under way only whether
  there is one at all. First run (23:11): got from within, a second process crafted it in the 2x2 grid and the outer one kept emptying that.
- `CraftInInventoryTask` / `CraftInTableTask` keep their names and move to L3: collect with the catalogue, then the process. So `@gamer`, squashers and
  `@recipes` go on as before, with the new crafting. Violations 27 → 23.
- **Recipe book, exact**: one click puts in one craft, filled up only if that isn't too much (`CraftNeeds.fill`), then one shift-click. Before, it always filled up
  and what was made was taken piece by piece to the cursor, the rest stayed in the grid.
- The 2x2 grid is emptied with the packet for closing the inventory, all at once (`StorageHelper.emptyPlayerCraftingGrid`), only with an empty cursor (before 1.17
  it would be dropped).

### 4.4 P2b: the shopping list runs on offers (short check in game 2026-11-30 23:18)
- `ShoppingListTask` plans with `planWithOffers`. MINE and CRAFT run `MineProcess` / `CraftProcess` for the way that was chosen, all else the catalogue task (also
  obsidian: MINE, but without a block list). `@plan` shows that plan.
- **"Any planks / bed / door"**: split into real recipes when the step starts, by what there is (`recipes/VariantSplit`). Exactly the planned wood: P4.
- **Ways don't flip** (`planning/WayChoices`, pure): the chosen one stays unless it becomes impossible or another is at least 30 % and 100 ticks better. Changed only
  between steps; in the middle of one only while what it looks for is unknown, after 200 ticks. A failed way is blocked for 5 minutes if there is another; after
  3 failed steps the plain catalogue task takes over, as before.
- **`planning/FinderCache`**: answers are kept for 40 ticks or 8 blocks, at most 2 old ones are asked again per plan (8 when a step ends).
- A block the plan counts on as a station isn't broken to get one, unless it is the goal itself. Bookshelves and campfires are not mined (they drop
  something else), fields not broken for seeds or carrots.
- `CollectWheatTask` asks for as many hay blocks as it needs (it carries out the CROP way until P3).
- First run: wheat from 1 hay block (chosen 128 ticks against 143 for the field, 127 in reality), 2x2 crafts in 6 ticks. Not seen: `plan_time` (runs too short), changing ways,
  blocked ways, "any ..." recipes with several kinds.
- Log: `way_choice` (with the offers that lost), `plan_step_failed`, `plan_time` once a minute (average and slowest plan).
- Missing: lying items that match a step's result are only picked up by the mining process and for the goal (drops: P5).

### 4.5 P3: collecting tasks → data (short check in game 2026-11-30 23:31)
- **`ObtainTask`** (L3): gets a catalogue entry in the cheapest of its ways, the last step of a plan for it; what that needs is a requirement of the process. Used wherever the
  catalogue is asked without a shopping list (`@gamer`, requirements). Goes with P7. A new entry: `obtained(name, item)` + `plannedAs` / `alsoMined` / `growsAs`.
- `util/PlanSteps`: step → process, shared with `ShoppingListTask`; now also crops (`replantedWith`).
- Gone (12): planks, sticks, sandstone, red sandstone, coarse dirt, amethyst, dripstone, nether bricks, hay, wheat, wheat seeds, "block by one" (cobblestone,
  deepslate, end stone). Dropped on purpose: sticks from dead bushes, seeds from wheat fields (now only grass).
- Amounts: `CraftVariantTask` asks for what is missing for the best variant; wool, stripped logs, beds, magma cream and nuggets fixed. `CraftVariantTask` goes with P7,
  gold and iron ingots with P6.
- **`AmountsTest`** keeps open-ended and missing amounts out of `L3_Goals/resources`; 2 known (`CollectFoodTask`, P5b).

### 4.6 P4a: requirements go to the list (short check in game 2026-11-30 23:48)
- `RequirementCollector`: a task that gets what the ones below it require. `Task.fetch` asks the nearest one above; only if it doesn't want it (or there is none) the
  `RequirementProvider` is asked, once instead of every tick.
- `ShoppingListTask.collect`: leaves the step and plans anew. What the step uses anyway (ingredient, pickaxe) is in the new plan by itself; the rest (table, bucket) is a **wish**,
  got before the goals, gone as soon as it is met. Not while smelting or smithing, not for a dimension.
- The same missing 4 times without a finished step: the step failed (way blocked). What the planner can't work out is fetched below, by the catalogue.
- `PlanRequirements` (no list above, `@gamer`): starts one list for it. With `useShoppingList` off the catalogue, as before.
- `ObtainTask` and `CraftVariantTask` stay until P7: the way without a list, and what is fallen back to.
- Run 23:48: `@gamer` without planks started one list (log → planks) for the sticks. Not seen: something lost under a list (`plan_requirement`). Planning takes 0.5 ms on
  average, 2 ms at most (164 plans, `plan_time`).
- Log: `plan_requirement`.

### 4.7 P4b: the material of a step (only one kind of wood seen in game)
- `ShoppingPlan.keptFrom` (pure, tested): what is there, isn't used by this step, but by another one or for the goal. `CraftTarget.keeping` takes it out of the grid's cells,
  "any ..." recipes are split without it. Nothing to keep: as before.
- With something to keep the recipe book isn't applicable (the server would take it), so by hand.
- By hand a slot gets one kind only (mixed planks don't stack).

### 4.8 P5-1: partial amounts, drops (short check in game 2026-12-01 00:04)
- **Limited ways** (`Kind.DROP`, `CONTAINER`): for every item, only as much as there is. The planner takes them first, as far as they cost less than they save (price of all minus
  price of the rest: one of three ores doesn't save the trip). What is planned counts as gone in the same plan; also the cheapest way inside an estimate if it covers all.
- `PickupProcess`: until there is enough or nothing more lies there. `OwnDrops`: what the bot threw away itself isn't offered for a minute within 6 blocks.
- The `FinderCache` doesn't keep them. Detours include them.

### 4.9 P5-2: chests (short check in game 2026-12-01 00:04 and 00:08)
- `util/Containers`: chests, shulkers, barrels with known content in this dimension, not in `areasToProtect`, reachable. Furnaces are left out until P6.
- `TakeProcess`: the nearest one, exact amount (part of a stack one by one, the rest goes back), closes with an empty cursor. `OpenContainerTask` fails after 30 s.
- **Looks into chests close by** (user): nobody has opened it, walking cost up to 30 (about 8 blocks), each once, while something is mined or picked up.
  Log: `look_into`.
- Runs: 4 planks picked up instead of a tree; 2 ingots from the chest, 1 iron mined and smelted; a look into a chest at the trees (44 ticks) found the coal, so no pickaxe was made.
  Planning 0.7 ms on average, 3.7 ms at most. Fixed: a detour for a drop started the mining step of the same name instead.

### 4.10 P5-3: mobs and crops (short check in game 2026-12-01 00:22)
- `HuntProcess` (L2): exact total, kills, picks up, explores if no mob is known; dimension as a requirement. `KillAndLootTask` is only the goal around it.
  Young animals don't count, they drop nothing (before, calves were killed for leather).
- `HarvestProcess` (L2): what was `CollectCropTask`, with picking up. Now for all crops, before only wheat. `crop(...)` isn't "mined if present" any more: carrots and
  potatoes were broken unripe and not planted again.
- **Drop or next one**: `DropOrMine` for all three, counted by `WantedDrops`. Before, every drop came first for mobs. On the way to a drop a mob has to be 4 blocks closer
  still (`dropBeforeMob`), because mobs move.
- **Finder**: the nearest mob of the entry's class that can be reached, mobs known times yield. Class and yield per kill are data (`mob(name, item, class, perKill)`,
  `ResourceInfo.perKill`); the work is 120 ticks per kill. Less known than needed: searching on top, as with blocks.
- Yields are averages of the loot tables without looting. Slimes split, not counted. Not counted either: whether a mob is dangerous (risk: later).
- Stay with their own task (no class): wool, food, blaze rods, ender pearls, eggs.
- A hunt is not "collected" on the way (`Step.collects`): no detours to mobs, no looking into chests meanwhile.
- Run: 1 leather missing → one cow in 160 ticks (offer 208); 3 wheat from a field 150 blocks away, 3 crops broken, each planted again (by the tasks in the log), 751 ticks (offer 669). 2 leather took
  1521 ticks (offer 351): the yield is an average, the second cow was 140 blocks away. Planning 0.27 ms on average, 0.77 ms at most.
- Not seen: a kill for food in `@gamer` (it took hay, or was stopped on the way), young animals, searching for a mob, another dimension, other crops, other mobs.

### 4.11 P5b-1: wishes with weight, food (runs 2026-12-01 15:05 to 18:58; rules changed, 19:38 fine for `@goto`; with a list and urgent not seen)
- **The weight of a wish is what it may cost, in ticks** (user): the planner's price (`ShoppingPlanner.price`) decides. What a task requires may cost anything.
- **Eating and getting food are separate** (user): the manager only looks at the inventory, `EatingService` decides alone what is eaten when (unchanged, as in the last
  commit by Miran, `1f8e038b`; by situation: TODO 14).
- `FoodNeed` (pure, tested), in hunger points, raw food counts:
  - **Refill**: less than `minimumFoodAllowed` (10) in the inventory → up to `foodUnitsToCollect` (30), however full. If that costs too much: up to the minimum. 0 switches it all off.
  - **Cook**: raw food and nothing ready → what is there, or as much as the minimum if that costs too much. `cooks` in `InventoryManager.food`.
  - **Urgent**: hunger at `minimumHunger` (10: at 6 it can't sprint) and nothing to eat → before everything else, up to the minimum.
  - Refilling and cooking may cost `backupFoodTicks` (2400; 0: off), between steps; for tasks without a list at any time.
- Run 19:38 (`@goto`, empty inventory): 10 porkchops (30 points) first, then on; later cooked 2 of them and ate (hunger 13 → 20), then 6 more. Cooking in parts: TODO 14.
- Gone: worth growing with the hunger, more for a long plan, 10 points of raw meat as a special case. Run 18:58: it got 4 porkchops instead of 30 points, ate them and hunted again, full.
- `InventoryManager` (no state): counts, and asks the price of every food in the catalogue for the missing points; the cheapest is the wish. So hay and wheat in
  the inventory count by themselves. Left out: golden apples and carrots, apples and fish (guessed much too cheap), stews.
- `ShoppingListTask.weighFood`: between steps, with the goals in one plan ("by the way"). **What can't wait** also ends a running step (not while crafting, smelting, smithing)
  and is planned alone, else what is closer by would be collected first. Changed if another food costs 30 % less, dropped at twice its worth. A failed step drops the
  food for 2 minutes, not the goal.
- Food of a wish isn't protected, nor the raw meat for it: protected food isn't eaten. Second run (15:18): 6 beef carried at hunger 6 for 1600 ticks (protected by the plan), and
  4 porkchops with `@goto` for 2900 (`FoodSource` didn't stop its finished list, what that protected stayed protected). Corrected. Seen: getting bread from hay, pork for `@goto`.
- A kill without a weapon took about 600 ticks there (guessed 120), so the price of meat is too low.
- `FoodSource`: only tasks without a list (`IGetsFood`), same rules, with a list of its own. Doesn't look while it smelts (what is in the furnace would seem missing). `@gamer` and `@food` keep `CollectFoodTask` (P7).
- **What can wait is only got if it is known**, nothing is searched for. What can't wait: every 40 ticks another food that has turned up is compared.
- First run (15:05): melons, unknown, were "cheapest" (975: every block without a pickaxe counted as found in 600 ticks), looked for for 100 s and then 2 minutes, also before
  the goal. Now the search guess is data for what isn't everywhere (`searched(ticks)`: melon, pumpkin, cocoa, rabbits), and the two rules above.
- Cooking is expensive (200 ticks each). Cooking by the way: P6.
- Log: `food_wish` (wanted, why, price, worth), `food_wish_done`.

### 4.12 P5b-2: tools (runs 2026-12-01 20:12, 20:16 failed, corrected; 2026-12-02 17:04 fine)
- `ToolNeed` (pure, tested): the best pickaxe, axe, shovel and sword (all of that level together) with fewer than `minimumToolUses` (20; at most a quarter of a new one; 0: off) uses
  left → a new one of the same is a wish. Worth 300 ticks, twice as much for every quarter less, 4800 at the end (user: more the closer to breaking).
- **The planner gets the uses left** (`InventoryManager.toolUses`). `ToolWear` (pure, tested): blocks to mine per level × 1.5 (tunnels, a guess) against the uses, with what the
  plan makes itself. Not enough → spare ones as a wish, whatever they cost, at most 4 at once.
- `ShoppingListTask.weighTool` / `wishSpare`: only between steps, the worn one only with what is known. Dropped at twice its worth, or if it isn't worn any more (not a spare one).
  A failed step drops it for 2 minutes. What is there for the goals counts as used up in the price.
- **Planned alone**, like food that can't wait. First runs: the goals took the stone first and the steps were merged ("mine 11 stone", "mine 42 cobblestone"), so the new
  pickaxe was never made and the old one broke.
- Run 2026-12-02 17:04: stone pickaxe with 11 uses → a new one first (wish 393 of 1045 ticks), then the iron pickaxe; the old one still had 8. A table too many (the
  new one was needed again for the step, TODO 14). `@get cobblestone 64` had the iron pickaxe of the first test, so no spare one was needed.
- **Not done**: repairing enchanted tools (user: consider it; TODO 14), unbreaking, tasks without a list (`@goto`), shears, armor. Found, not changed: `shouldSaveStack` (TODO 14).

### 4.13 P5b-3: building blocks (run 2026-12-02 17:19: never wished, as meant)
- `BlockNeed` (pure, tested): fewer than `minimumBuildingBlocks` (16; 0: off) throwaway blocks (`throwawayItems`, only blocks) → up to `reservedBuildingBlockCount` (64), the amount
  that is kept when throwing away. Counted also when protected (a plan protects what it collects), not those for the goals.
- `InventoryManager.buildingBlocks`: the cheapest throwaway block with a catalogue entry, only what is known, at most `buildingBlockTicks` (600). What is there for the goals
  counts as used up.
- `ShoppingListTask.weighBlocks`: between steps, **with the goals in one plan** (by the way), not alone. Dropped at twice its worth; a failed step drops it for 2 minutes.
- Run 17:19 (`@get iron_pickaxe`, empty inventory): no wish, 64 blocks cost at least 1600 ticks (25 each), more than 600. Kept so (user): at the start of a game
  little is collected anyway; mining with the right tools brings blocks by itself (32 cobblestone in that run), and with them the wish gets cheap.
- Not done: tasks without a list, the speedrun's own placing costs (TODO 13).

## 5. Risks
- **Back and forth** between offers: margin and dwell, scenario tests with moving positions.
- **Costs in different units**: everything in ticks, guesses (searching, mobs) as settings, compared with the real time in the log.
- **Performance**: the planner runs every few ticks; offers are collected with a budget, only for wanted items.
- **Two systems side by side** until P7: the catalogue stays the fallback, `useShoppingList` switches back.
- P2 touches everything that is mined or crafted.

## 6. Decisions (user, 2026-11-30)
1. **Containers**: take what can be found. Whose they are is the business of protected areas / ownership later (TODO 8): such an area only takes its
   containers (and blocks) out of the offers. No setting of its own.
2. **Food and supplies are on the same list.** An **inventory manager** (TODO 7, wanted loadout) watches the inventory and registers wishes: little food, a tool nearly
   broken, blocks running out, empty bucket. See 2.5.
