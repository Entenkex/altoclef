package adris.altoclef.planning;

import adris.altoclef.planning.ResourceInfo.Kind;
import adris.altoclef.planning.ShoppingPlan.Step;
import adris.altoclef.recipes.CraftDepth;
import adris.altoclef.recipes.FallbackRecipes;
import adris.altoclef.recipes.IngredientResolver;
import adris.altoclef.recipes.Recipe;
import adris.altoclef.recipes.RecipeRegistry;
import adris.altoclef.recipes.Station;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Plans with the shipped fallback recipes and a small catalogue. Every plan is played through.
 */
class ShoppingPlannerTest {

    private static final String[] PLANKS = {"oak_planks", "birch_planks", "spruce_planks"};
    private static final String[] LOGS = {"oak_log", "birch_log", "spruce_log"};

    private static final Map<String, ResourceInfo> CATALOGUE = catalogue();
    private static final RecipeRegistry REGISTRY = registry();

    private static RecipeRegistry registry() {
        RecipeRegistry registry = new RecipeRegistry();
        registry.addAll(FallbackRecipes.loadFromClasspath(new ArrayList<>()));
        return registry;
    }

    private static Map<String, ResourceInfo> catalogue() {
        Map<String, ResourceInfo> map = new LinkedHashMap<>();
        for (ResourceInfo info : List.of(
                ResourceInfo.of("log", Kind.MINE, LOGS),
                ResourceInfo.of("sand", Kind.MINE, "sand"),
                ResourceInfo.of("oak_log", Kind.MINE, "oak_log"),
                ResourceInfo.of("birch_log", Kind.MINE, "birch_log"),
                ResourceInfo.of("planks", Kind.CRAFT, PLANKS),
                ResourceInfo.of("oak_planks", Kind.CRAFT, "oak_planks"),
                ResourceInfo.of("birch_planks", Kind.CRAFT, "birch_planks"),
                ResourceInfo.of("wooden_door", Kind.CRAFT, "oak_door", "birch_door", "spruce_door"),
                ResourceInfo.of("stick", Kind.CRAFT, "stick"),
                ResourceInfo.of("wool", Kind.OTHER, "white_wool", "black_wool"),
                ResourceInfo.of("bed", Kind.CRAFT, "white_bed", "black_bed"),
                ResourceInfo.of("stone_tool_materials", Kind.MINE, "cobblestone", "cobbled_deepslate", "blackstone").withTier(1),
                ResourceInfo.of("cobblestone", Kind.MINE, "cobblestone").withTier(1),
                ResourceInfo.of("coal", Kind.MINE, "coal").withTier(1),
                ResourceInfo.of("raw_iron", Kind.MINE, "raw_iron").withTier(2),
                ResourceInfo.of("diamond", Kind.MINE, "diamond").withTier(3),
                ResourceInfo.of("cobweb", Kind.SHEAR, "cobweb").withTool("shears"),
                ResourceInfo.of("water_bucket", Kind.OTHER, "water_bucket").withInputs(Map.of("bucket", 1)),
                ResourceInfo.of("netherite_ingot", Kind.OTHER, "netherite_ingot").withTier(4),
                ResourceInfo.of("netherite_pickaxe", Kind.SMITH, "netherite_pickaxe")
                        .withInputs(Map.of("diamond_pickaxe", 1, "netherite_ingot", 1)).withStation("smithing_table"),
                ResourceInfo.of("iron_ingot", Kind.SMELT, "iron_ingot"),
                ResourceInfo.of("wheat", Kind.CROP, "wheat"),
                ResourceInfo.of("hay_block", Kind.CRAFT, "hay_block"),
                ResourceInfo.of("leather", Kind.MOB, "leather"),
                ResourceInfo.of("rabbit_hide", Kind.MOB, "rabbit_hide").withPerKill(0.5),
                ResourceInfo.of("charcoal", Kind.SMELT, "charcoal"),
                // a circle: the only recipe needs the block, the block needs the ingot
                ResourceInfo.of("gold_ingot", Kind.CRAFT, "gold_ingot"),
                ResourceInfo.of("gold_block", Kind.CRAFT, "gold_block"))) {
            map.put(info.name(), info);
        }
        for (String item : List.of("crafting_table", "furnace", "wooden_pickaxe", "stone_pickaxe", "iron_pickaxe",
                "diamond_pickaxe", "iron_sword", "bucket", "shears", "torch", "chest", "iron_block", "smithing_table", "beacon", "anvil",
                "sandstone", "chiseled_sandstone", "sandstone_slab", "sandstone_stairs")) {
            map.put(item, ResourceInfo.of(item, Kind.CRAFT, item));
        }
        return map;
    }

    /** hay ← block or 9 wheat, wheat ← crop or hay (found by itself), sandstone ← block or 4 sand */
    private static final Map<String, List<ResourceInfo>> ALTERNATIVES = Map.of(
            "hay_block", List.of(ResourceInfo.of("hay_block", Kind.MINE, "hay_block")),
            "anvil", List.of(ResourceInfo.of("anvil", Kind.MINE, "anvil").withTier(1)),
            "sandstone", List.of(ResourceInfo.of("sandstone", Kind.MINE, "sandstone").withTier(1)));

    private static ShoppingPlanner.Priced priced(Map<String, Integer> inventory, Set<String> stations, Map<String, Finder.Found> world,
                                                 ShoppingPlanner.Goal... goals) {
        ShoppingPlanner.Priced result = planner().planWithOffers(List.of(goals), inventory, stations,
                way -> way.kind().fromRecipe() ? Optional.empty() : Optional.ofNullable(world.get(way.name() + ":" + way.kind())));
        assertEquals(Optional.empty(), result.plan().check(inventory, stations), () -> "does not work out: " + result.plan().steps());
        return result;
    }

    private static ShoppingPlanner planner() {
        Map<String, Set<String>> names = new LinkedHashMap<>();
        Set<String> single = new HashSet<>();
        CATALOGUE.forEach((name, info) -> {
            names.put(name, new LinkedHashSet<>(info.items()));
            if (info.items().size() == 1) single.addAll(info.items());
        });
        Set<String> raw = new HashSet<>();
        CATALOGUE.values().stream().filter(i -> !i.kind().fromRecipe()).forEach(i -> raw.addAll(i.items()));
        return new ShoppingPlanner(CATALOGUE, ALTERNATIVES, REGISTRY,
                new IngredientResolver(names, single, Set.of(), CraftDepth.compute(REGISTRY, raw)),
                Map.of("minecraft:coal", 8.0, "minecraft:charcoal", 8.0), "minecraft:coal");
    }

    private static ShoppingPlanner.Goal goal(String name, int count) {
        return new ShoppingPlanner.Goal(name, CATALOGUE.get(name).items(), count);
    }

    private static Map<String, Integer> inventory(Object... pairs) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) result.put("minecraft:" + pairs[i], (Integer) pairs[i + 1]);
        return result;
    }

    private static ShoppingPlan plan(Map<String, Integer> inventory, Set<String> stations, ShoppingPlanner.Goal... goals) {
        ShoppingPlan plan = planner().plan(List.of(goals), inventory, stations);
        assertEquals(Optional.empty(), plan.check(inventory, stations), () -> "does not work out: " + plan.steps());
        return plan;
    }

    private static ShoppingPlan plan(Map<String, Integer> inventory, ShoppingPlanner.Goal... goals) {
        return plan(inventory, Set.of(), goals);
    }

    private static List<String> names(ShoppingPlan plan) {
        return plan.steps().stream().map(Step::name).toList();
    }

    private static Step step(ShoppingPlan plan, String name) {
        return plan.steps().stream().filter(s -> s.name().equals(name)).findFirst().orElseThrow();
    }

    private static final Set<String> TABLE = Set.of("minecraft:crafting_table");

    @Test
    void wheatFromHayCloseByAndOnlyAsMuchAsNeeded() {
        Map<String, Finder.Found> world = Map.of("hay_block:MINE", new Finder.Found(100, 10));
        ShoppingPlanner.Priced one = priced(Map.of(), TABLE, world, goal("wheat", 1));
        // run 2026-11-30 16:49: 10 were mined
        assertEquals(Map.of("hay_block", 1), one.plan().raw());
        assertEquals(List.of("hay_block", "wheat"), names(one.plan()));
        assertEquals(Map.of("hay_block", 2), priced(Map.of(), TABLE, world, goal("wheat", 10)).plan().raw());
        assertEquals(Map.of("hay_block", 1), priced(inventory("wheat", 3), TABLE, world, goal("wheat", 10)).plan().raw());
        assertEquals(Kind.CRAFT, one.offers().get("wheat").get(0).way().kind());
        assertEquals(2, one.offers().get("wheat").size());
    }

    @Test
    void theNearerWayWins() {
        Finder.Found near = new Finder.Found(50, 20), far = new Finder.Found(3000, 20);
        assertEquals(Map.of("wheat", 5), priced(Map.of(), TABLE, Map.of("hay_block:MINE", far, "wheat:CROP", near), goal("wheat", 5)).plan().raw());
        assertEquals(Map.of("hay_block", 1), priced(Map.of(), TABLE, Map.of("hay_block:MINE", near, "wheat:CROP", far), goal("wheat", 5)).plan().raw());
        // known beats unknown
        assertEquals(Map.of("hay_block", 1), priced(Map.of(), TABLE, Map.of("hay_block:MINE", far), goal("wheat", 5)).plan().raw());
        assertEquals(Map.of("wheat", 5), priced(Map.of(), TABLE, Map.of("wheat:CROP", far), goal("wheat", 5)).plan().raw());
    }

    @Test
    void nobodyLooksForAPlacedBlock() {
        // 9 wheat have to be searched too, but a hay block may not exist at all
        assertEquals(Map.of("wheat", 9), priced(Map.of(), TABLE, Map.of(), goal("hay_block", 1)).plan().raw());
        assertEquals(Map.of("hay_block", 1), priced(Map.of(), TABLE, Map.of("hay_block:MINE", new Finder.Found(500, 1)), goal("hay_block", 1)).plan().raw());
    }

    /** Deep: block, ingot, ore, pickaxe, stone, pickaxe, stick, planks, log. It counted as impossible (2026-11-30 22:35). */
    @Test
    void longWaysArePossibleToo() {
        ShoppingPlanner.Priced plan = priced(Map.of(), Set.of(), Map.of(), goal("anvil", 1));
        assertEquals(Kind.CRAFT, plan.offers().get("anvil").get(0).way().kind());
        assertEquals(31, plan.plan().raw().get("raw_iron"));
        assertFalse(plan.plan().raw().containsKey("anvil"));
    }

    @Test
    void whatIsThereIsCheap() {
        ShoppingPlanner.Priced plan = priced(inventory("hay_block", 1), TABLE, Map.of("wheat:CROP", new Finder.Found(50, 20)), goal("wheat", 5));
        assertTrue(plan.plan().raw().isEmpty());
    }

    @Test
    void aPickaxeCosts() {
        // 4 sand by hand, or one block with a pickaxe that has to be made first
        Map<String, Finder.Found> world = Map.of("sand:MINE", new Finder.Found(60, 40), "sandstone:MINE", new Finder.Found(60, 40));
        assertEquals(Map.of("sand", 4), priced(Map.of(), Set.of(), world, goal("sandstone", 1)).plan().raw());
        assertEquals(Map.of("sandstone", 1), priced(inventory("stone_pickaxe", 1), Set.of(), world, goal("sandstone", 1)).plan().raw());
    }

    @Test
    void circlesAreNotPossible() {
        // hay from wheat from hay ...
        ShoppingPlanner.Priced plan = priced(Map.of(), TABLE, Map.of(), goal("hay_block", 1));
        assertTrue(plan.plan().isComplete());
        for (List<Offer> offers : plan.offers().values()) assertTrue(offers.get(0).isPossible());
    }

    @Test
    void withoutAFinderNothingChanges() {
        assertEquals(Map.of("wheat", 5), plan(Map.of(), TABLE, goal("wheat", 5)).raw());
        assertEquals(Map.of("sand", 4), plan(inventory("stone_pickaxe", 1), goal("sandstone", 1)).raw());
    }

    /** Everything the shipped recipes know, what isn't made from anything is mined. A check froze the game for 5 s (2026-11-30). */
    @Test
    void everythingAtOnceIsQuick() {
        Map<String, ResourceInfo> all = new LinkedHashMap<>();
        Set<String> raw = new java.util.TreeSet<>();
        for (Recipe recipe : REGISTRY.all()) {
            String item = recipe.output().item();
            boolean crafted = !REGISTRY.byOutput(item, Station.CRAFTING).isEmpty();
            boolean smelted = !REGISTRY.byOutput(item, Station.FURNACE).isEmpty();
            if (crafted || smelted) all.put(item, ResourceInfo.of(item, crafted ? Kind.CRAFT : Kind.SMELT, item));
            recipe.shape().ingredients().forEach(ingredient -> raw.addAll(ingredient.items()));
        }
        raw.removeAll(all.keySet());
        for (String item : raw) all.put(item, ResourceInfo.of(item, Kind.MINE, item));
        Map<String, Set<String>> names = new LinkedHashMap<>();
        all.forEach((name, info) -> names.put(name, info.items()));
        names.put("planks", Set.of("minecraft:oak_planks", "minecraft:birch_planks", "minecraft:spruce_planks"));
        ShoppingPlanner planner = new ShoppingPlanner(all, Map.of(), REGISTRY,
                new IngredientResolver(names, all.keySet(), Set.of(), CraftDepth.compute(REGISTRY, raw)),
                Map.of("minecraft:coal", 8.0), "minecraft:coal");
        long start = System.nanoTime();
        long longest = 0;
        String slowest = null;
        for (ResourceInfo info : all.values()) {
            long one = System.nanoTime();
            planner.planWithOffers(List.of(new ShoppingPlanner.Goal(info.name(), info.items(), 1)), Map.of(), Set.of(), way -> Optional.empty());
            if (System.nanoTime() - one > longest) {
                longest = System.nanoTime() - one;
                slowest = info.name();
            }
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        System.out.println("planned " + all.size() + " in " + ms + " ms, slowest " + slowest + " " + longest / 1_000_000 + " ms");
        assertTrue(ms < 10_000, "took " + ms + " ms");
    }

    @Test
    void bigPlansStayPossibleAndQuick() {
        long start = System.nanoTime();
        for (String name : List.of("beacon", "netherite_pickaxe", "diamond_pickaxe", "bucket", "shears", "wooden_door", "bed")) {
            ShoppingPlan normal = planner().plan(List.of(goal(name, 1)), Map.of(), Set.of());
            assertEquals(normal.isComplete(), priced(Map.of(), Set.of(), Map.of(), goal(name, 1)).plan().isComplete(), name);
        }
        assertTrue(System.nanoTime() - start < 5_000_000_000L, "took " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    @Test
    void nothingToDoIfAlreadyThere() {
        ShoppingPlan plan = plan(inventory("diamond", 3), goal("diamond", 3));
        assertEquals(List.of(), plan.steps());
        assertTrue(plan.isComplete());
    }

    @Test
    void woodenPickaxeFromNothing() {
        ShoppingPlan plan = plan(Map.of(), goal("wooden_pickaxe", 1));
        // 3 planks + 2 sticks (2 planks) + table (4 planks) = 9 planks -> 3 logs
        assertEquals(Map.of("log", 3), plan.raw());
        assertEquals(List.of("log", "planks", "stick", "crafting_table", "wooden_pickaxe"), names(plan));
        assertTrue(step(plan, "wooden_pickaxe").places());
    }

    @Test
    void existingTableSavesItsPlanks() {
        // 3 + 2 planks -> 2 logs
        ShoppingPlan plan = plan(Map.of(), Set.of("minecraft:crafting_table"), goal("wooden_pickaxe", 1));
        assertEquals(Map.of("log", 2), plan.raw());
        assertFalse(step(plan, "wooden_pickaxe").places());
    }

    @Test
    void diamondBringsItsWholeToolChain() {
        ShoppingPlan plan = plan(Map.of(), goal("diamond", 1));
        List<String> names = names(plan);
        assertTrue(names.indexOf("wooden_pickaxe") < names.indexOf("stone_pickaxe"), names::toString);
        assertTrue(names.indexOf("stone_pickaxe") < names.indexOf("raw_iron"), names::toString);
        assertTrue(names.indexOf("raw_iron") < names.indexOf("iron_pickaxe"), names::toString);
        assertEquals("diamond", names.get(names.size() - 1));
        assertEquals(3, plan.raw().get("raw_iron"));
        assertEquals(1, plan.raw().get("coal"));
        assertTrue(plan.isComplete(), () -> plan.problems().toString());
    }

    @Test
    void betterPickaxeInTheInventoryIsEnough() {
        assertEquals(List.of("diamond"), names(plan(inventory("netherite_pickaxe", 1), goal("diamond", 5))));
    }

    @Test
    void goldenPickaxeIsOnlyAsGoodAsWood() {
        assertTrue(names(plan(inventory("golden_pickaxe", 1), goal("raw_iron", 1))).contains("stone_pickaxe"));
    }

    @Test
    void ironForSeveralGoalsIsOneTrip() {
        ShoppingPlan plan = plan(Map.of(), goal("iron_pickaxe", 1), goal("iron_sword", 1), goal("bucket", 1));
        assertEquals(1, plan.steps().stream().filter(s -> s.name().equals("raw_iron")).count());
        assertEquals(1, plan.steps().stream().filter(s -> s.name().equals("iron_ingot")).count());
        assertEquals(8, plan.raw().get("raw_iron"));
        // 8 smelts = exactly one coal
        assertEquals(1, plan.raw().get("coal"));
    }

    @Test
    void ironNeededForAToolAndAfterwardsIsOneTrip() {
        ShoppingPlan plan = plan(Map.of(), goal("diamond", 1), goal("bucket", 1));
        assertEquals(6, step(plan, "raw_iron").count());
        assertEquals(1, plan.steps().stream().filter(s -> s.name().equals("raw_iron")).count());
    }

    @Test
    void partOfTheIronIsNotSmeltedAlone() {
        // The run of 2026-11-29 13:37: 3 of 8 iron were there, the plan smelted them and went for 5 more.
        Map<String, Integer> have = inventory("stone_pickaxe", 1, "stick", 3, "cobblestone", 8, "raw_iron", 3, "oak_planks", 4);
        Set<String> stations = Set.of("minecraft:crafting_table");
        ShoppingPlan plan = plan(have, stations, goal("iron_pickaxe", 1), goal("iron_sword", 1), goal("bucket", 1));
        assertEquals(1, plan.steps().stream().filter(s -> s.name().equals("iron_ingot")).count(), () -> names(plan).toString());
        assertEquals(8, step(plan, "iron_ingot").count());
        assertTrue(plan.canStartWith(step(plan, "raw_iron"), have, stations));
        assertFalse(plan.canStartWith(step(plan, "raw_iron"), inventory("raw_iron", 3), stations), "pickaxe lost");
    }

    @Test
    void ownTableIsTakenAlongSoOneIsEnough() {
        ShoppingPlan plan = plan(Map.of(), goal("iron_pickaxe", 1));
        assertEquals(1, step(plan, "crafting_table").count(), () -> names(plan).toString());
        assertEquals(0, plan.tables());
        assertFalse(plan.takeAlong("minecraft:crafting_table"), "used for the pickaxes before the trip");
    }

    @Test
    void foundTableStaysSoOneIsMade() {
        ShoppingPlan plan = plan(Map.of(), Set.of("minecraft:crafting_table"), goal("iron_pickaxe", 1));
        assertEquals(1, plan.tables());
        assertEquals(1, step(plan, "crafting_table").count(), () -> names(plan).toString());
        assertTrue(names(plan).indexOf("crafting_table") < names(plan).indexOf("raw_iron"), () -> names(plan).toString());
        assertEquals(1, plan.steps().stream().filter(s -> s.name().equals("log")).count());
        // the same table, but placed by the bot
        ShoppingPlan own = planner().plan(List.of(goal("iron_pickaxe", 1)), Map.of(), Set.of("minecraft:crafting_table"),
                Set.of("minecraft:crafting_table"), false);
        assertEquals(0, own.tables());
    }

    @Test
    void stationsNeededAfterATrip() {
        Map<String, Integer> have = inventory("stone_pickaxe", 1, "stick", 2, "cobblestone", 8, "coal", 1);
        ShoppingPlan plan = plan(have, Set.of("minecraft:crafting_table"), goal("iron_pickaxe", 1));
        assertTrue(plan.takeAlong("minecraft:crafting_table"), () -> names(plan).toString());
        assertTrue(plan.takeAlong("minecraft:furnace"));
        ShoppingPlan last = plan(inventory("iron_pickaxe", 1), goal("diamond", 1));
        assertFalse(last.takeAlong("minecraft:crafting_table"));
    }

    @Test
    void noWoodTripForATableToTakeAlong() {
        Map<String, Integer> have = inventory("stone_pickaxe", 1, "stick", 2, "cobblestone", 8, "coal", 1);
        ShoppingPlan plan = plan(have, Set.of("minecraft:crafting_table"), goal("iron_pickaxe", 1));
        assertEquals(Map.of("raw_iron", 3), plan.raw());
    }

    @Test
    void tableInTheInventoryIsTakenAlong() {
        Map<String, Integer> have = inventory("stone_pickaxe", 1, "stick", 2, "cobblestone", 8, "coal", 1, "crafting_table", 1);
        ShoppingPlan plan = plan(have, Set.of("minecraft:crafting_table"), goal("iron_pickaxe", 1));
        assertFalse(names(plan).contains("crafting_table"));
    }

    @Test
    void planksInTheInventoryAreNotCountedTwice() {
        // 5 planks are enough for 3 + 2 (sticks), the table still has to come from logs.
        ShoppingPlan plan = plan(inventory("oak_planks", 5), goal("wooden_pickaxe", 1));
        assertEquals(Map.of("log", 1), plan.raw());
    }

    @Test
    void mixedPlanksAreAddedUp() {
        ShoppingPlan plan = plan(inventory("oak_planks", 5, "birch_planks", 4), goal("wooden_pickaxe", 1));
        assertEquals(Map.of(), plan.raw());
    }

    @Test
    void surplusIsUsed() {
        // One craft gives 4 sticks, 2 for the pickaxe, the other 2 are the goal.
        ShoppingPlan plan = plan(Map.of(), goal("wooden_pickaxe", 1), goal("stick", 2));
        assertEquals(4, step(plan, "stick").count());
    }

    @Test
    void goalsThatAreAlreadyThereAreNotUsedUp() {
        ShoppingPlan plan = plan(inventory("stick", 2), goal("wooden_pickaxe", 1), goal("stick", 2));
        assertEquals(4, step(plan, "stick").count(), "own sticks for the pickaxe");
    }

    @Test
    void toolMadeOnTheWayCountsAsGoal() {
        ShoppingPlan plan = plan(Map.of(), goal("diamond", 1), goal("iron_pickaxe", 1));
        assertEquals(1, step(plan, "iron_pickaxe").count());
        assertEquals(3, plan.raw().get("raw_iron"));
    }

    @Test
    void stationThatIsPlacedIsNotTheGoal() {
        ShoppingPlan plan = plan(Map.of(), goal("wooden_pickaxe", 1), goal("crafting_table", 1));
        assertEquals(2, step(plan, "crafting_table").count());
    }

    @Test
    void fuelFromTheInventoryFirst() {
        ShoppingPlan plan = plan(inventory("raw_iron", 9, "charcoal", 1, "coal", 1), Set.of("minecraft:furnace"), goal("iron_ingot", 9));
        assertEquals(Map.of("minecraft:raw_iron", 9, "minecraft:charcoal", 1, "minecraft:coal", 1), step(plan, "iron_ingot").uses());
    }

    @Test
    void fuelIsRoundedUpOnceOverall() {
        // 3 + 3 + 3 ingots: 2 coal, not 3
        ShoppingPlan plan = plan(Map.of(), goal("iron_pickaxe", 1), goal("bucket", 1), goal("iron_block", 1));
        assertEquals(15, plan.raw().get("raw_iron"));
        assertEquals(2, plan.raw().get("coal"));
    }

    @Test
    void anyBedNeedsWoolOfOneColour() {
        Set<String> table = Set.of("minecraft:crafting_table");
        ShoppingPlan mixed = plan(inventory("white_wool", 2, "black_wool", 1, "oak_planks", 3), table, goal("bed", 1));
        assertEquals(Map.of("wool", 1), mixed.raw());
        assertEquals(2, step(mixed, "bed").uses().get("minecraft:white_wool"));
        assertFalse(step(mixed, "bed").uses().containsKey("minecraft:black_wool"));

        assertTrue(plan(inventory("white_wool", 3, "black_wool", 1, "oak_planks", 3), table, goal("bed", 1)).raw().isEmpty());
        assertTrue(plan(inventory("white_wool", 3, "black_wool", 3, "oak_planks", 6), table, goal("bed", 2)).raw().isEmpty());
        // one white bed, the other one black (2 of 3 are there)
        assertEquals(Map.of("wool", 1), plan(inventory("white_wool", 4, "black_wool", 2, "oak_planks", 6), table, goal("bed", 2)).raw());
        // any planks, also different ones
        assertTrue(plan(inventory("white_wool", 3, "oak_planks", 2, "birch_planks", 1), table, goal("bed", 1)).raw().isEmpty());
    }

    @Test
    void anyDoorNeedsWoodOfOneKind() {
        Set<String> table = Set.of("minecraft:crafting_table");
        // 6 planks of one kind: one more log, not the birch one
        ShoppingPlan plan = plan(inventory("oak_log", 1, "birch_log", 1, "oak_planks", 1), table, goal("wooden_door", 1));
        assertEquals(Map.of("log", 1), plan.raw());
        assertTrue(plan.steps().stream().noneMatch(s -> s.uses().containsKey("minecraft:birch_log")));
        // planks by their own name, else the task makes them of any log
        assertEquals(Map.of("minecraft:oak_log", 1), step(plan, "oak_planks").uses());

        assertTrue(plan(inventory("birch_log", 2, "oak_planks", 5), table, goal("wooden_door", 3)).raw().isEmpty());
        assertEquals(Map.of("log", 2), plan(Map.of(), table, goal("wooden_door", 1)).raw());
    }

    @Test
    void torchTakesCharcoalAndCoalTogether() {
        ShoppingPlan plan = plan(inventory("charcoal", 1, "stick", 10), goal("torch", 12));
        assertEquals(2, plan.raw().get("coal"));
    }

    @Test
    void toolsAreNeededButNotUsedUp() {
        ShoppingPlan plan = plan(Map.of(), goal("cobweb", 3), goal("shears", 1));
        assertEquals(1, step(plan, "shears").count());
        assertEquals(Set.of("minecraft:shears"), step(plan, "cobweb").tools());
    }

    @Test
    void bucketIsUsedForWater() {
        ShoppingPlan plan = plan(inventory("bucket", 1), goal("water_bucket", 2), goal("bucket", 1));
        // One bucket stays as the goal, two are filled.
        assertEquals(2, step(plan, "bucket").count());
    }

    @Test
    void onlyDiamondPickaxeIsUpgraded() {
        ShoppingPlan plan = plan(inventory("diamond_pickaxe", 1, "netherite_ingot", 1), Set.of("minecraft:smithing_table"),
                goal("netherite_pickaxe", 1));
        assertEquals(List.of("netherite_pickaxe"), names(plan));
    }

    @Test
    void pickaxeIsNotUsedAsAnIngredientTwice() {
        ShoppingPlan plan = plan(inventory("diamond_pickaxe", 1), goal("diamond_pickaxe", 1), goal("diamond", 2));
        assertEquals(List.of("diamond"), names(plan));
    }

    @Test
    void slabsAreNotMadeFromTheBlockThatIsMadeFromSlabs() {
        for (String name : List.of("sandstone_slab", "chiseled_sandstone", "sandstone_stairs")) {
            ShoppingPlan plan = plan(Map.of(), goal(name, 1));
            assertTrue(plan.isComplete(), () -> name + ": " + plan.problems());
            assertTrue(name.startsWith("chiseled") || !names(plan).contains("chiseled_sandstone"), name);
        }
    }

    @Test
    void torchesFromCoalNotCharcoal() {
        assertFalse(names(plan(Map.of(), goal("torch", 1))).contains("charcoal"));
    }

    @Test
    void circlesAreReportedNotFollowed() {
        ShoppingPlan plan = plan(Map.of(), goal("gold_block", 1));
        assertFalse(plan.isComplete());
        assertTrue(plan.problems().stream().anyMatch(p -> p.contains("gold_ingot")), () -> plan.problems().toString());
    }

    @Test
    void unobtainableIngredientIsReported() {
        ShoppingPlan plan = plan(Map.of(), goal("beacon", 1));
        assertEquals(List.of("beacon: no usable recipe"), plan.problems());
    }

    @Test
    void checkNoticesMissingThings() {
        ShoppingPlan plan = plan(Map.of(), goal("stone_pickaxe", 1));
        List<Step> withoutFirst = plan.steps().subList(1, plan.steps().size());
        assertTrue(ShoppingPlan.check(withoutFirst, plan.delivers(), Map.of(), Set.of()).isPresent());
        List<Step> noPickaxe = plan.steps().stream().filter(s -> !s.name().equals("wooden_pickaxe")).toList();
        assertTrue(ShoppingPlan.check(noPickaxe, plan.delivers(), Map.of(), Set.of()).isPresent());
    }

    @Test
    void everyCatalogueEntryGivesAPlan() {
        for (String name : CATALOGUE.keySet()) {
            for (int count : new int[]{1, 7, 64}) {
                ShoppingPlan plan = plan(Map.of(), goal(name, count));
                assertFalse(plan.problems().stream().anyMatch(p -> p.startsWith("plan does not")), () -> name + ": " + plan.problems());
            }
        }
    }

    // ------------------------------------------------------------------ order

    @Test
    void whatCanBeCollectedNow() {
        Map<String, Integer> have = inventory("stone_pickaxe", 1, "stick", 2, "cobblestone", 8);
        ShoppingPlan plan = plan(have, Set.of("minecraft:crafting_table"), goal("iron_pickaxe", 1), goal("diamond", 1));
        List<String> ready = plan.readyToCollect(have, Set.of("minecraft:crafting_table")).stream().map(Step::name).sorted().toList();
        assertEquals(List.of("coal", "raw_iron"), ready, "no pickaxe for diamonds yet");
    }

    @Test
    void nothingElseWhileSomethingIsMade() {
        Map<String, Integer> have = inventory("oak_log", 3);
        ShoppingPlan plan = plan(have, goal("stone_pickaxe", 1));
        assertEquals("planks", names(plan).get(0));
        assertEquals(List.of(), plan.readyToCollect(have, Set.of()));
    }

    @Test
    void closestIsCollectedFirst() {
        Step log = plan(Map.of(), goal("log", 1)).steps().get(0);
        Step sand = plan(Map.of(), goal("sand", 1)).steps().get(0);
        java.util.function.Function<Double, String> first = sandCost -> CollectOrder.closest(List.of(log, sand),
                step -> step == log ? 100 : sandCost).orElseThrow().name();
        assertEquals("sand", first.apply(30.0));
        assertEquals("log", first.apply(90.0), "a little closer is no reason");
        assertEquals("log", first.apply(Double.POSITIVE_INFINITY));
        // Nothing known at all: as planned.
        assertEquals("log", CollectOrder.closest(List.of(log, sand), step -> Double.POSITIVE_INFINITY).orElseThrow().name());
    }

    @Test
    void detourOnlyToWhatIsClose() {
        Step log = plan(Map.of(), goal("log", 1)).steps().get(0);
        Step sand = plan(Map.of(), goal("sand", 1)).steps().get(0);
        assertEquals(Optional.of(sand), CollectOrder.detour(List.of(log, sand), log, step -> 20));
        assertEquals(Optional.empty(), CollectOrder.detour(List.of(log, sand), log, step -> 50));
        assertEquals(Optional.empty(), CollectOrder.detour(List.of(log), log, step -> 5));
    }

    @Test
    void tableIsTakenAlongAlsoIfCoalComesFirst() {
        // The run of 2026-11-29 16:32: stone pickaxe made, coal close by first, then the iron far away.
        Map<String, Integer> have = inventory("stone_pickaxe", 1, "stick", 2, "cobblestone", 8);
        ShoppingPlan plan = plan(have, Set.of("minecraft:crafting_table"), goal("iron_pickaxe", 1));
        ShoppingPlan coalFirst = plan.startingWith(step(plan, "coal"), 1);
        assertEquals("coal", names(coalFirst).get(0));
        assertTrue(coalFirst.takeAlong("minecraft:crafting_table"), () -> names(coalFirst).toString());
        // Before the stone pickaxe it is still needed here.
        Map<String, Integer> before = inventory("wooden_pickaxe", 1, "stick", 4);
        assertFalse(plan(before, Set.of("minecraft:crafting_table"), goal("iron_pickaxe", 1)).takeAlong("minecraft:crafting_table"));
    }

    @Test
    void partOfAStepFirst() {
        Map<String, Integer> have = inventory("stone_pickaxe", 1);
        ShoppingPlan plan = planner().plan(List.of(goal("raw_iron", 3), goal("coal", 8)), have, Set.of());
        ShoppingPlan detour = plan.startingWith(step(plan, "coal"), 2);
        assertEquals(List.of("coal", "raw_iron", "coal"), names(detour));
        assertEquals(List.of(2, 3, 6), detour.steps().stream().map(Step::count).toList());
        assertEquals(Optional.empty(), detour.check(have, Set.of()));
        // all of it
        assertEquals(List.of("coal", "raw_iron"), names(plan.startingWith(step(plan, "coal"), 8)));
    }

    @Test
    void afterADetourTheOldStepGoesOnAtOnce() {
        Map<String, Integer> have = inventory("stone_pickaxe", 1);
        ShoppingPlan plan = planner().plan(List.of(goal("raw_iron", 3), goal("coal", 2)), have, Set.of());
        PlanProgress progress = new PlanProgress();
        progress.update(plan, false, false, 0);
        progress.interruptFor(plan.startingWith(step(plan, "coal"), 2));
        assertEquals("coal", progress.active().orElseThrow().name());
        ShoppingPlan after = planner().plan(List.of(goal("raw_iron", 3), goal("coal", 2)),
                inventory("stone_pickaxe", 1, "coal", 2), Set.of());
        assertEquals(PlanProgress.Change.STARTED, progress.update(after, true, false, 5));
        assertEquals("raw_iron", progress.active().orElseThrow().name());
    }

    // ------------------------------------------------------------------ whole runs

    /**
     * Carries a plan out piece by piece, planning anew after every piece like ShoppingListTask. Ore trips lead away
     * from all stations.
     *
     * @return the steps started, in order
     */
    private static List<String> run(Map<String, Integer> start, ShoppingPlanner.Goal... goals) {
        return run(start, Set.of(), goals);
    }

    /** @param found stations at the start, not the bot's own */
    private static List<String> run(Map<String, Integer> start, Set<String> found, ShoppingPlanner.Goal... goals) {
        return run(start, found, null, goals);
    }

    /** @param world null: without offers; what is known, the cost sways while walking around */
    private static List<String> run(Map<String, Integer> start, Set<String> found, Map<String, Finder.Found> world, ShoppingPlanner.Goal... goals) {
        WayChoices choices = new WayChoices();
        Map<String, Integer> leftThere = new LinkedHashMap<>();
        if (world != null) world.forEach((name, there) -> leftThere.put(name, there.amount()));
        Map<String, Integer> have = new java.util.TreeMap<>(start);
        Set<String> stations = new HashSet<>(found);
        Set<String> own = new HashSet<>();
        PlanProgress progress = new PlanProgress();
        List<String> started = new ArrayList<>();
        int target = 0;
        boolean tables = false;
        boolean tripDone = false;
        for (int tick = 0; tick < 100000; tick += 5) {
            Step running = progress.active().orElse(null);
            tripDone |= running != null && running.isTrip();
            ShoppingPlan plan;
            if (world == null) {
                plan = planner().plan(List.of(goals), have, stations, own, tables && !tripDone);
            } else {
                Step before = running;
                choices.update(tick, before == null || amount(have, before.key()) >= target);
                double sway = 1 + 0.2 * Math.sin(tick / 70.0);
                Finder finder = way -> way.kind().fromRecipe() || leftThere.getOrDefault(way.name() + ":" + way.kind(), 0) <= 0 ? Optional.empty()
                        : Optional.of(new Finder.Found(world.get(way.name() + ":" + way.kind()).cost() * (way.kind() == Kind.MINE ? sway : 2 - sway),
                        leftThere.get(way.name() + ":" + way.kind())));
                plan = planner().planWithOffers(List.of(goals), have, stations, own, tables && !tripDone, finder, choices).plan();
            }
            tables = plan.tables() > 0;
            assertTrue(plan.isComplete(), () -> started + ": " + plan.problems());
            if (plan.steps().isEmpty()) return started;
            Step active = progress.active().orElse(null);
            boolean finished = active != null && amount(have, active.key()) >= target;
            boolean possible = active != null && !finished && plan.canStartWith(active, have, stations);
            PlanProgress.Change change = progress.update(plan, finished, possible, tick);
            if (change == PlanProgress.Change.STARTED) {
                active = progress.active().orElseThrow();
                target = amount(have, active.key()) + active.count();
                started.add(active.name());
                // Take along, as in ShoppingListTask.
                for (String station : List.copyOf(own)) {
                    if (!plan.takeAlong(station)) continue;
                    own.remove(station);
                    stations.remove(station);
                    have.merge(station, 1, Integer::sum);
                }
            } else if (change == PlanProgress.Change.WAIT) {
                continue;
            }
            if (active.kind() == Kind.MINE) {
                // One piece takes 50 ticks, long enough for a changed plan to be confirmed in between.
                if (tick % 50 != 0) continue;
                if (active.isTrip()) {
                    stations.clear();
                    own.clear();
                }
                have.merge(items(active.key()).get(0), 1, Integer::sum);
                leftThere.computeIfPresent(active.name() + ":" + active.kind(), (key, left) -> left - 1);
                continue;
            }
            // All at once; the uses of the step as started, the station from the inventory if there is none here.
            for (Map.Entry<String, Integer> use : active.uses().entrySet()) {
                boolean station = active.places() && use.getKey().equals(active.station());
                if (station && stations.contains(active.station())) continue;
                for (int n = 0; n < use.getValue(); n++) {
                    String item = items(use.getKey()).stream().filter(x -> have.getOrDefault(x, 0) > 0).findFirst()
                            .orElseGet(() -> fail(use.getKey() + " missing after " + started));
                    have.merge(item, -1, Integer::sum);
                }
            }
            if (active.station() != null && !active.places() && !stations.contains(active.station())) {
                int left = have.merge(active.station(), -1, Integer::sum);
                assertTrue(left >= 0, active.station() + " missing for " + active.name() + " after " + started);
            }
            if (active.station() != null && stations.add(active.station())) own.add(active.station());
            have.merge(items(active.key()).get(0), active.count(), Integer::sum);
        }
        return fail("does not end: " + started.subList(0, Math.min(40, started.size())));
    }

    /** "@log" → the logs it may be; what is collected is always the first one. */
    private static List<String> items(String key) {
        if (!key.startsWith("@")) return List.of(key);
        return List.copyOf(CATALOGUE.get(key.substring(1)).items());
    }

    private static int amount(Map<String, Integer> have, String key) {
        return items(key).stream().mapToInt(item -> have.getOrDefault(item, 0)).sum();
    }

    private static long count(List<String> started, String name) {
        return started.stream().filter(name::equals).count();
    }

    @Test
    void wholeRunCollectsEverythingOnce() {
        for (Map<String, Integer> start : List.of(Map.<String, Integer>of(), inventory("oak_log", 1), inventory("cobblestone", 8))) {
            List<String> started = run(start, goal("iron_pickaxe", 1), goal("iron_sword", 1), goal("bucket", 1));
            for (String once : List.of("log", "raw_iron", "iron_ingot", "coal", "stone_pickaxe", "furnace")) {
                assertEquals(1, count(started, once), () -> once + " in " + started);
            }
            assertEquals(1, count(started, "crafting_table"), started::toString);
        }
    }

    @Test
    void wholeRunToDiamondPickaxe() {
        List<String> started = run(Map.of(), goal("diamond_pickaxe", 1));
        for (String once : List.of("log", "raw_iron", "iron_ingot", "diamond", "stick", "crafting_table")) {
            assertEquals(1, count(started, once), () -> once + " in " + started);
        }
    }

    @Test
    void wholeRunFromAFoundTable() {
        List<String> started = run(Map.of(), Set.of("minecraft:crafting_table"), goal("iron_pickaxe", 1), goal("bucket", 1));
        for (String once : List.of("log", "raw_iron", "iron_ingot", "crafting_table")) {
            assertEquals(1, count(started, once), () -> once + " in " + started);
        }
    }

    @Test
    void wholeRunWithOffersTakesOneWay() {
        Map<String, Finder.Found> world = Map.of("hay_block:MINE", new Finder.Found(300, 8), "wheat:CROP", new Finder.Found(260, 30));
        List<String> started = run(Map.of(), TABLE, world, goal("wheat", 10));
        assertEquals(started.size(), Set.copyOf(started).size(), started::toString);
        List<String> hay = run(Map.of(), TABLE, Map.of("hay_block:MINE", new Finder.Found(200, 8)), goal("wheat", 10));
        assertEquals(List.of("hay_block", "wheat"), hay);
    }

    @Test
    void wholeRunWithOffersCollectsEverythingOnce() {
        Map<String, Finder.Found> world = Map.of("log:MINE", new Finder.Found(50, 20), "raw_iron:MINE", new Finder.Found(400, 12), "coal:MINE", new Finder.Found(300, 10));
        List<String> started = run(Map.of(), Set.of(), world, goal("iron_pickaxe", 1), goal("iron_sword", 1), goal("bucket", 1));
        for (String once : List.of("log", "raw_iron", "iron_ingot", "coal", "stone_pickaxe", "furnace")) {
            assertEquals(1, count(started, once), () -> once + " in " + started);
        }
    }

    @Test
    void whatLiesThereIsTakenAndTheRestMade() {
        Map<String, Finder.Found> world = Map.of("log:MINE", new Finder.Found(200, 20), "planks:DROP", new Finder.Found(10, 2));
        ShoppingPlan plan = priced(Map.of(), Set.of(), world, goal("planks", 5)).plan();
        assertEquals(List.of("planks", "log", "planks"), names(plan));
        assertEquals(Kind.DROP, plan.steps().get(0).kind());
        assertEquals(2, plan.steps().get(0).count());
        // enough for all of it
        assertEquals(List.of("planks"), names(priced(Map.of(), Set.of(), Map.of("planks:DROP", new Finder.Found(10, 8)), goal("planks", 5)).plan()));
    }

    @Test
    void whatDoesNotSaveAnythingStaysThere() {
        // one of three ores: the trip is the same
        Map<String, Finder.Found> world = Map.of("raw_iron:MINE", new Finder.Found(300, 10), "raw_iron:CONTAINER", new Finder.Found(250, 1));
        assertEquals(List.of(Kind.MINE), priced(inventory("stone_pickaxe", 1), Set.of(), world, goal("raw_iron", 3)).plan().steps().stream().map(Step::kind).toList());
        Map<String, Finder.Found> ingots = Map.of("raw_iron:MINE", new Finder.Found(300, 10), "iron_ingot:CONTAINER", new Finder.Found(30, 2));
        ShoppingPlan bucket = priced(inventory("stone_pickaxe", 1, "coal", 1), Set.of("minecraft:furnace", "minecraft:crafting_table"), ingots, goal("bucket", 1)).plan();
        assertEquals(1, bucket.raw().get("raw_iron"));
    }

    @Test
    void whatIsThereIsPlannedOnlyOnce() {
        Map<String, Finder.Found> world = Map.of("log:MINE", new Finder.Found(50, 20), "stick:DROP", new Finder.Found(10, 2));
        ShoppingPlan plan = priced(Map.of(), TABLE, world, goal("wooden_pickaxe", 1), goal("stick", 2)).plan();
        assertEquals(2, plan.steps().stream().filter(step -> step.kind() == Kind.DROP).mapToInt(Step::count).sum());
        assertTrue(plan.isComplete());
    }

    @Test
    void thePickaxeLiesWhereYouDied() {
        ShoppingPlan plan = priced(Map.of(), Set.of(), Map.of("iron_pickaxe:DROP", new Finder.Found(400, 1), "diamond:MINE", new Finder.Found(500, 4)), goal("diamond", 1)).plan();
        assertEquals(List.of("iron_pickaxe", "diamond"), names(plan));
    }

    @Test
    void aMobThatIsKnownIsHunted() {
        Map<String, Finder.Found> cow = Map.of("rabbit_hide:MOB", new Finder.Found(20, 8), "leather:MOB", new Finder.Found(50, 4));
        assertEquals(List.of("leather"), names(priced(Map.of(), Set.of(), cow, goal("leather", 2)).plan()));
        // no cow anywhere: 16 rabbits here cost less than looking for one
        Map<String, Finder.Found> rabbits = Map.of("rabbit_hide:MOB", new Finder.Found(20, 8));
        assertEquals(List.of("rabbit_hide", "leather"), names(priced(Map.of(), Set.of(), rabbits, goal("leather", 2)).plan()));
    }

    @Test
    void theYieldDecidesHowManyAreKilled() {
        ResourceInfo hide = CATALOGUE.get("rabbit_hide");
        assertEquals(6 * WayCosts.work(hide.withPerKill(1), 1, 1), WayCosts.work(hide, 3, 1));
        // never a part of a kill
        assertEquals(WayCosts.work(hide, 1, 1), WayCosts.work(hide.withPerKill(2), 3, 1));
        Map<String, Finder.Found> one = Map.of("leather:MOB", new Finder.Found(50, 1));
        double enough = mobOffer(one, 1), tooFew = mobOffer(one, 2);
        assertTrue(tooFew > enough + WayCosts.search(CATALOGUE.get("leather")), "the second cow has to be looked for");
        assertTrue(mobOffer(Map.of(), 1) > enough);
    }

    private static double mobOffer(Map<String, Finder.Found> world, int leather) {
        return priced(Map.of(), Set.of(), world, goal("leather", leather)).offers().get("leather").stream()
                .filter(offer -> offer.way().kind() == Kind.MOB).findFirst().orElseThrow().cost();
    }

    private static double price(Map<String, Integer> inventory, Map<String, Finder.Found> world, ShoppingPlanner.Goal goal) {
        return planner().price(goal, List.of(), inventory, TABLE, way -> way.kind().fromRecipe() ? Optional.empty() : Optional.ofNullable(world.get(way.name() + ":" + way.kind())), new WayChoices(), false);
    }

    @Test
    void whatIsThereMakesItCheaper() {
        Map<String, Finder.Found> field = Map.of("wheat:CROP", new Finder.Found(260, 30));
        ShoppingPlanner.Goal wheat = goal("wheat", 10);
        assertEquals(0, price(inventory("wheat", 10), field, wheat));
        double all = price(Map.of(), field, wheat);
        assertTrue(price(inventory("wheat", 6), field, wheat) < all);
        // two hay blocks: only crafting
        assertTrue(price(inventory("hay_block", 2), field, wheat) < 100);
        assertTrue(price(Map.of(), Map.of(), wheat) > all);
        assertTrue(Double.isInfinite(price(Map.of(), Map.of(), new ShoppingPlanner.Goal(null, Set.of("minecraft:bedrock"), 1))));
    }

    /** Run 2026-12-01 15:05: melons were looked for for 2 minutes, no jungle anywhere. */
    @Test
    void whatIsNotEverywhereIsFarAway() {
        ResourceInfo sand = CATALOGUE.get("sand");
        assertEquals(WayCosts.search(sand), WayCosts.search(sand.withSearch(0)));
        assertEquals(20_000, WayCosts.search(sand.withSearch(20_000)));
    }

    @Test
    void nothingIsLookedForIfItHasToBeKnown() {
        Finder field = way -> way.kind() == Kind.CROP ? Optional.of(new Finder.Found(260, 30)) : Optional.empty();
        assertEquals(price(Map.of(), Map.of("wheat:CROP", new Finder.Found(260, 30)), goal("wheat", 3)),
                planner().price(goal("wheat", 3), List.of(), Map.of(), TABLE, field, new WayChoices(), true));
        assertTrue(Double.isInfinite(planner().price(goal("wheat", 3), List.of(), Map.of(), TABLE, way -> Optional.empty(), new WayChoices(), true)));
        assertTrue(planner().price(goal("wheat", 3), List.of(), inventory("hay_block", 1), TABLE, way -> Optional.empty(), new WayChoices(), true) < 100);
    }

    @Test
    void aBlockedWayIsNotTaken() {
        WayChoices choices = new WayChoices();
        Finder finder = way -> way.name().equals("hay_block") ? Optional.of(new Finder.Found(100, 10)) : Optional.empty();
        choices.update(0, true);
        assertEquals(Map.of("hay_block", 1), planner().planWithOffers(List.of(goal("wheat", 1)), Map.of(), TABLE, Set.of(), false, finder, choices).plan().raw());
        choices.block("wheat", Kind.CRAFT);
        choices.update(5, false);
        assertEquals(Map.of("wheat", 1), planner().planWithOffers(List.of(goal("wheat", 1)), Map.of(), TABLE, Set.of(), false, finder, choices).plan().raw());
    }

    /** Run 2026-11-30 14:48: the table was planned from birch and made of oak, then a log was missing. */
    @Test
    void theOakIsKeptForTheDoor() {
        Step table = new Step(Kind.CRAFT, "crafting_table", "minecraft:crafting_table", "minecraft:crafting_table", 1,
                Map.of("minecraft:birch_planks", 4), 0, Set.of(), null, false, null);
        Step door = new Step(Kind.CRAFT, "wooden_door", "any:wooden_door", "@wooden_door", 3,
                Map.of("minecraft:oak_planks", 6, "minecraft:crafting_table", 1), 0, Set.of(), "minecraft:crafting_table", true, null);
        ShoppingPlan plan = new ShoppingPlan(List.of(table, door), Map.of("@wooden_door", 1), List.of());
        Map<String, Integer> stock = inventory("birch_planks", 4, "oak_planks", 6);
        assertEquals(Set.of("minecraft:oak_planks"), plan.keptFrom(table, stock));
        assertEquals(Set.of(), plan.keptFrom(door, inventory("oak_planks", 6, "spruce_planks", 3)));
        // not there: nothing to keep, the recipe book may be used
        assertEquals(Set.of(), plan.keptFrom(table, inventory("birch_planks", 8)));
        // both use it
        assertEquals(Set.of(), plan.keptFrom(new Step(table.kind(), table.name(), table.recipe(), table.key(), 1,
                Map.of("minecraft:oak_planks", 4), 0, Set.of(), null, false, null), inventory("oak_planks", 12)));
    }

    @Test
    void wholeRunsOfEverything() {
        for (String name : CATALOGUE.keySet()) {
            if (List.of("gold_ingot", "gold_block", "beacon").contains(name)) continue;
            List<String> started = run(Map.of(), goal(name, 3));
            assertTrue(count(started, "log") <= 2, () -> name + ": " + started);
            assertTrue(count(started, "raw_iron") <= 1, () -> name + ": " + started);
        }
    }

    private static Optional<ToolWear.Spare> spare(Map<String, Integer> inventory, Map<String, Integer> uses, ShoppingPlanner.Goal... goals) {
        return ToolWear.spare(plan(inventory, TABLE, goals), uses);
    }

    private static Optional<ToolWear.Spare> spareOf(String item, int count) {
        return Optional.of(new ToolWear.Spare("minecraft:" + item, count));
    }

    @Test
    void pickaxesThatLastNeedNoSpare() {
        assertEquals(Optional.empty(), spare(inventory("stone_pickaxe", 1), inventory("stone_pickaxe", 100), goal("cobblestone", 60)));
        assertEquals(Optional.empty(), spare(Map.of(), Map.of(), goal("cobblestone", 8)), "the plan makes a wooden one");
    }

    @Test
    void sparePickaxeIfTheyDontLast() {
        // 2026-12-01 20:16: 41 uses for 64 blocks
        assertEquals(spareOf("stone_pickaxe", 1), spare(inventory("stone_pickaxe", 1), inventory("stone_pickaxe", 41), goal("cobblestone", 64)));
        assertEquals(spareOf("stone_pickaxe", 1), spare(Map.of(), Map.of(), goal("cobblestone", 64)), "better than another wooden one");
        // nearly nothing left to mine the stone for it with
        assertEquals(spareOf("wooden_pickaxe", 1), spare(inventory("stone_pickaxe", 1), inventory("stone_pickaxe", 5), goal("cobblestone", 10)));
    }

    @Test
    void spareAsGoodAsNeeded() {
        assertEquals(spareOf("iron_pickaxe", 1), spare(inventory("iron_pickaxe", 1), inventory("iron_pickaxe", 5), goal("diamond", 10)));
    }

    @Test
    void notMoreSparesThanCanBeUsedSoon() {
        assertEquals(spareOf("stone_pickaxe", ToolWear.MAX_SPARE - 1), spare(inventory("stone_pickaxe", 1), inventory("stone_pickaxe", 131), goal("cobblestone", 2000)));
        // made: no more
        assertEquals(Optional.empty(), spare(inventory("stone_pickaxe", 4), inventory("stone_pickaxe", 524), goal("cobblestone", 2000)));
    }

    @Test
    void whatIsKeptForTheGoalsIsntFree() {
        Map<String, Integer> have = inventory("stone_pickaxe", 1, "cobblestone", 3, "stick", 2);
        ShoppingPlanner.Goal another = goal("stone_pickaxe", 2);
        double free = planner().price(another, List.of(), have, TABLE, way -> Optional.empty(), new WayChoices(), false);
        double kept = planner().price(another, List.of(goal("cobblestone", 64)), have, TABLE, way -> Optional.empty(), new WayChoices(), false);
        assertTrue(kept > free, kept + " > " + free);
    }
}
