package adris.altoclef.recipes;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * "Any bed", "any stairs": items with the same recipe, except for one material that differs and has to be the same within a
 * recipe (3 wool of one colour). Decides which of them to make from an inventory. Everything comes from the recipes, there is
 * no list of woods or colours. Does not depend on Minecraft.
 */
public final class VariantFamily {

    /**
     * @param output   item id
     * @param recipe   makes {@code output} from {@link VariantFamily#materialPerCraft()} of {@code material} and what all have in common
     * @param material item id
     * @param sources  item id → how many of the material one of it gives (log → 4 planks)
     */
    public record Variant(String output, Recipe recipe, String material, Map<String, Integer> sources) {

        /** How much of the material there is, with what can be made into it. */
        public int material(Map<String, Integer> inventory) {
            int result = inventory.getOrDefault(material, 0);
            for (Map.Entry<String, Integer> source : sources.entrySet()) {
                result += inventory.getOrDefault(source.getKey(), 0) * source.getValue();
            }
            return result;
        }
    }

    public enum Action {
        /** There are enough already. */
        DONE,
        /** Not enough for all that is missing: collect any material, {@link Choice#count()} = how much there should be at least. */
        COLLECT,
        /** Make the material first, {@link Choice#count()} = how much of it there should be. */
        CONVERT,
        /** {@link Choice#count()} = how many of the variant there should be. */
        CRAFT
    }

    /**
     * @param variant null for DONE and COLLECT
     * @param source  what to make the material from (CONVERT only)
     */
    public record Choice(Action action, Variant variant, int count, String source) {
    }

    private final List<Variant> variants;
    private final int materialPerCraft;
    private final int outputPerCraft;

    private VariantFamily(List<Variant> variants, int materialPerCraft, int outputPerCraft) {
        this.variants = List.copyOf(variants);
        this.materialPerCraft = materialPerCraft;
        this.outputPerCraft = outputPerCraft;
    }

    public List<Variant> variants() {
        return variants;
    }

    public int materialPerCraft() {
        return materialPerCraft;
    }

    public int outputPerCraft() {
        return outputPerCraft;
    }

    public Set<String> materials() {
        Set<String> result = new TreeSet<>();
        for (Variant variant : variants) result.add(variant.material());
        return result;
    }

    /**
     * @return empty if the recipes don't differ in exactly one material
     */
    public static Optional<VariantFamily> of(RecipeRegistry registry, Collection<String> outputs) {
        Map<String, Recipe> byOutput = new TreeMap<>();
        for (Recipe recipe : sameLayout(registry, outputs, Station.CRAFTING)) {
            byOutput.merge(recipe.output().item(), recipe, (a, b) -> before(a, b) ? a : b);
        }
        if (byOutput.size() < 2) return Optional.empty();
        List<Recipe> recipes = new ArrayList<>(byOutput.values());
        List<Integer> differing = new ArrayList<>();
        for (int slot = 0; slot < slots(recipes.get(0)).size(); slot++) {
            Set<Set<String>> contents = new HashSet<>();
            for (Recipe recipe : recipes) contents.add(slots(recipe).get(slot).items());
            if (contents.size() > 1) differing.add(slot);
        }
        Set<String> materials = new TreeSet<>();
        Map<Recipe, String> materialOf = new LinkedHashMap<>();
        for (Recipe recipe : recipes) {
            Set<String> items = new TreeSet<>();
            for (int slot : differing) items.addAll(slots(recipe).get(slot).items());
            if (items.size() != 1) return Optional.empty();
            materials.addAll(items);
            materialOf.put(recipe, items.iterator().next());
        }
        List<Variant> variants = new ArrayList<>();
        materialOf.forEach((recipe, material) ->
                variants.add(new Variant(recipe.output().item(), recipe, material, sources(registry, material, materials))));
        return Optional.of(new VariantFamily(variants, differing.size(), recipes.get(0).output().count()));
    }

    /** What becomes the material in a single slot. Not another variant's material (dyeing wool). */
    private static Map<String, Integer> sources(RecipeRegistry registry, String material, Set<String> materials) {
        Map<String, Integer> result = new TreeMap<>();
        for (Recipe recipe : registry.byOutput(material, Station.CRAFTING)) {
            List<Ingredient> ingredients = recipe.shape().ingredients();
            if (ingredients.size() != 1) continue;
            for (String item : ingredients.get(0).items()) {
                if (!materials.contains(item)) result.merge(item, recipe.output().count(), Math::max);
            }
        }
        return result;
    }

    private static boolean before(Recipe a, Recipe b) {
        if (RecipeRegistry.isMainRecipe(a) != RecipeRegistry.isMainRecipe(b)) return RecipeRegistry.isMainRecipe(a);
        return a.id().compareTo(b.id()) < 0;
    }

    private static List<Ingredient> slots(Recipe recipe) {
        return recipe.shape() instanceof RecipeShape.Shaped shaped ? shaped.cells() : recipe.shape().ingredients();
    }

    /**
     * The recipes for any of the outputs that are laid out the same way (the way most of them are), none that is made from
     * one of the outputs (dyeing a bed).
     */
    public static List<Recipe> sameLayout(RecipeRegistry registry, Collection<String> outputs, Station station) {
        Map<String, List<Recipe>> byLayout = new TreeMap<>();
        for (String output : outputs) {
            for (Recipe recipe : registry.byOutput(output, station)) {
                if (recipe.shape().ingredients().stream().anyMatch(i -> outputs.stream().anyMatch(i::matches))) continue;
                byLayout.computeIfAbsent(layout(recipe), k -> new ArrayList<>()).add(recipe);
            }
        }
        return byLayout.values().stream().max(Comparator.comparingInt(List::size)).orElse(List.of());
    }

    private static String layout(Recipe recipe) {
        StringBuilder result = new StringBuilder().append(recipe.output().count()).append(':');
        if (recipe.shape() instanceof RecipeShape.Shaped shaped) {
            result.append(shaped.width()).append('x');
            for (Ingredient cell : shaped.cells()) result.append(cell.isEmpty() ? '-' : '#');
        } else {
            result.append(recipe.shape().ingredients().size());
        }
        return result.toString();
    }

    /** How often {@code variant} can be made, as far as the material goes. */
    public int crafts(Variant variant, Map<String, Integer> inventory) {
        return variant.material(inventory) / materialPerCraft;
    }

    /** Nothing has to be collected or converted for one craft of some variant. */
    public boolean hasMaterialForOne(Map<String, Integer> inventory) {
        return variants.stream().anyMatch(v -> inventory.getOrDefault(v.material(), 0) >= materialPerCraft);
    }

    /** What can be made most often first, then what there is most material of. */
    public List<Variant> byMaterial(Map<String, Integer> inventory) {
        return variants.stream().sorted(Comparator
                .comparingInt((Variant v) -> -v.material(inventory))
                .thenComparingInt(v -> -inventory.getOrDefault(v.material(), 0))
                .thenComparing(Variant::output)).toList();
    }

    /**
     * What to do next to have {@code wanted} of any of the variants. Only starts to craft when there is material for all of them.
     *
     * @param preferred output to stay with as long as it can be made, or null
     */
    public Choice choose(Map<String, Integer> inventory, int wanted, String preferred) {
        int missing = wanted;
        int possible = 0;
        for (Variant variant : variants) {
            missing -= inventory.getOrDefault(variant.output(), 0);
            possible += crafts(variant, inventory);
        }
        if (missing <= 0) return new Choice(Action.DONE, null, 0, null);
        int needed = (missing + outputPerCraft - 1) / outputPerCraft;
        if (possible < needed) {
            int there = variants.stream().mapToInt(v -> inventory.getOrDefault(v.material(), 0)).sum();
            int rest = variants.stream().mapToInt(v -> v.material(inventory) % materialPerCraft).max().orElse(0);
            return new Choice(Action.COLLECT, null, there + (needed - possible) * materialPerCraft - rest, null);
        }
        Variant variant = variants.stream()
                .filter(v -> v.output().equals(preferred) && crafts(v, inventory) > 0).findFirst()
                .orElseGet(() -> byMaterial(inventory).get(0));
        int now = Math.min(crafts(variant, inventory), needed);
        int material = now * materialPerCraft;
        if (inventory.getOrDefault(variant.material(), 0) < material) {
            String source = variant.sources().keySet().stream()
                    .max(Comparator.comparingInt((String item) -> inventory.getOrDefault(item, 0))
                            .thenComparing(Comparator.reverseOrder())).orElseThrow();
            return new Choice(Action.CONVERT, variant, material, source);
        }
        int more = Math.min(now * outputPerCraft, missing);
        return new Choice(Action.CRAFT, variant, inventory.getOrDefault(variant.output(), 0) + more, null);
    }
}
