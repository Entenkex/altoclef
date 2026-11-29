package adris.altoclef.planning;

import adris.altoclef.planning.ResourceInfo.Kind;
import adris.altoclef.planning.ShoppingPlan.Step;
import adris.altoclef.recipes.CraftDepth;
import adris.altoclef.recipes.FallbackRecipes;
import adris.altoclef.recipes.IngredientResolver;
import adris.altoclef.recipes.RecipeRegistry;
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
                ResourceInfo.of("planks", Kind.CRAFT, PLANKS),
                ResourceInfo.of("oak_planks", Kind.CRAFT, "oak_planks"),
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
                ResourceInfo.of("charcoal", Kind.SMELT, "charcoal"),
                // a circle: the only recipe needs the block, the block needs the ingot
                ResourceInfo.of("gold_ingot", Kind.CRAFT, "gold_ingot"),
                ResourceInfo.of("gold_block", Kind.CRAFT, "gold_block"))) {
            map.put(info.name(), info);
        }
        for (String item : List.of("crafting_table", "furnace", "wooden_pickaxe", "stone_pickaxe", "iron_pickaxe",
                "diamond_pickaxe", "iron_sword", "bucket", "shears", "torch", "chest", "iron_block", "smithing_table", "beacon",
                "sandstone", "chiseled_sandstone", "sandstone_slab", "sandstone_stairs")) {
            map.put(item, ResourceInfo.of(item, Kind.CRAFT, item));
        }
        return map;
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
        return new ShoppingPlanner(CATALOGUE, REGISTRY,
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
    void anyBedTakesAnyWool() {
        ShoppingPlan plan = plan(inventory("white_wool", 2, "black_wool", 1, "oak_planks", 1), Set.of("minecraft:crafting_table"),
                goal("bed", 1));
        // Only amounts: whether the colours fit is decided by the task (see docs).
        assertEquals("any:bed", step(plan, "bed").recipe());
        assertFalse(plan.raw().containsKey("wool"));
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
}
