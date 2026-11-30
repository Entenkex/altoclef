package adris.altoclef.recipes;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * "Any planks", "any bed": which of the recipes how often, so that what is there is enough. Does not depend on Minecraft.
 */
public final class VariantSplit {

    private VariantSplit() {
    }

    /** @return crafts per recipe, {@code crafts} altogether; what there is no material for goes to the one there is most for */
    public static Map<Recipe, Integer> split(Collection<Recipe> recipes, int crafts, Map<String, Integer> stock) {
        Map<String, Integer> left = new HashMap<>(stock);
        Map<Recipe, Integer> result = new LinkedHashMap<>();
        int missing = crafts;
        while (missing > 0) {
            Recipe best = null;
            int most = 0;
            for (Recipe recipe : recipes) {
                int possible = needs(recipe).atMost(left);
                if (possible > most) {
                    best = recipe;
                    most = possible;
                }
            }
            if (best == null) break;
            int now = Math.min(missing, most);
            // Several groups may want the same items: then it is less than that.
            while (now > 0 && !needs(best).take(now, new HashMap<>(left)).isEmpty()) now--;
            if (now == 0) break;
            needs(best).take(now, left);
            result.merge(best, now, Integer::sum);
            missing -= now;
        }
        if (missing > 0 && !recipes.isEmpty()) {
            Recipe first = result.isEmpty() ? mostLikely(recipes, stock) : result.keySet().iterator().next();
            result.merge(first, missing, Integer::sum);
        }
        return result;
    }

    /** What is missing for so many crafts of any of the recipes, the cells taken together (any log, any wool). */
    public static Map<CraftNeeds.Group<String>, Integer> missing(Collection<Recipe> recipes, int crafts, Map<String, Integer> stock) {
        List<Set<String>> cells = new ArrayList<>();
        for (Recipe recipe : recipes) {
            List<Ingredient> ingredients = recipe.shape().ingredients();
            for (int i = 0; i < ingredients.size(); i++) {
                if (cells.size() <= i) cells.add(new TreeSet<>());
                cells.get(i).addAll(ingredients.get(i).items());
            }
        }
        return CraftNeeds.of(cells).take(crafts, new HashMap<>(stock));
    }

    /** Nothing can be made: the one with the most of its ingredients. */
    private static Recipe mostLikely(Collection<Recipe> recipes, Map<String, Integer> stock) {
        Recipe best = null;
        int most = -1;
        for (Recipe recipe : recipes) {
            int there = needs(recipe).groups().stream().mapToInt(group -> Math.min(group.perCraft(),
                    group.items().stream().mapToInt(item -> stock.getOrDefault(item, 0)).sum())).sum();
            if (there > most) {
                best = recipe;
                most = there;
            }
        }
        return best;
    }

    private static CraftNeeds<String> needs(Recipe recipe) {
        return CraftNeeds.of(recipe.shape().ingredients().stream().filter(i -> !i.isEmpty()).map(Ingredient::items).toList());
    }
}
