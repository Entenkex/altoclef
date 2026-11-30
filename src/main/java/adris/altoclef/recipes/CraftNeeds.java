package adris.altoclef.recipes;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The amounts of a craft: what is missing, how to fill the grid. Does not depend on Minecraft.
 *
 * @param <I> item
 */
public final class CraftNeeds<I> {

    /** Any of some items, so many of them per craft. */
    public record Group<I>(Set<I> items, int perCraft) {
    }

    private final List<Group<I>> groups;

    private CraftNeeds(List<Group<I>> groups) {
        this.groups = groups;
    }

    /** @param cells the filled cells of the grid, each one what may lie in it */
    public static <I> CraftNeeds<I> of(Collection<Set<I>> cells) {
        Map<Set<I>, Integer> counts = new LinkedHashMap<>();
        for (Set<I> cell : cells) counts.merge(cell, 1, Integer::sum);
        List<Group<I>> groups = new ArrayList<>();
        counts.forEach((items, count) -> groups.add(new Group<>(items, count)));
        return new CraftNeeds<>(groups);
    }

    public List<Group<I>> groups() {
        return groups;
    }

    /** How often to craft to have {@code wanted} altogether. */
    public static int crafts(int wanted, int have, int perCraft) {
        return Math.max(0, (int) Math.ceil((wanted - have) / (double) perCraft));
    }

    /**
     * What is missing per group, each item counted once. Takes what is there away from {@code stock}, so that several crafts can be asked
     * for one after the other.
     */
    public Map<Group<I>, Integer> take(int crafts, Map<I, Integer> stock) {
        Map<Group<I>, Integer> missing = new LinkedHashMap<>();
        // The ones with the least choice first: oak planks before any planks.
        List<Group<I>> order = new ArrayList<>(groups);
        order.sort(Comparator.comparingInt(group -> group.items().size()));
        for (Group<I> group : order) {
            int left = group.perCraft() * crafts;
            List<I> items = new ArrayList<>(group.items());
            // What another group doesn't want first, then what there is most of.
            items.sort(Comparator.<I>comparingLong(item -> groups.stream().filter(g -> g.items().contains(item)).count())
                    .thenComparing(item -> -stock.getOrDefault(item, 0)));
            for (I item : items) {
                int taken = Math.min(left, stock.getOrDefault(item, 0));
                if (taken <= 0) continue;
                stock.merge(item, -taken, Integer::sum);
                left -= taken;
            }
            if (left > 0) missing.put(group, left);
        }
        return missing;
    }

    /** More crafts than this are not possible with the stock. */
    public int atMost(Map<I, Integer> stock) {
        int result = Integer.MAX_VALUE;
        for (Group<I> group : groups) {
            int there = group.items().stream().mapToInt(item -> stock.getOrDefault(item, 0)).sum();
            result = Math.min(result, there / group.perCraft());
        }
        return groups.isEmpty() ? 0 : result;
    }

    /** What to do with the recipe book next. */
    public enum Fill {
        /** Put in as much as fits, it isn't too much. */
        ALL,
        /** Put in one more. */
        ONE,
        /** There is as much in the grid as is needed. */
        TAKE
    }

    /**
     * @param crafts how many are needed
     * @param inGrid how many the grid is filled for
     * @param full   putting in one more had no effect
     */
    public Fill fill(int crafts, int inGrid, boolean full, Map<I, Integer> stockWithGrid) {
        if (inGrid > 0 && (inGrid >= crafts || full)) return Fill.TAKE;
        int possible = atMost(stockWithGrid);
        if (inGrid > 0 && inGrid >= possible) return Fill.TAKE;
        return possible <= crafts || crafts >= 64 ? Fill.ALL : Fill.ONE;
    }
}
