package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.planning.Finder;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ShoppingPlan;
import adris.altoclef.planning.ShoppingPlanner;
import adris.altoclef.planning.StationCosts;
import adris.altoclef.planning.WayChoices;
import adris.altoclef.recipes.RecipeRegistry;
import adris.altoclef.tasks.L2_Processes.container.DoStuffInContainerTask;
import adris.altoclef.tasks.L2_Processes.entity.HuntProcess;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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

    /** With all ways and what they cost here and now. */
    public static ShoppingPlanner.Priced planWithOffers(AltoClef mod, List<ItemTarget> targets) {
        return planWithOffers(mod, targets, stations(mod, Map.of()), Set.of(), false, finder(mod), new WayChoices());
    }

    /**
     * @param finder  see {@link #finder}
     * @param choices what was chosen before
     */
    public static ShoppingPlanner.Priced planWithOffers(AltoClef mod, List<ItemTarget> targets, Set<String> stations,
                                                        Set<String> ownStations, boolean keepTables, Finder finder, WayChoices choices) {
        return planner(mod).planWithOffers(goals(targets), RegistryCrafting.inventoryAndGrid(mod), stations, ownStations, keepTables, finder, choices);
    }

    /**
     * What a target would cost in ticks, infinite if it can't be had.
     *
     * @param known only with what is known, nothing is looked for
     */
    public static double price(AltoClef mod, ItemTarget target, Set<String> stations, Finder finder, WayChoices choices, boolean known) {
        return price(mod, target, List.of(), stations, finder, choices, known);
    }

    /** @param kept what is there for these isn't used */
    public static double price(AltoClef mod, ItemTarget target, List<ItemTarget> kept, Set<String> stations, Finder finder, WayChoices choices, boolean known) {
        return planner(mod).price(goals(List.of(target)).get(0), goals(kept), RegistryCrafting.inventoryAndGrid(mod), stations, finder, choices, known);
    }

    /** What the trackers know, asked anew every time: a millisecond each, see {@link adris.altoclef.planning.FinderCache}. */
    public static Finder finder(AltoClef mod) {
        return way -> find(mod, way);
    }

    /** What lies around, is in chests, mobs, blocks and crops, as far as the trackers know. */
    private static Optional<Finder.Found> find(AltoClef mod, ResourceInfo way) {
        if (way.kind() == ResourceInfo.Kind.DROP) {
            List<ItemEntity> drops = mod.getEntityTracker().getOfferedDrops(items(way));
            Vec3d player = mod.getPlayer().getPos();
            return drops.stream().mapToDouble(drop -> DoStuffInContainerTask.walkCost(player, drop.getPos())).min().stream().boxed().findFirst()
                    .map(cost -> new Finder.Found(cost, drops.stream().mapToInt(drop -> drop.getStack().getCount()).sum()));
        }
        if (way.kind() == ResourceInfo.Kind.CONTAINER) {
            Item[] items = items(way);
            return Containers.nearestWith(mod, items).map(container -> new Finder.Found(Containers.cost(mod, container.getBlockPos()), container.getItemCount(items)));
        }
        if (way.kind() == ResourceInfo.Kind.MOB) {
            Class<?> mob = TaskCatalogue.mobClass(way.name());
            if (mob == null) return Optional.empty();
            List<Entity> mobs = mod.getEntityTracker().getReachable(mob, HuntProcess::hasDrops);
            Vec3d player = mod.getPlayer().getPos();
            return mobs.stream().mapToDouble(entity -> DoStuffInContainerTask.walkCost(player, entity.getPos())).min().stream().boxed().findFirst()
                    .map(cost -> new Finder.Found(cost, Math.max(1, (int) (mobs.size() * way.perKill()))));
        }
        Block[] blocks = switch (way.kind()) {
            case MINE -> TaskCatalogue.minedBlocks(way.name());
            case CROP -> TaskCatalogue.cropBlocks(way.name());
            default -> new Block[0];
        };
        if (blocks.length == 0) return Optional.empty();
        Vec3d from = mod.getPlayer().getPos();
        List<BlockPos> known = WorldHelper.filterBreakable(mod.getBlockScanner().getKnownLocations(blocks).stream()
                .filter(pos -> mod.getBlockScanner().isBlockAtPosition(pos, blocks))
                .filter(pos -> way.kind() != ResourceInfo.Kind.CROP || mod.getWorld().getBlockState(pos).getBlock() instanceof CropBlock crop
                        && crop.isMature(mod.getWorld().getBlockState(pos)))
                .toList());
        return known.stream().mapToDouble(pos -> DoStuffInContainerTask.walkCost(from, WorldHelper.toVec3d(pos))).min().stream().boxed()
                .findFirst().map(cost -> new Finder.Found(cost, known.size()));
    }

    public static boolean canStartWith(AltoClef mod, ShoppingPlan plan, ShoppingPlan.Step step, Set<String> stations) {
        return plan.canStartWith(step, RegistryCrafting.inventoryAndGrid(mod), stations);
    }

    public static List<ShoppingPlan.Step> readyToCollect(AltoClef mod, ShoppingPlan plan, Set<String> stations) {
        String dimension = WorldHelper.getCurrentDimension().name();
        return plan.readyToCollect(RegistryCrafting.inventoryAndGrid(mod), stations).stream()
                .filter(step -> step.dimension() == null || step.dimension().equals(dimension)).toList();
    }

    private static Item[] items(ResourceInfo way) {
        return MinecraftItemIds.items(way.items());
    }

    /** The nearest known place for a collecting step, as far as the bot can get there. */
    public static Optional<BlockPos> nearest(AltoClef mod, ShoppingPlan.Step step) {
        if (step.kind() == ResourceInfo.Kind.DROP) {
            Vec3d player = mod.getPlayer().getPos();
            return mod.getEntityTracker().getOfferedDrops(PlanSteps.items(step.key())).stream()
                    .min(Comparator.comparingDouble(drop -> DoStuffInContainerTask.walkCost(player, drop.getPos()))).map(Entity::getBlockPos);
        }
        if (step.kind() == ResourceInfo.Kind.CONTAINER) {
            return Containers.nearestWith(mod, PlanSteps.items(step.key())).map(ContainerCache::getBlockPos);
        }
        Block[] blocks = step.kind() == ResourceInfo.Kind.MINE ? TaskCatalogue.minedBlocks(step.name()) : TaskCatalogue.blocksToMine(step.name());
        if (blocks.length == 0) return Optional.empty();
        return mod.getBlockScanner().getNearestBlock(mod.getPlayer().getPos(), WorldHelper::canBreak, blocks);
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

    /** The same with offers, at this place in the world. */
    public static Map<ResourceInfo, ShoppingPlanner.Priced> priceEverything(AltoClef mod) {
        ShoppingPlanner planner = planner(mod);
        Map<ResourceInfo, Optional<Finder.Found>> found = new HashMap<>();
        Finder finder = way -> found.computeIfAbsent(way, w -> find(mod, w));
        Map<ResourceInfo, ShoppingPlanner.Priced> result = new LinkedHashMap<>();
        for (ResourceInfo info : TaskCatalogue.resourceInfos().values()) {
            result.computeIfAbsent(info, i -> planner.planWithOffers(
                    List.of(new ShoppingPlanner.Goal(i.name(), i.items(), 1)), Map.of(), Set.of(), finder));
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
            cached = new ShoppingPlanner(TaskCatalogue.resourceInfos(), TaskCatalogue.alternativeInfos(), registry, RegistryCrafting.resolver(), fuels,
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
