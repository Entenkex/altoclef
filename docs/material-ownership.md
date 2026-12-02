# Requirements of a task: who gets the material (task layers) — draft

Built so far: M1 (`tasksystem/requirements`, `Task.fetch`, `util/CatalogueRequirements`). Part of roadmap step 5 (layers, `docs/task-architecture.md` 2.5). 19 of the 28 known layer violations are the same thing: a process
(L2: craft, smelt, smith, store, place a station) notices that something is missing and gets it itself (L3).

## 1. Today

| Process | Gets by itself | Violations |
|---|---|---|
| `CraftInInventoryTask`, `CraftInTableTask` / `DoCraftInTableTask` | ingredients (`CollectRecipeCataloguedResourcesTask`) | 4 |
| `SmeltIn{Furnace,Smoker,BlastFurnace}Task` | material, fuel | 9 |
| `DoStuffInContainerTask` | the station's block | 1 |
| `UpgradeInSmithingTableTask` | tool, template, ingot | 2 |
| `StoreIn{Container,AnyContainer,Stash}Task` | what is to be stored, a chest | 3 |

What follows from it:
- **Two planners.** The shopping list knows what each step uses. The crafting task works it out again and takes what there is most of:
  the table of oak instead of birch, one more log (run 2026-11-30 14:48). `Step.uses` ends at the step.
- **Processes are `ResourceTask`s** to get the "have I got it" check, and bring pick up / loot / mine along, inside an open screen.
- **Nobody owns the screen and the cursor**: goal, process and slot tasks each close it, clear the grid or put the cursor away (25 calls of
  `closeScreen`). The table placing is thrown out by "Breaking the crafting grid" of the `ResourceTask` above it.
- **Three nearly equal smelting classes** (about 1240 lines together).

## 2. Proposal: requirements

Any task can register **requirements**; it only starts when they are met (user, 2026-11-30). The task says *what*, never *how*.

```java
protected void requirements(Requirements r) {       // Task, default: none
    r.items(target);                                // any of these, so many (built)
    r.tool(MiningRequirement.STONE);                // this and the following come with the steps that need them
    r.station(Blocks.CRAFTING_TABLE);               // reachable or in the inventory
    r.dimension(Dimension.NETHER);
}
```

```
Task.tick:  finished?              → as today
            requirement missing?   → started: stop it first (onStop closes its screen)
                                     sub = provider.get(requirement)      ← not started, no onStart / onTick
            else                   → onStart, onTick as today
```

- **Who gets it**: a `RequirementProvider` the task system knows, set on start (like `TaskSystemListener`). Today's one asks the catalogue (L3). So no task
  needs to know one of a higher layer, and no wrapper goal per process.
- **Checked while running too**, not only before: material can get lost, a pickaxe breaks. A requirement is a function of the inventory, counted with the
  grid, the furnace and the cursor, else it would start collecting in the middle of a craft.
- **What is missing is known beforehand**, all of it: readable without starting (shopping list, `@tasks`, score of a strategy: a strategy with
  much missing is far away). With failures it would come out one at a time.
- **Circles** (the table needs planks, which need ...): a requirement that is already being fetched further up fails the task instead of nesting.
- **Back and forth**: the requirement has a count, it is fetched until all of it is there.
- Every fetch is logged (`requirement`: task, what, how many).
- A task that must not go away from what it does (emergencies, MLG, fights) has none.

It is more than group 1: `InteractWithBlockTask` (bucket), `PickupDroppedItemTask` (pickaxe), `GetToBlockTask` (dimension) and the portal's buckets are
requirements as well. So **25 of 28** go this way; left is the portal itself (2, `EnterNetherPortalTask`) and `PlaceBlockTask.getMaterialTask`
(1, a static helper for others).

New processes (L2, no `ResourceTask` any more): `CraftProcess`, `SmeltProcess` (one class for furnace, smoker, blast furnace), `SmithProcess`, `StoreProcess`. The
"have I got it, is it lying there, is it in a chest" part stays in `ResourceTask`, one per obtained item: `ObtainTask(item, count, process)`.

### 2.1 The plan's material reaches the craft
`ShoppingListTask` passes `Step.uses` on to the process, which registers exactly that as its requirement (`CraftTarget` already takes a function
ingredient → items). Without a plan: as today, what there is most of.
- **The recipe book can't do this**: the server fills the grid with whatever fits. With fixed material the recipe book is only applicable if
  nothing else in the inventory fits the slot, otherwise by hand (existing strategies). By hand costs about 0.2 s per slot.

### 2.2 Stations
`DoStuffInContainerTask` becomes "open a station": walk or place (decided by `StationCosts`, as today). `r.station(...)` is met if one is worth walking to
or in the inventory. No more getting it from inside.

### 2.3 Furnaces
- One `FurnaceJob` (pure): what is in the slots, what is wanted, the inventory → what to put in next. Replaces the amounts worked out twice in
  each class. Total, not the rest, goes to the slot task (bug: iron x4, x3, x2, x1).
- Extras belong to the same job: fill up in one go instead of one item at a time (bugs in TODO 14).

### 2.4 Screen and cursor
The process that opens a screen owns it and closes it, with an empty cursor. Goals and slot tasks don't close anything. Only as far as the
processes above are touched; the rest goes with the slot actions (TODO 11).

## 3. Steps

**From M2 on replaced by `docs/procurement.md`** (2026-11-30): crafting is P2, the plan's material P4, smelting to storing P6, the rest goes with the sources.

Each compiles on all versions, has tests and an in-game check, and shortens `task-layer-violations.txt`.

| Step | Content | Violations | Behaviour |
|---|---|---|---|
| M1 ✓ (checked in game: nothing broken; no `requirement` event yet, the callers get the items themselves) | `Requirements` in `Task` + provider (tests without Minecraft), one pilot: `InteractWithBlockTask` (bucket) | 28 → 27 | unchanged |
| M2 | Crafting | 27 → 23 | unchanged |
| M3 | Material from the plan (2.1) | — | new: the table is made of the planned wood |
| M4 | Smelting in one class, `FurnaceJob`, extras | 23 → 14 | new: fills up |
| M5 | Stations (2.2) | 14 → 13 | unchanged |
| M6 | Smithing, storing | 13 → 8 | unchanged |
| M7 | Pickaxe, dimension, portal buckets | 8 → 3 | unchanged |

## 4. Risks
- `Task.tick` is under everything: M1 changes nothing for tasks without requirements, covered by the lifecycle tests.
- `BeatMinecraftTask` checks for classes (`SmeltInFurnaceTask`, `SmeltInSmokerTask`, `DoStuffInContainerTask`), `CraftItemPriorityTask` makes crafting tasks
  itself, squashers merge `CraftInTableTask`s, `StorageHelper` looks for a running `CraftInInventoryTask`. All have to move along; the speedrun
  changes as little as possible (its own step 6).
- Going back and forth between collecting and crafting when counting is wrong (items in the grid): tests with inventories in between.
- M2 touches every crafted item: in-game check with a few of each kind and `@gamer` until the stone tools.

## 5. Open questions
1. **Extras in the furnace**: fill up, and then? (a) only as many as the fuel that is burning anyway, but at once; (b) also put in
   more fuel and wait for all; (c) put in more, take the wanted ones and come back later (needs the delay timers). Proposal: (a) now, (c) later.
2. **Fixed material**: always, or only if the other material is needed later? Proposal: only then, the recipe book is faster.
3. **Station walk or new**: stays a decision of the process (2.2), or of the plan? Proposal: process now, the plan counts with the same costs already.
