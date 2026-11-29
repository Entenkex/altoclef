package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.planning.ShoppingPlanner;
import adris.altoclef.planning.StationCosts;
import adris.altoclef.recipes.RecipeRegistry;
import adris.altoclef.tasks.container.DoStuffInContainerTask;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Makes a {@link ShoppingPlan} for the current inventory and surroundings (boundary between the Minecraft-free planner
 * and the game). See docs/shopping-list.md.
 */
public final class ShoppingPlans {

    private static ShoppingPlanner cached;
    private static int cachedRecipes;
    private static Map<String, Double> cachedFuels;

    private ShoppingPlans() {
    }

    public static ShoppingPlan plan(AltoClef mod, List<ItemTarget> targets) {
        return plan(mod, targets, stations(mod, Map.of()), Set.of(), false);
    }

    public static ShoppingPlan plan(AltoClef mod, List<ItemTarget> targets, Set<String> stations,
                                    Set<String> ownStations, boolean keepTables) {
        return planner(mod).plan(goals(targets), inventory(mod), stations, ownStations, keepTables);
    }

    public static boolean canStartWith(AltoClef mod, ShoppingPlan plan, ShoppingPlan.Step step, Set<String> stations) {
        return plan.canStartWith(step, inventory(mod), stations);
    }

    public static List<ShoppingPlan.Step> readyToCollect(AltoClef mod, ShoppingPlan plan, Set<String> stations) {
        String dimension = WorldHelper.getCurrentDimension().name();
        return plan.readyToCollect(inventory(mod), stations).stream()
                .filter(step -> step.dimension() == null || step.dimension().equals(dimension)).toList();
    }

    /** The nearest known block for a collecting step, as far as the bot can get there. */
    public static Optional<BlockPos> nearest(AltoClef mod, ShoppingPlan.Step step) {
        Block[] blocks = TaskCatalogue.blocksToMine(step.name());
        if (blocks.length == 0) return Optional.empty();
        return mod.getBlockScanner().getNearestBlock(mod.getPlayer().getPos(), WorldHelper::canBreak, blocks);
    }

    /** With what lies in an open crafting grid, else a plan in the middle of crafting would collect it again. */
    private static Map<String, Integer> inventory(AltoClef mod) {
        Map<String, Integer> counts = RegistryCrafting.inventory(mod);
        for (ItemStack stack : mod.getItemStorage().getConversionStacks()) {
            counts.merge(MinecraftItemIds.id(stack.getItem()), stack.getCount(), Integer::sum);
        }
        return counts;
    }

    /**
     * One of each catalogue entry, from nothing (for {@code @plancheck}).
     */
    public static Map<ResourceInfo, ShoppingPlan> planEverything(AltoClef mod) {
        ShoppingPlanner planner = planner(mod);
        Map<ResourceInfo, ShoppingPlan> result = new LinkedHashMap<>();
        for (ResourceInfo info : TaskCatalogue.resourceInfos().values()) {
            result.computeIfAbsent(info, i -> planner.plan(
                    List.of(new ShoppingPlanner.Goal(i.name(), i.items(), 1)), Map.of(), Set.of()));
        }
        return result;
    }

    private static List<ShoppingPlanner.Goal> goals(List<ItemTarget> targets) {
        List<ShoppingPlanner.Goal> goals = new ArrayList<>();
        for (ItemTarget target : targets) {
            Set<String> items = new HashSet<>();
            for (Item item : target.getMatches()) items.add(MinecraftItemIds.id(item));
            goals.add(new ShoppingPlanner.Goal(target.isCatalogueItem() ? target.getCatalogueName() : null, items, target.getTargetCount()));
        }
        return goals;
    }

    private static ShoppingPlanner planner(AltoClef mod) {
        // The smelting tasks burn these from the inventory and collect coal if there is not enough. Not planned with:
        // "burn anything" (limitFuelsToSupportedFuels off), it would count planks that are needed for something else.
        Map<String, Double> fuels = new TreeMap<>();
        for (Item fuel : new Item[]{Items.COAL, Items.CHARCOAL}) {
            if (mod.getModSettings().isSupportedFuel(fuel)) fuels.put(MinecraftItemIds.id(fuel), ItemHelper.getFuelAmount(fuel));
        }
        RecipeRegistry registry = mod.getRecipeRegistryTracker().getRegistry();
        if (cached == null || cachedRecipes != registry.version() || !fuels.equals(cachedFuels)) {
            cached = new ShoppingPlanner(TaskCatalogue.resourceInfos(), registry, RegistryCrafting.resolver(), fuels,
                    MinecraftItemIds.id(Items.COAL));
            cachedRecipes = registry.version();
            cachedFuels = fuels;
        }
        return cached;
    }

    /**
     * Stations close enough to be used.
     *
     * @param used station → where the bot stood when it used one (the scanner may not have seen it yet)
     */
    public static Set<String> stations(AltoClef mod, Map<String, Vec3d> used) {
        // Used if walking is cheaper than making a new one, exactly as the tasks decide.
        boolean hasTable = mod.getItemStorage().hasItem(Items.CRAFTING_TABLE);
        boolean hasWood = DoStuffInContainerTask.hasWoodForTable(mod);
        double toTable = walkCost(mod, Blocks.CRAFTING_TABLE, used);
        Set<String> result = new HashSet<>();
        if (toTable <= StationCosts.newTable(hasTable, hasWood)) result.add(MinecraftItemIds.id(Items.CRAFTING_TABLE));
        if (walkCost(mod, Blocks.FURNACE, used) <= StationCosts.newFurnace(mod.getItemStorage().hasItem(Items.FURNACE), true, true,
                toTable, hasTable, hasWood)) {
            result.add(MinecraftItemIds.id(Items.FURNACE));
        }
        if (walkCost(mod, Blocks.SMITHING_TABLE, used) <= StationCosts.CRAFT_SMITHING_TABLE) {
            result.add(MinecraftItemIds.id(Items.SMITHING_TABLE));
        }
        return result;
    }

    private static double walkCost(AltoClef mod, Block block, Map<String, Vec3d> used) {
        double cost = DoStuffInContainerTask.walkCost(mod, block);
        Vec3d usedAt = used.get(MinecraftItemIds.id(block.asItem()));
        return usedAt == null ? cost : Math.min(cost, DoStuffInContainerTask.walkCost(mod.getPlayer().getPos(), usedAt));
    }
}
