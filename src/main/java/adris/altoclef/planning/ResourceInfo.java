package adris.altoclef.planning;

import adris.altoclef.recipes.ItemIds;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What the planner knows about one catalogue entry. Does not depend on Minecraft.
 *
 * @param name      catalogue name ({@code "planks"}, {@code "raw_iron"})
 * @param items     item ids it collects (several = any of them)
 * @param kind      how it is obtained
 * @param tier      pickaxe needed, see {@link PickaxeTier} (0 = hand)
 * @param dimension where it is found, null if anywhere; only meaningful for kinds that are not made from a recipe
 * @param inputs    catalogue name → used up per item (water bucket: one bucket); not for CRAFT / SMELT (recipe)
 * @param tools     catalogue names of tools that are needed but not used up (shears)
 * @param station   catalogue name of a block that is needed (smithing table), null if none; not for CRAFT / SMELT
 * @param perKill   how many one kill brings on average (MOB, a guess), otherwise 1
 * @param search    ticks to find the first one if none is known (a guess), 0: the one for its kind ({@link WayCosts#search})
 */
public record ResourceInfo(String name, Set<String> items, Kind kind, int tier, String dimension,
                           Map<String, Integer> inputs, List<String> tools, String station, double perKill, double search) {

    public enum Kind {
        /** Crafted, recipe from the registry. */
        CRAFT,
        /** Furnace, recipe from the registry. */
        SMELT,
        /** Smithing table, {@link #inputs}. */
        SMITH,
        MINE, SHEAR, MOB, CROP,
        /** Lies around. Only as much as there is, like {@link #CONTAINER}. */
        DROP,
        /** In a chest. */
        CONTAINER,
        /** Its own task knows how (trading, fluids, searching, ...). */
        OTHER,
        /** Nothing known that gets it, see {@link ShoppingPlan#problems()}. */
        UNKNOWN;

        public boolean fromRecipe() {
            return this == CRAFT || this == SMELT;
        }

        /** Only as much as is known, there is no searching for it. */
        public boolean isLimited() {
            return this == DROP || this == CONTAINER;
        }
    }

    public ResourceInfo {
        Set<String> ids = new TreeSet<>();
        for (String item : items) ids.add(ItemIds.normalize(item));
        items = Collections.unmodifiableSet(ids);
        inputs = Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
        tools = List.copyOf(tools);
    }

    public ResourceInfo(String name, Set<String> items, Kind kind, int tier, String dimension,
                        Map<String, Integer> inputs, List<String> tools, String station) {
        this(name, items, kind, tier, dimension, inputs, tools, station, 1, 0);
    }

    public static ResourceInfo of(String name, Kind kind, String... items) {
        return new ResourceInfo(name, Set.of(items), kind, 0, null, Map.of(), List.of(), null);
    }

    public ResourceInfo withTier(int tier) {
        return new ResourceInfo(name, items, kind, tier, dimension, inputs, tools, station, perKill, search);
    }

    public ResourceInfo withInputs(Map<String, Integer> inputs) {
        return new ResourceInfo(name, items, kind, tier, dimension, inputs, tools, station, perKill, search);
    }

    public ResourceInfo withTool(String tool) {
        return new ResourceInfo(name, items, kind, tier, dimension, inputs, List.of(tool), station, perKill, search);
    }

    public ResourceInfo withStation(String station) {
        return new ResourceInfo(name, items, kind, tier, dimension, inputs, tools, station, perKill, search);
    }

    public ResourceInfo withSearch(double search) {
        return new ResourceInfo(name, items, kind, tier, dimension, inputs, tools, station, perKill, search);
    }

    public ResourceInfo withPerKill(double perKill) {
        return new ResourceInfo(name, items, kind, tier, dimension, inputs, tools, station, perKill, search);
    }

    /**
     * Under which key the planner counts it: the item id, or {@code @name} if it may be any of several items.
     */
    public String key() {
        return items.size() == 1 ? items.iterator().next() : "@" + name;
    }

    /** Pickaxe levels, same order as {@code MiningRequirement}. */
    public static final class PickaxeTier {
        private static final Map<String, Integer> BY_ITEM = new TreeMap<>(Map.of(
                "minecraft:wooden_pickaxe", 1, "minecraft:golden_pickaxe", 1, "minecraft:stone_pickaxe", 2,
                "minecraft:iron_pickaxe", 3, "minecraft:diamond_pickaxe", 4, "minecraft:netherite_pickaxe", 4));
        private static final String[] CHEAPEST = {null, "minecraft:wooden_pickaxe", "minecraft:stone_pickaxe",
                "minecraft:iron_pickaxe", "minecraft:diamond_pickaxe"};

        private PickaxeTier() {
        }

        public static int of(String item) {
            return BY_ITEM.getOrDefault(item, 0);
        }

        /** Item id of the pickaxe to make for a level, null for 0. */
        public static String pickaxe(int tier) {
            return CHEAPEST[tier];
        }
    }
}
