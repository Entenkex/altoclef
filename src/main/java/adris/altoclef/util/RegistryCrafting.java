package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.planning.ResourceInfo;
import adris.altoclef.recipes.CraftDepth;
import adris.altoclef.recipes.Ingredient;
import adris.altoclef.recipes.IngredientResolver;
import adris.altoclef.recipes.Recipe;
import adris.altoclef.recipes.RecipeRegistry;
import adris.altoclef.recipes.Station;
import adris.altoclef.recipes.VariantFamily;
import adris.altoclef.recipes.VariantSplit;
import adris.altoclef.tasks.L3_Goals.resources.CraftInInventoryTask;
import adris.altoclef.tasks.L3_Goals.ResourceTask;
import adris.altoclef.tasks.L3_Goals.resources.CraftInTableTask;
import adris.altoclef.tasks.L2_Processes.smelting.SmeltInFurnaceTask;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Crafting / smelting tasks built from the recipe registry (game recipes, local fallback otherwise) instead of
 * hand-written grids. Each ingredient is mapped to something the catalogue can collect ({@link IngredientResolver}).
 */
public final class RegistryCrafting {

    private static IngredientResolver resolver;
    private static int resolverVersion;

    private RegistryCrafting() {
    }

    /**
     * @return a craft task for {@code count} of {@code output}, or null if no recipe can be used
     */
    public static ResourceTask craftTask(Item output, int count) {
        return craftTarget(output, count).map(RegistryCrafting::craftTask).orElse(null);
    }

    /**
     * Crafting table task if the recipe needs the 3x3 grid, inventory task otherwise.
     */
    public static ResourceTask craftTask(CraftTarget target) {
        return craftTask(target, true, false);
    }

    /**
     * @param collect                  collect missing ingredients first
     * @param ignoreUncataloguedSlots  don't warn about ingredients the catalogue can't collect
     */
    public static ResourceTask craftTask(CraftTarget target, boolean collect, boolean ignoreUncataloguedSlots) {
        return target.isBig()
                ? new CraftInTableTask(target, collect, ignoreUncataloguedSlots)
                : new CraftInInventoryTask(target, collect, ignoreUncataloguedSlots);
    }

    /**
     * A craft task for {@code count} of {@code output} with a recipe that uses one of {@code ingredients}
     * (e.g. gold ingot from nuggets, not from a gold block).
     *
     * @return null (and a warning) if there is no such recipe
     */
    public static ResourceTask craftTaskUsing(Item output, int count, Item... ingredients) {
        return craftTarget(output, count, uses(ingredients)).map(RegistryCrafting::craftTask).orElse(null);
    }

    /**
     * Accepts recipes with at least one ingredient that allows one of {@code items}.
     */
    public static Predicate<Recipe> uses(Item... items) {
        Set<String> ids = new HashSet<>();
        for (Item item : items) ids.add(MinecraftItemIds.id(item));
        return recipe -> recipe.shape().ingredients().stream().anyMatch(i -> ids.stream().anyMatch(i::matches));
    }

    /**
     * The recipe for {@code count} of {@code output}, ingredients mapped to what the catalogue can collect
     * (the inventory decides between alternatives).
     *
     * @return empty (and a warning) if no crafting recipe can be used
     */
    public static Optional<CraftTarget> craftTarget(Item output, int count) {
        return craftTarget(output, count, r -> true);
    }

    /**
     * Like {@link #craftTarget(Item, int)}, only among the recipes {@code filter} accepts (e.g. sticks from bamboo).
     */
    public static Optional<CraftTarget> craftTarget(Item output, int count, Predicate<Recipe> filter) {
        AltoClef mod = AltoClef.getInstance();
        RecipeRegistry registry = mod.getRecipeRegistryTracker().getRegistry();
        IngredientResolver resolver = resolver();
        String outputId = MinecraftItemIds.id(output);
        Map<String, Integer> inventory = inventory(mod);
        Optional<Recipe> chosen = registry.choose(outputId, inventory,
                r -> r.station() == Station.CRAFTING && resolver.canCollectAll(r) && filter.test(r));
        if (chosen.isEmpty()) {
            Debug.logWarning("No usable crafting recipe for " + outputId);
            return Optional.empty();
        }
        Optional<CraftTarget> target = CraftTarget.of(chosen.get(), count,
                ingredient -> resolver.resolve(ingredient, inventory).flatMap(RegistryCrafting::toItemTarget));
        if (target.isEmpty()) {
            Debug.logWarning("Recipe " + chosen.get().id() + " uses items that do not exist in this version");
        }
        return target;
    }

    /**
     * The crafts of a plan's step, with totals to have in the inventory.
     *
     * @param recipe recipe id, or {@code any:...}: any of the outputs, whatever there is material for
     * @param count  how many more
     * @param kept   item ids that are needed for something else
     * @return empty if a recipe can't be used
     */
    public static List<CraftTarget> craftTargets(AltoClef mod, Item[] outputs, String recipe, int count, Set<String> kept) {
        Set<Item> keptItems = Set.of(MinecraftItemIds.items(kept));
        RecipeRegistry registry = mod.getRecipeRegistryTracker().getRegistry();
        Set<String> ids = new TreeSet<>();
        for (Item output : outputs) ids.add(MinecraftItemIds.id(output));
        Map<Recipe, Integer> crafts = new LinkedHashMap<>();
        if (recipe.startsWith("any:")) {
            List<Recipe> variants = VariantFamily.sameLayout(registry, ids, Station.CRAFTING);
            if (variants.isEmpty()) return List.of();
            Map<String, Integer> stock = inventoryAndGrid(mod);
            stock.keySet().removeAll(kept);
            crafts.putAll(VariantSplit.split(variants, variants.get(0).craftsFor(count), stock));
        } else {
            for (String id : ids) {
                registry.byOutput(id, Station.CRAFTING).stream().filter(r -> r.id().equals(recipe)).findFirst()
                        .ifPresent(r -> crafts.put(r, r.craftsFor(count)));
            }
        }
        Map<String, Integer> inventory = inventory(mod);
        Map<String, Integer> totals = new HashMap<>();
        List<CraftTarget> result = new ArrayList<>();
        for (Map.Entry<Recipe, Integer> entry : crafts.entrySet()) {
            Recipe made = entry.getKey();
            int total = totals.merge(made.output().item(), inventory.getOrDefault(made.output().item(), 0) + entry.getValue() * made.output().count(),
                    (before, more) -> before + entry.getValue() * made.output().count());
            // Whatever the recipe takes, the plan has seen to it that there is enough.
            Optional<CraftTarget> target = CraftTarget.of(made, total).map(craft -> craft.keeping(keptItems));
            if (target.isEmpty()) return List.of();
            result.add(target.get());
        }
        return result;
    }

    /**
     * @return a furnace task for {@code count} of {@code output}, or null if no furnace recipe can be used.
     * Between several inputs (raw copper / copper ore) the inventory decides.
     */
    public static ResourceTask smeltTask(Item output, int count) {
        AltoClef mod = AltoClef.getInstance();
        RecipeRegistry registry = mod.getRecipeRegistryTracker().getRegistry();
        IngredientResolver resolver = resolver();
        String outputId = MinecraftItemIds.id(output);
        Map<String, Integer> inventory = inventory(mod);
        Optional<Recipe> chosen = registry.choose(outputId, inventory,
                r -> r.station() == Station.FURNACE && resolver.canCollectAll(r));
        if (chosen.isEmpty()) {
            Debug.logWarning("No usable furnace recipe for " + outputId);
            return null;
        }
        Optional<ItemTarget> material = resolver.resolve(chosen.get().shape().ingredients().get(0), inventory)
                .flatMap(RegistryCrafting::toItemTarget)
                .map(target -> target.isCatalogueItem()
                        ? new ItemTarget(target.getCatalogueName(), count)
                        : new ItemTarget(target.getMatches(), count));
        if (material.isEmpty()) {
            Debug.logWarning("Recipe " + chosen.get().id() + " uses items that do not exist in this version");
            return null;
        }
        return new SmeltInFurnaceTask(new SmeltTarget(new ItemTarget(output, count), material.get()));
    }

    /** How to collect any of {@code items} (the materials of "any bed"), see {@link IngredientResolver#anyOf}. */
    public static Optional<ItemTarget> anyOf(Set<String> items, int count) {
        return resolver().anyOf(items).flatMap(RegistryCrafting::toItemTarget).map(target -> target.isCatalogueItem()
                ? new ItemTarget(target.getCatalogueName(), count)
                : new ItemTarget(target.getMatches(), count));
    }

    /** What to collect before any of the outputs can be made {@code count} times more, as a total; empty if it is all there. */
    public static Optional<ItemTarget> missingForAny(AltoClef mod, Item[] outputs, int count) {
        Set<String> ids = new TreeSet<>();
        for (Item output : outputs) ids.add(MinecraftItemIds.id(output));
        List<Recipe> variants = VariantFamily.sameLayout(mod.getRecipeRegistryTracker().getRegistry(), ids, Station.CRAFTING);
        if (variants.isEmpty()) return Optional.empty();
        Map<String, Integer> inventory = inventoryAndGrid(mod);
        return VariantSplit.missing(variants, variants.get(0).craftsFor(count), inventory).entrySet().stream().findFirst().flatMap(missing -> {
            int there = missing.getKey().items().stream().mapToInt(item -> inventory.getOrDefault(item, 0)).sum();
            return anyOf(missing.getKey().items(), there + missing.getValue());
        });
    }

    /** How to collect what may be any of {@code items} in a recipe. */
    public static Optional<ItemTarget> oneOf(Set<String> items, int count) {
        return resolver().resolve(new Ingredient(items, "")).flatMap(RegistryCrafting::toItemTarget).map(target -> target.isCatalogueItem()
                ? new ItemTarget(target.getCatalogueName(), count)
                : new ItemTarget(target.getMatches(), count));
    }

    private static Optional<ItemTarget> toItemTarget(IngredientResolver.Resolution resolution) {
        if (resolution.isCatalogue()) return Optional.of(new ItemTarget(resolution.catalogueName(), 1));
        return MinecraftItemIds.item(resolution.item()).map(item -> new ItemTarget(item, 1));
    }

    /** Item id → count in the player inventory. */
    public static Map<String, Integer> inventory(AltoClef mod) {
        Map<String, Integer> counts = new HashMap<>();
        for (ItemStack stack : mod.getItemStorage().getItemStacksPlayerInventory(true)) {
            if (!stack.isEmpty()) counts.merge(MinecraftItemIds.id(stack.getItem()), stack.getCount(), Integer::sum);
        }
        return counts;
    }

    /** With what lies in an open crafting grid, else something in the middle of being crafted would count as gone. */
    public static Map<String, Integer> inventoryAndGrid(AltoClef mod) {
        Map<String, Integer> counts = inventory(mod);
        for (ItemStack stack : mod.getItemStorage().getConversionStacks()) {
            counts.merge(MinecraftItemIds.id(stack.getItem()), stack.getCount(), Integer::sum);
        }
        return counts;
    }

    /**
     * Built from the catalogue (static, complete after class loading) and the recipes (anew when they change).
     */
    public static synchronized IngredientResolver resolver() {
        RecipeRegistry registry = AltoClef.getInstance().getRecipeRegistryTracker().getRegistry();
        int version = registry.version();
        if (resolver == null || version != resolverVersion) {
            Map<String, Set<String>> catalogue = new LinkedHashMap<>();
            for (Map.Entry<String, Item[]> entry : TaskCatalogue.catalogueEntries().entrySet()) {
                Set<String> ids = new LinkedHashSet<>();
                for (Item item : entry.getValue()) ids.add(MinecraftItemIds.id(item));
                catalogue.put(entry.getKey(), ids);
            }
            Set<String> obtainable = new HashSet<>();
            for (Item item : TaskCatalogue.directlyObtainableItems()) obtainable.add(MinecraftItemIds.id(item));
            Set<String> otherDimension = new HashSet<>();
            for (Item item : TaskCatalogue.itemsOnlyOutsideOverworld()) otherDimension.add(MinecraftItemIds.id(item));
            Set<String> raw = new HashSet<>();
            for (ResourceInfo info : TaskCatalogue.resourceInfos().values()) {
                if (!info.kind().fromRecipe()) raw.addAll(info.items());
            }
            resolver = new IngredientResolver(catalogue, obtainable, otherDimension, CraftDepth.compute(registry, raw));
            resolverVersion = version;
        }
        return resolver;
    }
}
