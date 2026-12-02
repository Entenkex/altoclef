# TODO

## Refactor roadmap

Goal: every task (not only `BeatMinecraftTask`) plans its own prerequisites.
`@get diamond` should figure out on its own that it first needs an iron pickaxe,
maybe armor for combat, etc.

Ground rules:
- Keep the multiversion setup (1.16.5 – 1.21.1, preprocessor). Version differences
  go behind adapters/parsers in `multiversion/`; the core works on one unified format.
- The core keeps using Minecraft classes (they contain a lot of useful logic).
  Only what differs between versions moves into `multiversion/` (version-dependent
  wrappers / `//#if` blocks), no separate Minecraft-free core module.
- One feature branch per step below.
- No unit tests exist today. Each step should add tests for the parts that
  run without Minecraft (parsing, planning, validation).

Suggested order: 0 → 1 → 2 → 3+5 → 4 → 7 → 6. Open ideas from runs without a place in it yet: 11, 12, 13. Bugs to fix after the move: 14.

Problems we ran into during development are recorded in [`DEVLOG.md`](DEVLOG.md).

### 0. Test setup
- [x] Add JUnit to the build (main project + version subprojects).
- [x] First characterization tests: `Task` lifecycle, BeatMinecraft priority calculators, `StringReader`.
- [x] Preprocessor plugin as git submodule (JitPack no longer serves `c2041a3`).
- [x] Version filter `-Paltoclef.versions=...` and memory notes (see `develop.md`).
- [x] CI: submodules, JDK 8 toolchain, actions v4.
- [ ] Keep logic testable without a running client (pure data classes, no `AltoClef.getInstance()` inside them).

### 1. Settings system (YAML, profiles, limits)
Before: `Settings.java` (Jackson POJO, `altoclef_settings.json`), plus
`configs/beat_minecraft.json`, `configs/butler.json`, `configs/food_chain_settings.json`
and `configs/mlg_clutch_settings.json`. No validation, no min/max.
Now (package `adris.altoclef.settings`, branch `feature/settings`):
- [x] Typed `Setting<T>`: key, default, min, max, description, custom check.
- [x] Central `SettingsManager`; parts register their settings with a key prefix
      (`core.`, `beatMinecraft.`, `butler.`, `foodChain.`, `mlgClutch.`). Late registration
      (e.g. by tasks) gets the profile value immediately.
- [x] YAML via `jackson-dataformat-yaml` (added to the shadow config).
- [x] Profiles in `altoclef/profiles/<name>.yml` (only values that differ, `extends:`),
      active profile in `altoclef/profiles.yml`, generated `settings_reference.yml`.
- [x] Above max -> max, below min -> min (warning); wrong type / failed check -> default (warning).
- [x] Unknown keys in a profile are reported (typos).
- [x] In-game commands `@setting [key|group] [value|reset]` and `@profile [name | new <name>]`,
      tab completion, one formatted chat message per listing, readable error texts.
- [x] Baritone-style commands: `@set [name [value]]` (alias `@setting`), `@set list [page|text]`,
      `@modified [page]`, `@reset <name|all>`, `@toggle <name>`; short names (`autoEat` for
      `core.autoEat`, any case, full key required only if ambiguous); paged listings;
      context-aware tab completion for the second argument. Tested in-game on 1.21.1.
- [x] Migrated all 5 JSON configs (88 settings); one-time import of old JSON values into `default.yml`.
- [x] Removed the old JSON config code (`ConfigHelper` only keeps the butler list files).
- [x] `core.showStackTracesInChat` (stack traces of errors in chat only when enabled).
- [x] Unit tests (Setting, SettingsManager, ProfileStore, SettingsEditor); compiles and tests green
      on all 12 versions; tested in-game on 1.21.1.
- [x] Warnings from loading at startup (no world open) are shown once in chat, as one message,
      on the first tick in a world (`StartupWarnings`; respects `core.hideAllWarningLogs`).
- [x] Butler whitelist/blacklist stay separate `.txt` files for now: they are personal and must not
      end up in profiles that get shared.
- [x] Mod jar build checked (1.21.1 and 1.16.5): Jackson, jackson-dataformat-yaml and SnakeYAML are
      packed; 1.16.5 classes downgraded to Java 8 (class version 52); profiles load/save from the
      built jars on Java 21 and Java 8 (standalone smoke test, not in a launcher).
- [ ] Jackson/SnakeYAML are shaded without relocation: may clash with other mods that bundle
      a different version. Relocate (`shadowJar { relocate ... }`) if that ever shows up.
- [ ] Later: GUI (screen API differs per version -> needs a multiversion wrapper); `SettingsEditor` is the backend.
- [ ] Make priority constants (see 3) configurable as settings.
- [ ] **Command suggestions as a search** (user, 2026-12-01): like Minecraft's own command suggestions, what is typed may be anywhere in the name:
      `@get pick` suggests all pickaxes. Only the suggestions, no alias. For all arguments (items, settings, enums, ...); today only the beginning counts (`startsWith`).
- [ ] Gamma as a setting (user, 2026-11-29): `@gamma` (`SetGammaCommand`) only lasts for the session, `BeatMinecraftTask` sets 20 on
      its own. Setting with "leave alone" as default, applied on start / reload / change; `@gamma` and the speedrun go through it.

### 2. Unified recipe format
Today: `util/CraftingRecipe` is a flat `ItemTarget[4|9]`; `shapeless` is never set.
About 270 hand-written recipes in `TaskCatalogue` (slot strings).
`trackers/CraftingRecipeTracker` imports game recipes but:
fills slots linearly and ignores recipe width (narrow shaped recipes end up wrong),
keeps only `items[0]` per ingredient (FIXME), skips special recipes.
`JankCraftingRecipeMapping` rebuilds its map on every call.
"Same material" constraints live in `CraftWith*Matching*Task` special classes.
Design and decisions: [`docs/recipe-model.md`](docs/recipe-model.md) (branch `feature/recipes`).
Scope of this step: crafting + smelting (furnace, smoker, blast furnace, campfire).
- [x] 2.1 Own recipe model in `adris.altoclef.recipes` (Minecraft-free, item ids as strings):
      `Recipe`, `RecipeShape` (shaped with width/height + `toGrid`, shapeless, cooking), `Ingredient`
      (alternatives, tag label), `Station`, `RecipeRegistry` (game recipes win, fallback otherwise,
      `choose` replaces the "must match" tasks), `VanillaRecipeParser` (vanilla JSON, old and new
      spellings), `TagResolver` (game tags / local tag file). 20 unit tests.
- [x] 2.2 `GameRecipeImporter` (`multiversion/recipemanager/`, all 12 versions via preprocessor remapping),
      `RecipeRegistryTracker` (fallback at start, game recipes on world join, cleared on leave),
      792 fallback recipes + 21 tags in `assets/altoclef/recipes/` (generated from vanilla 1.21.1 by
      `scripts/gen_fallback_recipes.py`), `@recipes [item|compare]`. In-game 1.21.1: 999 imported,
      291 skipped; compare found 9 wrong hand-written recipes (see DEVLOG).
- [x] 2.3 `CraftingRecipeTracker` now built from the registry via `util/LegacyRecipeAdapter` (real shapes,
      all items per slot, fallback recipes); recipe book uses `util/GameRecipeLookup` (registry match →
      recipe by id) → `JankCraftingRecipeMapping` removed; `CraftInInventoryTask` falls back to manual
      crafting when no game recipe is found; `CraftingHelper` copies stacks. Tested in-game 1.21.1
      (crafting table, wooden pickaxe, sticks, slabs, stairs with and without recipe book).
      Also fixed three old bugs in manual crafting (`CraftGenericManuallyTask`): grid cleared by the
      parent resource task, per-slot amount ignored items already owned, wrong "material left" check.
- [x] 2.4a `TaskCatalogue` crafted entries (`shapedRecipe*` helpers, wooden buttons) take their recipe from
      the registry (`util/RegistryCrafting`): `RecipeRegistry.choose` with a "can collect all ingredients"
      filter (`recipes/IngredientResolver`: ingredient → catalogue name or single item) and main-recipe
      tie-break. `@recipes check`: 284/284 entries have a usable recipe (suspicious stew via a hand-written
      fallback recipe). Fixes the 9 wrong hand-written recipes and the button count (was always 1).
- [x] 2.4b Smelting entries (`smelt(...)`) from the registry (`RegistryCrafting.smeltTask`, furnace);
      concrete wood/colour variants (`oak_stairs`, `red_bed`, ...) crafted from the registry; the generic
      "any variant" entries keep their `CraftWithMatching*` strategy but take recipe + same-material mask from
      the registry (`RegistryCrafting.matchingRecipe`, old grid only as last resort). `choose` ties are now
      alphabetical (game sends recipes in random order). Tested in-game 1.21.1: `@recipes check` 311/311,
      glass, charcoal, wooden stairs, birch door, bed (after the bed-mining fix below).
- [x] 2.4c One task for "any of these" (`CraftVariantTask`) instead of the `CraftWithMatching*` classes and one class per wooden item.
      Which variants there are, their material and what it is made from comes from the recipes (`recipes/VariantFamily`, pure,
      tested); the planner uses the same (two white and one black wool are no bed). `CollectBedTask` only keeps "take a bed
      that stands nearby". Checked in game (2026-11-30 14:48): door, bed, boat; `@plancheck` open.
- [x] 2.5a Catalogue cleanup: all recipe entries are one line, `crafted(name, item)` / `smelted(name, item)`;
      the old `shapedRecipe*`/`smelt` helpers with hand-written grids are gone (`tools`/`armor` too).
- [x] 2.5b Remove the backwards adapters between the new recipe model and the old crafting code
      (step R, branch `feature/recipe-cleanup`): crafting tasks work on `util/CraftTarget` (registry `Recipe` +
      count + grid of `ItemTarget`s, recipe book via the recipe id). Removed `LegacyRecipeAdapter`,
      `GameRecipeLookup`, `CraftingRecipeTracker`, `CraftingRecipe`, `RecipeTarget`, `CraftingRecipeVer`; the
      hand-written grids in ~15 `Collect*Task`s and the last-resort grids of the variant tasks take their recipe
      from the registry (`RegistryCrafting.craftTaskUsing`); `CraftingHelper.canCraftItemNow` runs on the registry
      (`recipes/CraftableFromInventory`, tested). The variant tasks craft the chosen variant's own recipe.
  - [x] Left for step 3: the `CraftWithMatching*` tasks themselves (2.4c), recipe book vs. manual as strategies.
- [ ] Later: smithing, stonecutter; reading data packs (1.21.2+ clients get no recipes from the server).
- [ ] Later: prefer recipe variants by their result's usefulness, not only by what is in the inventory
      (e.g. suspicious stew: the flower decides the effect — regeneration/saturation instead of poison or
      blindness; dyes/colours, wood types). Needs a value per variant, ties in with item values (step 7).

### 3. Task architecture: layers, strategies, priorities (together with 5)
Design draft: [`docs/task-architecture.md`](docs/task-architecture.md) (branch `feature/task-architecture`).
Removing the recipe backwards adapters (2.5b) is split: the mechanical part (crafting/smelting tasks work directly on
`recipes.Recipe`, grid via `RecipeShape.Shaped.toGrid`, recipe id for the recipe book) comes first on its own branch
`feature/recipe-cleanup`; the variant tasks (2.4c) and recipe book vs. manual come with the strategies.

#### 3a. Task layers
Today: ~180 task classes sorted by topic (`slot/`, `movement/`, `container/`,
`resources/`, …), not by abstraction level. Many tasks hard-code their whole
procedure instead of composing smaller tasks, e.g. `CollectFoodTask` (~490 lines
of if-cascades + scoring), `CraftInTableTask`.
- [ ] Define layers. A task may only use tasks of its own or a lower layer:
  - **L0 Primitives:** slot clicks, look, place/break one block, interact,
        raw Baritone goals (`slot/ClickSlotTask`, `InteractWithBlockTask`, `CustomBaritoneGoalTask`).
  - **L1 Basic actions:** move item between slots, ensure free slot/cursor,
        go to block/entity/position, pick up dropped item, mine one block, attack entity,
        open/close container (`slot/*`, `movement/GetTo*`, `PickupDroppedItemTask`).
  - **L2 Processes:** craft (inventory/table), smelt, smith, trade, store/loot
        container, place a small structure (`container/*`, `CraftIn*Task`, `construction/*`).
  - **L3 Goals:** obtain item X, satisfy mining requirement, get gear,
        go to dimension (`resources/*`, `SatisfyMiningRequirementTask`, `DefaultGoToDimensionTask`).
  - **L4 Plans:** `@get` planner (shopping list, see 4), `BeatMinecraftTask`, survival behaviour.
- [x] Mark the layer explicitly with `@TaskLayer` (and one folder per layer, topics inside), checked by a source-scan unit test
      (`TaskLayersTest`: new violations fail, 28 known ones are listed; see `docs/task-architecture.md` 2.5).
- [ ] Solve the 28 (groups in 2.5); most of them: crafting / smelting / placing gets its own material instead of the goal
      above. Draft: [`docs/material-ownership.md`](docs/material-ownership.md), requirements of a task, steps M1–M7.
- [ ] Tasks stay small: one responsibility, composed of lower-layer tasks;
      no copy-pasted inventory/movement logic inside higher tasks.
- [ ] Replace hard-coded values in tasks with parameters / settings (see 1).
- [ ] Move existing tasks into the layers step by step; split the big ones.

#### 3b. Strategies (alternative approaches)
Today: alternative approaches are hard-coded if-cascades inside one task, e.g.
`CollectObsidianTask`: mine existing obsidian → trade with piglins (in nether) →
cast with lava + water bucket; `CraftInTableTask` / `CraftInInventoryTask`:
recipe book vs. manual crafting; `CollectFoodTask`: crops / hay / animals / berries / pickup.
Switching only happens at fixed points in that cascade.
- [ ] A task (usually L3) declares a list of **strategies**, each one a normal sub task
      ("try this; if it fails or something better shows up, try that").
- [ ] Every strategy reports applicability + cost/priority from the current
      surroundings (nearby blocks/entities, inventory, dimension, danger).
- [ ] All strategies are registered as candidate sub tasks; the parent re-evaluates
      them continuously and runs the best one, so the bot can switch strategy
      dynamically when the environment changes. (Only one runs at a time, since
      there is one player.)
- [ ] Failure / no progress (`progresscheck/`) penalises a strategy for a while
      instead of retrying it forever.
- [ ] Hysteresis so strategies don't flip every tick (same mechanism as 3c).
- [x] Step 1, pure core (branch `feature/strategies`): `Score` (weight × need × proximity × penalty), `PenaltyBook`
      (decaying penalties), `Selector` (relative margin, minDwell, pending on commitment, stable ties, `replay`);
      `Task.fail()` / `onChildFailed` / `isFailed()`, `Task.stopReason()` (FINISHED / FAILED / REPLACED / CANCELLED /
      INTERRUPTED); exceptions in a task → `fail(ERROR)`; failed user task ends with a chat message + dump.
- [x] Step 2 built: `Strategy` / `StrategyRunner` / `StrategyTask`, pilot `CollectObsidianTask` (mine / trade / cast),
      selections logged as `strategy`, 5 tests.
- [x] Step 2 checked in game (2026-11-28): overworld cast ↔ mine, 10 obsidian in 5:17; nether trade → mine (ruined
      portal found), 10 in 5:54; no flipping, no endless retries → kept (decision 4). Penalty after a failure only
      covered by unit tests so far.
- [x] Step 3, more ports:
  - [x] `CollectFoodTask` (checked in game: hay first in a village, then hunt ↔ pickup per kill, no stalls): pickup (1.0, half 16) / hay (0.9, 64) / hunt (0.6 × hunger/8,
        × 0.5 without sword/axe, 32) / crops (0.5, 32) / berries (0.08, 32; was 0.15: ran to bushes and left mutton lying) / explore (0.03); the hunted animal kind is sticky (+25 %).
        First test found a loop (hunt cow → fall → flee skeleton → same cow, 70 s, no food gained) →
        `StrategyRunner.watchProgress`: no rise of the progress measure for N own ticks = failure penalty, kept across
        interruptions (food 600 ticks, obsidian 1800), logged as `strategy_stalled`.
        Explore is exempt (it only prepares the others; the stall clock waits while it runs).
        Raw/cooked meat pickup range 20/40 → 48/64. `AbstractDoToEntityTask` now also interacts while touching water
        (before: floated next to a pig without ever hitting it).
  - [x] `ResourceTask` cascade as default strategies (built, in-game check open): pickup (1.0, half 48 blocks,
        within `resourcePickupRange`), container (0.8, 32), mine-if-present (0.6, 32) against the subclass's own
        way "own" (0.35, = `onResourceTick`); housekeeping (inaccessible slot, cursor, pickaxe-first pickup) stays in
        front. Trivial first choices (only "own" applicable) are not logged.
  - [x] Crafting: recipe book (1.0, only if unlocked) vs. manual (0.5) as strategies (`tasks/CraftStrategies`) in
        `CraftInInventoryTask` and `CraftInTableTask`; no new output for 300 ticks switches to the other way
        (checked in game: `@get [crafting_table, stick 8, wooden_pickaxe]` via recipe book, 1 grid clear).
        `CraftInInventoryTask` is marked `ITaskUsesCraftingGrid` (else a restarted instance cleared its own grid).
  - Moved: `CraftWithMatching*` → one variant task (2.4c) comes after the shopping list planner (step 4).

#### 3c. Priorities
Today: `Task` has one `sub` and no priority. Priorities exist only on chains and
inside `BeatMinecraftTask` (`PriorityTask` wrappers + `*PriorityCalculator`,
hard-coded numbers 100–25000). Thrashing is patched with `changedTaskTimer`,
`forcedTaskTimer`, A→B→A detection (`taskChanges`) and pickup special cases.
- [ ] ~~Priority as a first-class part of `Task`; children inherit the parent's priority.~~
      Decided otherwise: priority only on sources and strategies; tasks pass **hints** along the active path
      (see `docs/task-architecture.md` 2.3a).
- [ ] Per-task priority calculators that depend on progress
      (for `ResourceTask`: have / needed; other tasks define their own measure).
- [ ] Built-in hysteresis / commitment instead of the timer hacks
      (only switch when the new task is clearly higher).
- [ ] Port `BeatMinecraftTask`'s gather list onto the new model and shrink the class.

#### 3-0. Decision log (step 0 of `docs/task-architecture.md`, branch `feature/decision-log`)
- [x] Decision log `altoclef/logs/<session>.jsonl`, flight recorder dumps (death, thrashing, `@dump`),
      run summary (`@summary`, chat on task finish / death), thrash detector, task loop detector, `debug.*` settings,
      `scripts/decision_timeline.py`.
- [x] Baseline metrics in the run summary: distance walked / net / max, time in water, chain entries (unstuck count).
- [x] Baseline speedruns on the old runner (runs 1–7, `docs/baseline-runs.md`).
- [x] Exception in a task as dump trigger: exception → `fail(ERROR)` → failed user task → dump (`debug.dumpOnTaskFailed`).

#### 3d. Exploration (own branch, right after the logging step)
Today `TimeoutWanderTask` (38 uses) runs Baritone explore around a fixed origin: swims across oceans, runs back and
forth, never covers distance, the infinite variant never ends.
- [x] `MoveAwayTask` (get away from a bad spot, land only), `TravelExploreTask` (keep a heading, avoid water / lava /
      cliffs / visited land, 16 headings scored from loaded chunks, hysteresis); all 38 `TimeoutWanderTask` uses
      replaced, class deleted. Decisions logged as `explore`. Not yet checked in a speedrun.
- [ ] `TravelExploreTask`: purpose/biome bias (wood → forest, …); budget → failure once `fail()` exists (step 1),
      today the heading is penalised and another one chosen.
- [ ] `LoadChunksAroundTask` (tactical chunk loading) — left out, no caller needs it yet.
- [x] Exploration memory (visited 64-block cells, heading, decaying penalty for failed headings) on `AltoClef`
      → moves into the shared bot state with the scheduler (step 4); later persisted with the world file.
- [ ] Compare against the baseline: time in water, distance covered, unstuck count, fortress search time.
- Design: `docs/task-architecture.md` 2.7.

### 4. Resource shopping list
Design, limits and steps 4a–4d: [`docs/shopping-list.md`](docs/shopping-list.md) (branch `feature/shopping-list`).
Today: on-demand recursion. `CollectRecipeCataloguedResourcesTask` recomputes one
recipe's needs every tick (TODO cache) and returns the first missing item.
Squashing (`CataloguedResourceTask`, `CraftSquasher`, `SmithingSquasher`) only
merges top-level crafting/smithing tasks, never mining. Same items can be
gathered in separate trips.
- [x] 4a Planner (package `planning`, Minecraft-free, tested) with `@plan` and `@plancheck`; behaviour unchanged.
      Checked in game (`@plancheck` 667 of 667 after `CraftDepth` / `overworld_log`); open: a placed station nearby.
  - [x] Resolve the full dependency tree from the recipe graph, including pickaxes, tools, stations and fuel.
  - [x] Aggregate raw material demand, subtract inventory; same work merged into one step.
  - [x] Greedy choice between alternative recipes (avoid planner explosion).
  - [ ] Dimensions: shown in the plan, but the way there (portal) is not planned yet (4c).
- [x] 4b `@get` carries out the plan (`ShoppingListTask`, `core.useShoppingList`), own tables / furnaces are taken along
      (`core.takeStationsAlong`). Checked in game (2026-11-29, 15:34): iron things 3:05, then diamond pickaxe 1:45, no detours.
      Open: taking a furnace along, dying on the way, a comparison at the same place.
- [x] 4c Order by distance among what can be collected now; detours to what is on the list and close by (coal while mining
      iron). **In-game check open.**
  - [ ] Order across dimensions (all nether things in one go), planning the portal.
- [x] 4d Variant task (2.4c). Armor was moved to "Fleeing and gear" (user, 2026-11-30).

- [ ] **Procurement** (next, agreed 2026-11-30): shopping list → trackers make offers → planner weighs the cost → one process with an exact amount.
      Draft and steps P0–P7: [`docs/procurement.md`](docs/procurement.md). P0 first: the block scanner sees only every second chunk.

### 5. Task runner / scheduler (together with 3)
Design and details: `docs/task-architecture.md` (there this is step 4, with 4a–4d). Branch `feature/scheduler`.
- [x] 4a Scheduler core: `TaskSource`s propose (tier, score, reason), pure `Scheduler` decides and can be replayed,
      first services, `@tasks`, `scheduler.*` settings (checked in game).
- [x] 4b Services instead of side effects: eating, mob defense reflexes, world survival, chorus fruit (checked in game).
- [x] 4c-1 `BotState`: one owner for the use key and for the interaction pause (checked in game).
- [x] 4c-2 `BotState` flags and task hints instead of chain-to-chain calls (checked in game; bed cycle and mob defense
      inside a portal not).
- [x] 4d Chains renamed to sources (package `sources`; display names in logs and settings keys unchanged).
- [x] **Emergency tier**: EMERGENCY > SURVIVAL > NORMAL > IDLE, a lower tier never wins; fixed rank fall > lava > fire >
      creeper; preempts at once, no hysteresis, no commitment; only another emergency interrupts one.
- [x] Interrupted tasks resume cleanly (state kept, `StopReason.INTERRUPTED`).
- [x] Ties: the running source wins, then registration order; all candidates with their keys are logged (`@tasks`).
- [x] No inherited priority and no priority on tasks (decision 5); scores only compete inside a tier.
- [ ] Weights and thresholds per source as settings (`enabled` + `weight`, decision 1); today only the limits in
      `scheduler.*` are settings, the scores are constants.
- [ ] `switchMargin` > 0 once the SURVIVAL scores are spread out (20 % would keep mob defense from interrupting food).
- [ ] Extension point for external task sources (swarm): a source registers itself with the runner, nothing more yet.
- [ ] Left in `propose()`: MLG water scooping, pouring the extinguish water, the unstuck presses.
- [ ] Water poured to extinguish next to lava was never picked up again (baseline run 2026-11-29 10:18, tick 19940): lava
      within 2 blocks made it forget the spot at once. Fixed on `fix/water-pickup` (waits up to 15 s, only touching lava
      counts), in-game check open.
- [ ] Hung in a nether portal for 183 s (same run, ticks 37879–41536): `SafeNetherPortalTask` counted as "in the portal by
      accident", the shimmy ended after 4 s and World Survival kept control with the finished task. Fixed on the same
      branch (hint, restarted shimmy, time limit, `IdleWatch` as a net), in-game check open.
- [ ] Extinguish without a full bucket: stood 14 s trying to reach water 3 blocks below (2026-11-29).
- [ ] Low health and a meal that is too dangerous: flee first, then eat (with 2 HP a hit during the meal kills).
- [ ] `getClosestFusingCreeper` never updates `worstSafety`, so it returns the last creeper, not the worst.
- [ ] `TaskRunner.tick` returns early when not in game, so `autoReconnect` (`DeathMenuService`) never gets to run.

### 6. Swarm (later)
Each bot is its own client, so the blocker is communication, not the runner.
- [ ] Communication layer (today only chat/whisper-based `butler`).
- [ ] Shared state: claimed blocks/areas, split shopping list.
- [ ] Swarm tasks are slotted into the scheduler by priority.

### 7. Smart inventory management
Today: hard-coded lists. `Settings.throwawayItems` + `shouldThrowawayUnusedItems`,
`BotBehaviour.protectedItems`, `beatgame/UselessItems` (~100 hard-coded items).
`StorageHelper.getGarbageSlot` throws away the first non-block throwaway item,
otherwise the smallest throwaway block stack while keeping
`reservedBuildingBlockCount` blocks. No notion of item value, no compression.
- [ ] Item values live in config files (item value table, same config system as 1).
      Focus is reading/editing that file, not computing values; files should be
      exchangeable between users and shareable in a swarm (6).
- [ ] On world join: only add items missing from the table (new version / mods)
      with a placeholder value, and notify the user (chat message) to fill them in.
- [ ] Values are maintained by hand; later a GUI to edit the table (shares the GUI work from 1).
- [ ] Optional / low priority: generator that suggests values, derived recursively from
      crafting recipes (2) plus a bias per item/category (tools, armor etc. are worth
      more than their ingredients). Earlier implementation exists → reuse once found.
- [ ] Value of a stack depends on context: items on the current shopping list (4)
      or needed by running tasks count as protected / worth more.
- [ ] When the inventory is full:
  1. compress first (diamonds, iron, gold, emeralds, redstone, … into blocks),
     using reversible recipes from the recipe graph (2) instead of a hard-coded list;
  2. then drop the stack with the lowest value among non-protected slots.
- [ ] Idea: use storage to keep more – shulker boxes, barrels, ender chest
      (store low-priority valuables instead of dropping them).
- [ ] Replace `throwawayItems` / `UselessItems` / `getGarbageSlot` with this system.
- [ ] Move the speedrun's own throw-away rules (`BeatMinecraftTask.throwAwayItems`: worse pickaxes/swords, gravel,
      sand, torches, `UselessItems`) into the general inventory management. Today they throw items while standing
      still, Minecraft picks them up again after 2 s and they are thrown again (wooden pickaxe 7× in a row in
      baseline run 3). Only drop when the inventory is (nearly) full, and not where the bot keeps standing.
- [ ] Processing as part of inventory upkeep: raw meat, raw iron/gold etc. count as "unfinished" items. Plan them
      in when a furnace/smoker runs anyway (today: `ExtraSmelting` only uses the leftover heat once a smelt target
      is done, no extra fuel), and weigh "cook now" against fuel cost and waiting time. Background: baseline run
      2026-11-28 carried 17 raw meat all run while hunting sheep for food.
- [ ] Make `ExtraSmelting` a setting (on/off, maybe max wait time per furnace and which item groups: food, ores),
      so speedruns can switch it off and save the waiting time at the furnace.
- [ ] **Opportunistic upkeep**: track a wanted loadout and restore it when it is cheap, e.g. an empty bucket and water
      nearby → refill it (baseline run 2026-11-29 10:18: lost its water at tick 19940 and ran on with 2 empty buckets).
  - [ ] Wanted loadout as settings: item, minimum, how important (water bucket 1, food, blocks, shield, spare pickaxe, ...);
        the speedrun and other plans can raise or lower it.
  - [ ] Remember useful places instead of searching anew: water / lava sources seen, own water left behind, dropped
        items, chests, furnaces (per dimension; later persisted with the world memory, step 8).
  - [ ] Score = importance × need × proximity (as in 3b): a detour only if it is short for what it brings; no detour in
        a fight, while falling, or in the nether for water.
  - [ ] Runs as a source with a low score in NORMAL (next to the user task), not as SURVIVAL; a task can forbid detours
        with a hint (e.g. bed cycle, one-cycle, timed phases).
  - [ ] **Compact reserves**: keep food as hay bales and craft bread when needed. One slot: 64 hay = 192 bread = 960 hunger,
        against 512 for 64 cooked beef and 320 for 64 bread. Needs a crafting table for the bread (wheat fits 2x2, bread
        does not), so eaten food stays in front and hay is the backup; hay also breaks a fall (80 % less damage).
        Today `CollectFoodTask` / `BeatMinecraftTask` collect hay but turn all of it into wheat and bread at once, and
        `EatingService` only counts food items, not hay.
        Item value per slot, not per item; count what a reserve can be crafted into (recipe graph, 2), so the food
        minimum, the garbage slot and the throwaway lists treat hay / wheat as food.
  - [ ] Later: use the same for infinite water (two sources), lava for fuel, topping up arrows / food while passing by.
- [ ] **Eat first, then plan** (user, 2026-11-29; run 14:05 went down to 10 hunger without food): a plan starts with eating what is
      there, and food is part of the plan. Low hunger and no food → get some before the first trip, else as a background need
      (opportunistic upkeep) with a threshold from the length of the plan. Goes with the food part of the wanted loadout.
- [ ] Build as L2 tasks (compress, drop, store) on top of the slot tasks (see 3a).

### 8. World memory (per world / server)
Today: knowledge about a world lives in task fields and is lost when the game is closed, e.g. in
`BeatMinecraftTask` (portal and stronghold positions, bed spawn) and the home base setting.
- [ ] One file per world/server (`altoclef/worlds/<id>.yml`, same YAML infrastructure as step 1); id from the
      singleplayer save name or the server address (+ dimension where needed).
- [ ] Ownership (also takes containers out of the offers, `docs/procurement.md`): what belongs to others (protected areas, players, villages) and what the bot placed itself; not to protect it from the bot.
- [ ] Stored: world spawn, own spawn point / bed, nether + end portal locations (both sides), stronghold /
      end portal room, last death point (+ what was lost), home base, other places worth remembering.
- [ ] Speedrun state (`BeatMinecraftTask` variables) read from / written to it, so a run can continue after
      a restart.
- [ ] Loaded on world join, saved on change and on leave; in-game command to show / edit / clear entries.
- [ ] Not part of the shareable settings profiles (personal / per world, like the butler lists).

### 9. Aimed throws and shots (ender pearl, arrows, offensive PvP)
Today: `ThrowEnderPearlSimpleProjectileTask` takes a fixed target block (used only by `WaitForDragonAndPearlTask`) and
uses `ProjectileHelper.calculateAnglesForSimpleProjectileMotion`: no drag, no player velocity, start at the feet
(`getThrowOrigin` subtracts 0.1 from the feet position, vanilla throws from eye height - 0.1), only the first 3 blocks are checked
for a clear line. Nobody picks a target.
- [ ] **Trajectory core**, Minecraft-free and unit tested: simulate tick by tick (gravity, drag in air / water, thrower
      velocity, launch speed per projectile), block hits through a passed-in query → landing point, ticks, what it hits.
- [ ] **Aim solver** on top: yaw/pitch for a target point (flat and high arc), and for a moving target (lead by flight
      time) → the same solver serves pearls, bow/crossbow, snowballs, splash potions and later offensive PvP.
- [ ] **Landing spot search** for pearls: candidate positions in range, scored like strategies (safe ground, no lava /
      void / cactus, distance from the danger, distance to mobs, margin for aiming error).
- [ ] **`ThrowPearlTask`** (L1): equip, aim, throw, wait for the teleport, fail (2.4a) if it does not happen;
      replaces `ThrowEnderPearlSimpleProjectileTask`. Cost: ~5 fall damage, 1 s cooldown → not below ~3 hearts unless
      staying is certain death.
- [ ] **Panic strategies** for emergencies, as a `StrategyTask` instead of one fixed reaction. Lava: water bucket (not in
      the nether) / walk out / block up / pearl out. Surrounded at low health: run / wall / pearl. Fall without a
      bucket: pearl onto a near ledge is risky, last choice.
- [ ] Offensive use: pearl towards a fleeing player, bow aim with lead. Needs the solver only.
- Keep pearls needed for eyes of ender reserved (item values, step 7), except in certain-death cases.

### 10. Automated scenario runs (edge cases that are hard to reproduce by hand)
Each bug found in a run becomes a small scene that can be replayed, instead of summoning and placing things by hand.
- [ ] Scenario = setup commands (`/fill`, `/setblock`, `/summon`, `/give`, `/effect`, `/tp`), a task to run, a goal, a time
      limit and limits (min HP, max switches, max stationary time). YAML files in `scenarios/`, flat test world with a
      fixed seed; singleplayer only, commands through the integrated server.
- [ ] `@scenario <name>|all`: build the scene, reset player and bot, run, judge, clean up; result in chat and as
      `scenario` events in the decision log, flight recorder dump on failure. Several repeats, since fights are random.
- [ ] Unattended: start the client with a property that loads the test world, runs all scenarios and exits with a code
      and a report (`./gradlew :1.21.1:runClient` with an argument; later CI with a virtual display).
- [ ] First scenes, from the runs so far: lava edge on soul sand, lava in a tunnel with / without bucket, water pickup next
      to lava, arriving in a nether portal with soul sand around it, skeletons + hunger (meals finish), creeper during a
      meal, fall with bucket, several angry endermen, mobs around a spawner.
- [ ] Pure logic stays in unit tests (scheduler, arbiter, goals with a fake world such as `EscapeFromLavaGoal`).

### 11. Slot actions (inventory inputs)
Today nearly everything is `SlotHandler.clickSlot(..., PICKUP)`: pick up, put down, each followed by
`core.containerItemMoveDelay` (0.2 s). Taking the result out of a furnace costs two delays (`SmeltInFurnaceTask`: click the output,
next tick find a slot for the cursor). Only a few places use a shift click (crafting output, smithing, `ExtraSmelting`).
User, 2026-11-29.
- [ ] **Intents instead of clicks**: "move N of this from here to there", "take everything out", "make this slot hold N",
      "equip"; a planner turns them into the fewest actions. Pure and unit tested (slots + cursor + intent → list of actions,
      result simulated), like `ShoppingPlan.check`.
- [ ] Actions to choose from: shift click (QUICK_MOVE), right click (half / one), number keys and F (SWAP, no cursor needed), drag
      (QUICK_CRAFT, spread a stack over crafting slots), double click (PICKUP_ALL), Q / ctrl+Q (THROW).
- [ ] Where a shift click lands depends on the screen (furnace: fuel or input; player grid; hotbar first or last): table per screen
      type, verified against the server's answer.
- [ ] Afterwards: never leave something on the cursor at the end of an intent (source of the "breaking the cursor slot" tasks, of the
      tools "lost" for a moment and of blocked replanning in the shopping list).
- [ ] Delay per action type as a setting (some servers are picky), measured before / after: time in containers per run.
- First uses: furnace output + refill, crafting grid fill (drag), moving tools to the hotbar (SWAP).

### 12. Which block to mine (distance is not time)
The choice is AltoClef's, not Baritone's: `MineAndCollectTask` takes the nearest known block by a straight-line estimate
(`BlockScanner.getNearestBlock`, `BaritoneHelper.calculateGenericHeuristic`), `DestroyBlockTask` then gives Baritone that one
goal. Baritone only finds the way there. So an ore behind 20 blocks of stone wins against one 25 blocks along an open cave
(user, 2026-11-29).
- [x] Baritone's path finder estimates the way to the nearest few (`PathEstimate`, `GoalComposite`, own thread), changed only if clearly
      better (`TargetChoice`), setting `core.chooseBlockByTime`. **In-game check open.** See `docs/shopping-list.md` section 11.
- [ ] Exposed ores (air next to them, seen from a cave) preferred; veins: count how many are next to each other, the trip
      is shared (8 iron from one vein beats 8 single ones).
- [ ] The same estimate for drops, stations and the order of the shopping list steps (4c uses `StationCosts.walk`).
- [x] Estimate and real ticks are logged per target (`mine_target`, `mine_done`).
- [ ] Evaluate them after a few runs, compare before / after.

### 13. May AltoClef change Baritone's settings? (decision open)
Today it does, from three sides: fixed values on start (`AltoClef.initializeBaritoneSettings`), a stack of states
(`BotBehaviour`, push / pop, also `blockPlacementPenalty` and `blockBreakAdditionalPenalty`), and direct writes in tasks
(`BeatMinecraftTask` sets the placement penalty by block count, 10 / 7.5 / 5; `LootDesertTempleTask`, `CollectBucketLiquidTask`,
`ConstructIronGolemTask`). Direct writes and the stack can overwrite each other, and what the user set in Baritone is lost.
User, 2026-11-29: wanted, e.g. penalties depending on the inventory.
- [ ] Proposal: one owner (`BaritoneTuning`). Base = the user's Baritone settings, on top modifiers with a reason (task, inventory,
      tools), computed anew when an input changes; never written to disk, all restored on stop. Tasks ask for a modifier,
      nobody writes directly.
- [ ] **Few blocks** → placing costs more (the speedrun's 10 / 7.5 / 5 for everyone, smooth, and "keep N blocks for later steps").
- [ ] **Tools with low durability** → breaking costs more; with the last pickaxe that is needed for a goal, much more (the
      spare one is planned: `docs/procurement.md` 4.12).
- [ ] Further inputs: health / hunger (sprint, falls), no water bucket (falls, lava), night on the surface.
- [ ] Pure function inventory → modifiers, unit tested; changes logged (`baritone_tuning`) so a strange path can be explained.
- [ ] Setting to switch it off as a whole.
- Careful: changing costs while a path is being walked makes Baritone replan; only change at steps and with a margin.

### 14. Bugs collected while moving to the new system (no patches until then)
User, 2026-11-30: collect, don't patch one by one. Once everything has moved, settle the responsibilities first (who owns
movement keys, screens / cursor, furnaces), then fix these in that frame. Run: 2026-11-30 13:04 (`@gamer`, 1.21.1,
`2026-11-30_13-04-17.jsonl` + 3 dumps). "Shown" = log or code, "guess" = not proven.
- [ ] **Stuck in water, 55 s** (ticks 16945–17983 at 502,62,-604, until `@stop`; dump t17854). Needs a better solution for water as a
      whole (see also Misc, "getting to land is weak").
  - Shown: Baritone `pathing` in all 600 snapshots, forward held in all, jump in 390; bobs y 62.0–63.2 every 17 ticks and moves
    only 0.2 blocks sideways, hitbox against the west / north edges of its cell.
  - Shown: not AltoClef's swim-up (`WorldSurvivalService.handleDrowning` only runs while Baritone is *not* pathing). Baritone has its
    own: `Movement.update()` forces jump in liquid below `dest.y + 0.6`; the jump pattern fits `dest.y` = 62.
  - Guess: that jump keeps it from following its path. Not proven: path nodes, yaw, collision, air and the owner of a key are not logged.
  - Shown: the safety net can't fire. `UnstuckSource.checkStuckInWater` wants 100 positions, but clears them on every ground
    contact, and the bobbing touches the ground in 35 of 600 ticks.
  - Logging needed: current movement (src / dest / type), yaw, collision, air, who holds a key (AltoClef or Baritone).
- [ ] **Crafting table loop until ESC** (best match: ticks 3672–3785, 13:07:20–13:07:26, four stone tools, first one `stone_axe`).
  - Shown: every 20 ticks the same: "Receiving output" 3 times ("Picking up output"), 6 times over, the axe never counts as there.
    Screen gone at 3785, reopened at 3786, axe done at 3792. `_craftResetTimer` (10 s +) had not fired yet.
  - Guess: the recipe click (`craftAll`) fills the grid for 2 axes, so one is picked up to the cursor instead of shift-clicked; cursor
    and recipe click then undo each other or client and server disagree. Screens are not logged, so whether the table itself
    opened and closed can't be seen (the log shows no reopening before 3785).
  - Goes with the intents of 11; log screen changes and cursor content.
  - P2a (`docs/procurement.md` 4.3): the grid is filled for exactly as many as needed, then shift-clicked. Run 23:18: 3 tools at a table without a loop. Run 23:48: four at once (`@gamer`) in 31 ticks.
- [ ] **Placing the table is thrown out by clearing the 2x2 grid** (ticks 3638–3667, 21341–21365): "Breaking the crafting grid" takes over the tick
      after placing starts, ~25 ticks each; again in run 14:48 (828–862). At 21372 the speedrun then switched to mining and back ("Forcing timer").
      P2a: placing belongs to the craft process, the grid is emptied before and all at once. Run 23:18: placed and opened in 14 ticks, nothing in between.
- [ ] **The step doesn't use what the plan meant it to** (run 14:48, `@get wooden_door` with one oak and one birch log): the plan had made the table
      of birch (tick 674, 812 "uses birch_planks 4"), so that oak stays for the door. The crafting task took the 4 oak planks (it takes
      what there is most of), so the plan needed another log (881–977, ~100 ticks). `Step.uses` has to reach the task that carries it out.
      P4b (`docs/procurement.md` 4.7): what another step needs is kept. **In-game check with two kinds of wood open** (run 23:48 had only spruce).
- [ ] **Furnace extras: fill it up** (user): with extras on, put in the whole amount that fits instead of working it out item by item.
  - Shown: extras go in one at a time. `ExtraSmelting.tick` returns null as soon as the slot isn't empty, which stops its own move task
    after the first item (beef x3, x2, x1 at 13244, 13456, 13672, each ~200 ticks).
  - Shown: `SmeltInFurnaceTask` ("Moving Materials") passes the *remaining* amount to `MoveItemToSlotTask`, which expects the *total* in the
    slot, so a new task per item (iron x4, x3, x2, x1 at 12398–12418).
  - To decide: today extras only use leftover heat. Filling up needs fuel and waiting time for them, or coming back later (see
    step 7 and "task delay timers" in Misc).
- [ ] **Waiting at the furnace**: 801–1201 ticks per batch standing still (10256, 12438, 14810, 19044), about 4000 ticks in the run.
- [ ] **One table per item**: placed and picked up again for nearly every craft, e.g. two within 200 ticks at 21340 and 21485.
- [ ] **Shield back and forth in the blaze fight** (dump t36445): Mob Defense "shield" ↔ User Tasks, 6 switches in 99 ticks; shield goes
      down, the task walks back into range, shield goes up. 7 times in all, until 39073.
- [ ] **Death in lava in the nether** (tick 40416, 14 HP when falling):
  - Shown: Baritone's path ended at a ledge (40289, y 41.9), then a fall of ~12 blocks into a lava lake. MLG: "No clutch item" (water
    doesn't work there), nothing else was tried.
  - Shown: 110 ticks in lava, moving 2.5 blocks. `EscapeFromLavaTask` switches every 10–20 ticks between "Completing goal" (no forward)
    and "stepping away". Reached the surface once (40396, y 32.0), started to eat and sank again.
  - Guess: the goal has no reachable land, so it waits for a path. See "panic strategies" in 9.
- [ ] **Log noise**: "Blacklist" lines (783) and coordinate scores (about 5400 lines, 13:29–13:32) in `latest.log`; path estimate stats.
- [ ] **Not logged**: attacker / damage source, screens, inventory around crafting (see above).
- [ ] **Goes hungry on long searches** (run 15:33, `@get wheat`: 20 → 6 hunger in 200 s, nothing eaten, nothing in the inventory, stopped by hand).
  - Shown: the Food source can't become active with the default settings: `minimumFoodAllowed` = 0, and it asks `foodScore < 0`. Only the food in
    the inventory counts, not the hunger. So outside the speedrun nobody ever gets food.
  - Decided: the inventory manager registers food (and worn tools, blocks, ...) on the shopping list, `docs/procurement.md` 2.5, P5b.
  - P5b-1 (`docs/procurement.md` 4.11): food goes on the list. Run 2026-12-01 19:38: fine for `@goto`.
  - [ ] Not seen in game: refill and cook between the steps of a list (`@get iron_pickaxe`, no food, animals near); urgent (hunger 10, nothing to eat, in the
        middle of a step, `/effect give @s minecraft:hunger 60 60`); `backupFoodTicks` 0; raw chicken and potatoes; only one kind known and too few of it.
- [ ] **Repair enchanted tools** (user, 2026-12-01) instead of replacing them: anvil (levels), mending, or two of a kind on the grindstone / in the grid (takes the enchantments).
      Nothing there repairs today; put an enchanted tool aside before it breaks. Goes with P5b-2 (`docs/procurement.md` 4.12): that only makes a new plain one.
- [ ] **A saved iron pickaxe counts as a pickaxe** (found in code, not seen): `StorageHelper.shouldSaveStack` doesn't use it below 30 uses for stone (below 8 only for diamonds),
      planner and requirement think it can be used. With no other one the block would be mined by hand.
- [ ] **Hits animals with the pickaxe** (user, run 2026-12-01): without a sword `AbstractKillEntityTask.bestWeapon` keeps whatever is in the hand, so a pickaxe wears out
      (2 uses a hit). Wanted: axe, else the hand or something without durability; never the last pickaxe.
- [ ] **A crafting table too many** (run 2026-12-02 17:04, ticks 1237–1462): crafted one for the spare pickaxe, the step then asked for a table again (`plan_requirement`),
      2 more logs; later another one was crafted. Placed and not found again, or crafted into the furnace plan? Not looked into.
- [ ] **Eating by the situation** (user, 2026-12-01), independent of getting food: in a fight for saturation, otherwise what fills the bar best. The situation
      (fight, fleeing, trip, ...) over the event bus. Today `EatingService` asks flags; "fits exactly" only counts below 15 hunger, so never for food
      with 5 points or less (bread, raw meat): that waits for 10.
  - Which food (user): golden apples and golden carrots only if health is missing too, to heal. Otherwise the small stuff first, so that slots get free again.
  - Task hints too (user, idea, not decided): today `TaskHints`, collected anew every tick from the active task path. `suppressEating`, `enteringPortal`, `combatTarget`, `forceFieldRange`.
- [ ] **Cooks in small parts** (run 2026-12-01 19:38, `@goto`): of 10 porkchops only 2 were cooked (all of them seemed to cost more than `backupFoodTicks`), 5 minutes later
      6 more, with a new table and furnace each time (about 1000 and 600 ticks before the cooking began). The furnace is left behind; once it is built, the rest costs little.
- [ ] **Explores through water** (run 16:49, `@get wheat`: 89 of 280 s in water, two stretches).
  - Shown: while exploring NNE (from tick 2887, score 1.00) 303 blocks in 96 s, about half the walking speed; the heading was not changed
    again for 1921 ticks (a kept heading isn't logged, nor the water share of a heading).
  - Shown: on the way to the hay (5522–5909) at y 62.6, about 2 blocks per second: not exploring, that is Baritone's path to a block.
  - Code: the heading is judged along one line of 160 blocks, checked every 300 ticks; Baritone gets a goal 400 blocks ahead and goes there as it likes.
    Water costs it 9.1 per block against 3.6 sprinting, so it swims wherever the way around is more than 2.5 times as long.
  - Guess: both add up. To look at: waypoints on land instead of one far goal, a higher cost of water (13), boats; log the water share.
- [x] **Mines a whole hay bale stack for one wheat** (same run, 6169–6370): 10 hay blocks, 3 picked up, one would have done. `CollectWheatTask` asks for 99999999 hay, so
      "enough drops are lying there" is never true (`DropOrMine`). P2b, run 23:18: 1 hay block for 1 wheat. One of many wrong amounts, goes with the new procurement (`docs/procurement.md`).
- [x] (P0 of `docs/procurement.md`, checked in game) **The block scanner goes through chunks only diagonally** (code, `BlockScanner.rescan`: the 4 neighbours are x±1 and z±1 together): from one place it
      reaches only every second chunk, like the black squares of a chess board. Walking into the next chunk swaps the colour, standing still doesn't.
- [ ] **Stands 100 ticks before a table it can't click** (run 2026-11-30 23:18, ticks 1321–1422): `InteractWithBlockTask` at a table about 5 blocks above, then "Move away"
      and it works at once. Again in run 23:48 (839–1023: 121 ticks standing, 63 moving away, the table 3 above). Costs more than all the crafting.
- [ ] **Mob defense keeps control without a task for 100 ticks** (same run, 2492–2592, dump t2592): "dodge_projectiles", lingering, nothing done, HP 9.2, the user task waits.
- [ ] **Stands for 88 s above logs it can't reach** (run 2026-11-30 23:31, `@get planks 5`, 143 s in all; ticks 778–2532). Shown: only logs at y 3 and -9 were known, the bot stood at
      y 67–70 right above them (611, 728 and 415 ticks, "Getting to block"), until each was given up; then trees at 130 blocks were taken at once.
      `MineTargets` found no way (`currentTicks` -1 at 2544), but with one kind of candidate there was nothing to change to. Guess: no pickaxe and no blocks, and
      `progressChecker` is reset as long as Baritone is "pathing".
- [ ] **A log too few** (same run, 656–800): without the list the table takes the planks collected for the pickaxe, another log has to be fetched. Goes with P4 (the plan
      counts the table).
- [ ] **Containers are never used to get items** (code): `ResourceTask.allowContainers` is false and nobody sets it true, so the "container" strategy is dead.
- [ ] **Changes the animal in the middle of the fight** (run 2026-12-01 00:22, `@get leather 2`, ticks 3202–3292: 5 times in 90 ticks among some cows, a kill in between). Code:
      `AbstractDoToClosestObjectTask` takes any newly closest one it hasn't tried yet ("Trying out NEW pursuit"), a hit one isn't kept.
- [ ] **The shopping list picks up beside its step** (same run, 3264, 5492, 6487): `ResourceTask`'s "pickup" strategy takes over from the process for goal items, also in the
      middle of replanting. Nothing got lost (the process goes on at once), but it is done twice. `ShoppingListTask.shouldAvoidPickingUp`.
- [ ] **Swims after a cow it knows** (same run, 787–1243: 37 blocks in 433 ticks at y 62, not reached, stopped by hand). Walking cost counts water like land, so the offer
      was 680. Guess: same cause as "Explores through water".
- [ ] **Swims along the coast** (run 2026-12-01 15:18, `@goto 1000 1000`: 93 of 148 s in water; user: 3 blocks beside the shore). Shown in Baritone's code: grass and ferns are in
      `blocksToAvoid` (`AltoClef.initializeBaritoneSettings`, since 2022), so they are obstacles that have to be broken: about 6.6 per block instead of 3.6, tall grass 8.6, and no
      diagonal steps (2 blocks instead of one: 13.3). Water costs 9.1, diagonally 12.9. At hunger 6 and below there is no sprinting either (4.6). Guess: that is why the water wins beside
      a meadow. Probably part of "Explores through water" and "Swims after a cow it knows". To try: take grass and ferns out of the list.
- Not covered by the run at 13:04: the shopping list (`@gamer` doesn't use it) and the lone zombie (no such decision in the log), still open.

## Misc
- Water: getting to land is weak. Placing a crafting table/furnace no longer targets water spots, switches to
  `GetOutOfWaterTask` when no dry spot is reachable, and an existing container is preferred over continued
  placing (2026-11-28). But swimming to land itself (Baritone in open water, `GetOutOfWaterTask` vs.
  `UnstuckChain` both escaping) still did not reach land within ~15 s in an ocean test.
  Idea for later: use Tungsten as a second pathfinder (e.g. for water/swimming) next to Baritone.
- Implement configs. (→ roadmap 1)
- Allow any bed color when crafting beds from wool. (→ roadmap 2, "must match" groups)
- Add cherry blossom wood as a valid wood type or something? It doesn't seem to work properly atm.
- Maybe add some sort of system that finds and uses seed of the current world?
- Ideas from the baseline speedruns (2026-11-28), to consider at the very end:
  - Task delay timers: don't stand next to a furnace while it smelts; do other work and come back when done
    (ties in with the shopping list, step 4).
  - With enough armor, ignore annoying mobs (zombies, skeletons) instead of fighting or fleeing; only deal with
    them when they actually threaten (ties in with MobDefense as a SURVIVAL source, step 4 of the task architecture).
  - ~~Item drops not visible in the decision log~~ → done: inventory snapshot every minute, `item_lost` / `item_drop`
    for tools, weapons, armor (branch `feature/baseline-metrics`).


- **Spawners and trial chambers** (baseline run 2026-11-29 10:18: in for beds at tick ~28000, fights with breezes, spiders,
  bogged at 28000–28700 and 33600–34900, still in there at 37000; user: mob defense traps itself in there). The code
  knows spawners only for blazes, silverfish and chests; trial spawners / vaults not at all (1.21+, version guard).
  Decided: only these two; no avoiding of beds, no breaking of spawners.
  - [x] **Near a spawner only defend** (branch `feature/spawner-defense`, **in-game check open**): `SpawnerZones` (normal and
        trial spawners within `defense.spawnerRange` 16): no "kill" / "overwhelmed", the force field, shield, creeper and
        fleeing at low health stay. Furnaces / smokers are not placed there (moves out, gives up after 30 s).
  - [x] **General net**: `DefenseStall` (pure, tested): mob defense in control for `defense.stallSeconds` (60) within 24 blocks
        → leaves (`leave_area`, max 20 s), then only defends there for 2 min; logged as `defense_stalled`.
  - [x] Both off while the user task (even interrupted) contains an `IFarmsMobs` task (mob drops, blaze rods, endermen, hero).
  - [ ] Left: moving out before building a nether portal (it needs the lava that may be in the zone).

## Common death causes
- Improve escaping from lava. (2026-11-28, 4b test: 72 ticks "Completing goal" without moving. Cause: the eat
  key stayed down, which raises the offhand shield once the bot is full → 20 % speed. Fixed, and the escape now pours a
  water bucket into the surface lava it touches (checked in game: out of the lava 2 ticks after
  aiming, 4 of 4, no damage; without a full bucket 39 ticks, 2 HP). More options: panic strategies in step 9.)
- Lava edge (baseline run 2026-11-29 10:18, the death at tick 62430): on soul sand beside a lava lake in the nether, hitbox
  touching it; the escape goal only looked at the same height, so Baritone was "at goal", and the bot jumped on the spot
  for 320 ticks, catching fire at every landing. Built: goal also checks one block lower, no jumping outside lava,
  walks by hand after a while without moving. Reproduced in game (session 2026-11-29 11:24): out after 48 and
  76 ticks, 1 HP lost (before: dead); then less wobbling (path gets 40 ticks, direction kept, jumps only when really in it). Also: `GetWithinRange…` led along that edge.
- Shield ↔ eating at low health (2026-11-29, 6 switches in 10 s, HP 8 → 6.4): needing to eat suppresses mob defense, the
  next arrow raises the shield and cancels the meal. Built in 4c-1: one owner for the right mouse button
  (`UseKeyArbiter`); in game no thrashing and 7 meals finished. Once 7 s
  "trying to eat" without a meal (chat probably open): now dumped as `eating_stuck`.
- Prevent from looking endermen in the eyes.
- Enderman hunt (`KillEndermanTask`): don't chase and attack directly. Look for a safe spot first (flat, no cliff /
  lava / void nearby, ideally a 2-block-high roof so the enderman can't reach — or stand under it), then provoke the
  enderman by looking at it and let it come. Today the bot sometimes does risky moves at cliff edges to reach one;
  baseline run 6 died to an enderman (HP 18.8 → 0 while Mob Defense stayed at 0).
  - [x] **One at a time, at most two** (branch `feature/enderman-hunt`, **in-game check open**): `combat.HuntPolicy` (pure,
        tested) locks one target, never provokes another while one is angry, retreats with more than
        `endermanHunt.maxAngry` (2) or at `retreatHealth` (8), starts nothing below `startHealth` (14, waits up to
        `maxRecoverSeconds`). Decisions with the number of angry ones are logged as `hunt`.
  - [x] Don't provoke by accident: `HitEndermanTask` looks at the body and avoids sword sweeps on calm ones (axe, or waits
        up to 1 s); the force field skips such hits; mob defense's "kill" only goes for mobs that are hostile right now
        (by class it chased calm endermen at low health).
  - [ ] Left: look while walking (Baritone) can still meet the eyes of others; safe spot / roof before provoking.
- Fleeing and gear (user, 2026-11-29):
  - [x] A single zombie (grown up, empty hands) is fought from `defense.loneFightHealth` (12) on, also by hand. **In-game check open.**
  - [ ] When it has to flee, consider **gearing up first** (sword, shield, armor; recipes and inventory are known, the planner can tell what is missing and
        how far it is), if it is "overwhelmed" again and again at the same place.
  - [ ] After running from a mob, look for another ore close by instead of going back to the same one.
  - [ ] **Armor for combat-heavy targets** (was 4d of the shopping list, not urgent). Maybe not a prerequisite in the plan but decided by the
        mob defense, which knows how dangerous it is (user, 2026-11-30). Settle it when everything has moved.
  - [ ] A real estimate instead of `canDealWith`: hits needed (weapon, cooldown) against hits taken (armor, number, kind, reach).
- Do not hit pigmen in the nether (or implement a special behaviour when do).
- Maybe avoid bastions somehow?
