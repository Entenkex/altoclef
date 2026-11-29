package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.planning.ShoppingPlanner;
import adris.altoclef.util.helpers.ItemHelper;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Makes a {@link ShoppingPlan} for the current inventory and surroundings (boundary between the Minecraft-free planner
 * and the game). See docs/shopping-list.md.
 */
public final class ShoppingPlans {

    /** Crafting tables, furnaces, ... further away are not counted as available. */
    private static final double STATION_RANGE = 32;
    private static final Block[] STATIONS = {Blocks.CRAFTING_TABLE, Blocks.FURNACE, Blocks.SMITHING_TABLE};

    private ShoppingPlans() {
    }

    public static ShoppingPlan plan(AltoClef mod, List<ItemTarget> targets) {
        return planner(mod).plan(goals(targets), RegistryCrafting.inventory(mod), nearbyStations(mod));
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
        return new ShoppingPlanner(TaskCatalogue.resourceInfos(), mod.getRecipeRegistryTracker().getRegistry(),
                RegistryCrafting.resolver(), fuels, MinecraftItemIds.id(Items.COAL));
    }

    private static Set<String> nearbyStations(AltoClef mod) {
        Set<String> result = new HashSet<>();
        for (Block block : STATIONS) {
            mod.getBlockScanner().getNearestBlock(block)
                    .filter(pos -> pos.isWithinDistance(mod.getPlayer().getPos(), STATION_RANGE))
                    .ifPresent(pos -> result.add(MinecraftItemIds.id(block.asItem())));
        }
        return result;
    }
}
