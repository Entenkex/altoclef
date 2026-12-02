package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.multiversion.ToolMaterialVer;
import adris.altoclef.multiversion.item.ItemVer;
import adris.altoclef.planning.BlockNeed;
import adris.altoclef.planning.Finder;
import adris.altoclef.planning.FoodNeed;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.planning.ToolNeed;
import adris.altoclef.planning.WayChoices;
import adris.altoclef.util.helpers.ItemHelper;
import net.minecraft.item.AxeItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Watches the inventory and says what is missing and what that is worth. Gets nothing itself (docs/procurement.md 2.5).
 */
public final class InventoryManager {

    /** Not eaten if it can be helped. */
    private static final Set<Item> BAD = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO, Items.PUFFERFISH, Items.CHICKEN,
            Items.SUSPICIOUS_STEW, Items.CHORUS_FRUIT);
    /** Not worked for: too good, or its price is guessed much too low (one leaf in 200 drops an apple, fish have to be swum after). */
    private static final Set<Item> NOT_WISHED = Set.of(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_CARROT, Items.APPLE,
            Items.COOKED_COD, Items.COOKED_SALMON, Items.COD, Items.SALMON, Items.TROPICAL_FISH);

    private static final List<Class<?>> TOOLS = List.of(PickaxeItem.class, AxeItem.class, ShovelItem.class, SwordItem.class);

    /** Another food is taken instead if it costs this much of the first one. */
    private static final double CHANGE = 0.7;

    private static List<String> foods;

    private InventoryManager() {
    }

    /** @param notFood what is wanted for something else */
    public static FoodNeed foodNeed(AltoClef mod, List<ItemTarget> notFood) {
        int ready = 0, edible = 0;
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            Item item = stack.getItem();
            if (!ItemVer.isFood(stack) || BAD.contains(item) || isFor(notFood, item)) continue;
            int points = points(item) * stack.getCount();
            edible += points;
            if (cooked(item).isEmpty()) ready += points;
        }
        return FoodNeed.of(mod.getPlayer().getHungerManager().getFoodLevel(), ready, edible, !rawInInventory(mod, notFood).isEmpty(),
                mod.getModSettings().getFoodRules());
    }

    /**
     * @param target how many there should be in the inventory
     * @param cooks  only cooks what is there
     */
    public record Food(ItemTarget target, double price, boolean cooks) {
    }

    /**
     * What to get, empty if nothing is worth it. If it can wait only what is known is considered, nothing is looked for.
     */
    public static Optional<Food> food(AltoClef mod, FoodNeed need, List<ItemTarget> notFood, Set<String> stations, Finder finder, WayChoices choices) {
        if (need.worth() <= 0) return Optional.empty();
        if (need.isUrgent()) return cheapest(mod, need, need.least(), notFood, stations, finder, choices);
        Optional<Food> result = Optional.empty();
        if (need.kind() == FoodNeed.Kind.REFILL) {
            result = cheapest(mod, need, need.missing(), notFood, stations, finder, choices);
            if (result.isEmpty()) result = cheapest(mod, need, need.least(), notFood, stations, finder, choices);
        }
        return result.isEmpty() && need.cook() ? cook(mod, need, notFood, stations, finder, choices) : result;
    }

    /** The cheapest per point. */
    private static Optional<Food> cheapest(AltoClef mod, FoodNeed need, int points, List<ItemTarget> notFood, Set<String> stations, Finder finder, WayChoices choices) {
        Food best = null;
        for (String name : foods()) {
            Item item = TaskCatalogue.getItemMatches(name)[0];
            if (isFor(notFood, item)) continue;
            ItemTarget target = new ItemTarget(name, mod.getItemStorage().getItemCountInventoryOnly(item) + count(points, item));
            double price = ShoppingPlans.price(mod, target, stations, finder, choices, !need.isUrgent());
            if (!Double.isInfinite(price) && price <= need.worth() && (best == null || price < best.price())) best = new Food(target, price, false);
        }
        return Optional.ofNullable(best);
    }

    /** All of one kind, or as much as is needed for the minimum. */
    private static Optional<Food> cook(AltoClef mod, FoodNeed need, List<ItemTarget> notFood, Set<String> stations, Finder finder, WayChoices choices) {
        int minimum = mod.getModSettings().getFoodRules().minimum();
        Food best = null;
        int bestPoints = 0;
        for (Item raw : rawInInventory(mod, notFood)) {
            Item cooked = cooked(raw).orElseThrow();
            int there = mod.getItemStorage().getItemCountInventoryOnly(raw);
            for (int count : new int[]{there, Math.min(there, count(minimum, cooked))}) {
                ItemTarget target = new ItemTarget(cooked, mod.getItemStorage().getItemCountInventoryOnly(cooked) + count);
                double price = ShoppingPlans.price(mod, target, stations, finder, choices, true);
                int points = count * points(cooked);
                if (Double.isInfinite(price) || price > need.worth() || points <= bestPoints) continue;
                best = new Food(target, price, true);
                bestPoints = points;
            }
        }
        return Optional.ofNullable(best);
    }

    private static Set<Item> rawInInventory(AltoClef mod, List<ItemTarget> notFood) {
        Set<Item> result = new LinkedHashSet<>();
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            Item item = stack.getItem();
            Optional<Item> cooked = cooked(item);
            if (cooked.isPresent() && !isFor(notFood, item) && !isFor(notFood, cooked.get())) result.add(item);
        }
        return result;
    }

    private static boolean isFor(List<ItemTarget> targets, Item item) {
        return targets.stream().anyMatch(target -> target.matches(item));
    }

    private static int count(int points, Item item) {
        return (int) Math.ceil(points / (double) points(item));
    }

    /** @param target how many of this block there should be in the inventory */
    public record Blocks(ItemTarget target, double price) {
    }

    /**
     * Building blocks if there are fewer than the minimum: up to the amount that is kept, of the cheapest block that is known (docs/procurement.md 4.13).
     */
    public static Optional<Blocks> buildingBlocks(AltoClef mod, List<ItemTarget> goals, Set<String> stations, Finder finder, WayChoices choices) {
        int missing = BlockNeed.missing(buildingBlockCount(mod, goals), mod.getModSettings().getMinimumBuildingBlocks(),
                mod.getModSettings().getReservedBuildingBlockCount());
        if (missing == 0) return Optional.empty();
        double worth = mod.getModSettings().getBuildingBlockTicks();
        Blocks best = null;
        for (Item item : mod.getModSettings().getThrowawayItems(true)) {
            if (!(item instanceof BlockItem) || isFor(goals, item)) continue;
            Optional<String> name = catalogueName(item);
            if (name.isEmpty()) continue;
            ItemTarget target = new ItemTarget(name.get(), mod.getItemStorage().getItemCountInventoryOnly(item) + missing);
            double price = ShoppingPlans.price(mod, target, goals, stations, finder, choices, true);
            if (price <= worth && (best == null || price < best.price())) best = new Blocks(target, price);
        }
        return Optional.ofNullable(best);
    }

    /**
     * Throwaway blocks, also protected ones (a plan protects what it collects), but not those for the goals. Unlike
     * {@code StorageHelper.getNumberOfThrowawayBlocks}, else blocks got for building would count as none.
     */
    public static int buildingBlockCount(AltoClef mod, List<ItemTarget> goals) {
        int result = 0;
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            Item item = stack.getItem();
            if (item instanceof BlockItem && mod.getModSettings().isThrowaway(item) && !isFor(goals, item)) result += stack.getCount();
        }
        return result;
    }

    /** The catalogue entry for exactly this item. */
    private static Optional<String> catalogueName(Item item) {
        for (ResourceInfo info : TaskCatalogue.resourceInfos().values()) {
            if (info.items().size() == 1 && info.items().contains(MinecraftItemIds.id(item))) return Optional.of(info.name());
        }
        return Optional.empty();
    }

    /** Tool (item id) → uses left, all of them together. Unbreaking isn't counted. */
    public static Map<String, Integer> toolUses(AltoClef mod) {
        Map<String, Integer> result = new TreeMap<>();
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            if (stack.getItem() instanceof ToolItem) result.merge(MinecraftItemIds.id(stack.getItem()), usesLeft(stack), Integer::sum);
        }
        return result;
    }

    /**
     * @param target how many there should be in the inventory
     * @param worth  ticks it may cost
     */
    public record WornTool(ItemTarget target, Item item, int uses, double worth) {
    }

    /** The best tools of each kind, if they are nearly broken. What is worth most comes first. */
    public static List<WornTool> wornTools(AltoClef mod, List<ItemTarget> goals) {
        List<WornTool> result = new ArrayList<>();
        int minimum = mod.getModSettings().getMinimumToolUses();
        for (Class<?> kind : TOOLS) {
            int level = -1, uses = 0;
            Item item = null;
            for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
                if (!kind.isInstance(stack.getItem())) continue;
                int its = ToolMaterialVer.getMiningLevel((ToolItem) stack.getItem());
                if (its < level) continue;
                if (its > level) uses = 0;
                level = its;
                item = stack.getItem();
                uses += usesLeft(stack);
            }
            if (item == null || isFor(goals, item)) continue;
            double worth = ToolNeed.worth(uses, minimum, item.getDefaultStack().getMaxDamage());
            if (worth > 0) result.add(new WornTool(new ItemTarget(item, mod.getItemStorage().getItemCountInventoryOnly(item) + 1), item, uses, worth));
        }
        result.sort(Comparator.comparingDouble(tool -> -tool.worth()));
        return result;
    }

    private static int usesLeft(ItemStack stack) {
        return stack.getMaxDamage() - stack.getDamage();
    }

    public static boolean isClearlyCheaper(Food other, double price) {
        return other.price() < CHANGE * price;
    }

    /** Catalogue entries. */
    private static List<String> foods() {
        if (foods == null) {
            List<String> result = new ArrayList<>();
            for (ResourceInfo info : TaskCatalogue.resourceInfos().values()) {
                if (info.items().size() != 1 || result.contains(info.name())) continue;
                Item item = TaskCatalogue.getItemMatches(info.name())[0];
                // Stews and the like take a slot each.
                if (!ItemVer.isFood(item) || BAD.contains(item) || NOT_WISHED.contains(item) || item.getMaxCount() == 1) continue;
                result.add(info.name());
            }
            foods = result;
        }
        return foods;
    }

    /** What becomes of raw food. */
    private static Optional<Item> cooked(Item item) {
        return item == Items.POTATO ? Optional.of(Items.BAKED_POTATO) : ItemHelper.getCookedFood(item);
    }

    private static int points(Item item) {
        return Math.max(1, ItemVer.getFoodComponent(item).getHunger());
    }
}
