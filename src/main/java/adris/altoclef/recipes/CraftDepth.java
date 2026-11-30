package adris.altoclef.recipes;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * How many crafting / smelting steps away from raw materials an item is: raw = 0, planks = 1, sticks = 2.
 * Used to choose between alternatives (coal before charcoal, sandstone before chiseled sandstone).
 */
public final class CraftDepth {

    private CraftDepth() {
    }

    /**
     * @param raw items that are collected directly (their recipes don't count)
     * @return item → steps; items that can't be made from {@code raw} are missing
     */
    public static Map<String, Integer> compute(RecipeRegistry registry, Set<String> raw) {
        Map<String, Integer> depth = new HashMap<>();
        for (String item : raw) depth.put(ItemIds.normalize(item), 0);
        boolean changed = true;
        for (int step = 1; changed; step++) {
            Map<String, Integer> found = new HashMap<>();
            for (Recipe recipe : registry.all()) {
                String output = recipe.output().item();
                if (depth.containsKey(output)) continue;
                boolean makeable = recipe.shape().ingredients().stream()
                        .allMatch(ingredient -> ingredient.items().stream().anyMatch(depth::containsKey));
                if (makeable) found.put(output, step);
            }
            depth.putAll(found);
            changed = !found.isEmpty();
        }
        return depth;
    }
}
