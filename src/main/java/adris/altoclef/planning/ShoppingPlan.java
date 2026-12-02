package adris.altoclef.planning;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The result of {@link ShoppingPlanner}: steps in an order in which each one can be done.
 *
 * @param steps    in order
 * @param delivers what the goals need at the end (key → count)
 * @param tables   crafting tables made to be taken along
 * @param problems things the planner could not resolve (empty: the plan is complete)
 */
public record ShoppingPlan(List<Step> steps, Map<String, Integer> delivers, List<String> problems, int tables) {

    public ShoppingPlan(List<Step> steps, Map<String, Integer> delivers, List<String> problems) {
        this(steps, delivers, problems, 0);
    }

    /**
     * @param kind      how
     * @param name      catalogue name
     * @param recipe    recipe id for CRAFT / SMELT, otherwise null
     * @param key       key of what is produced, see {@link ResourceInfo#key()}
     * @param count     how many are produced
     * @param uses      key → used up, including fuel and the station placed for this step
     * @param tier      pickaxe needed (0 = hand)
     * @param tools     item ids of tools that have to be in the inventory
     * @param station   item id of the block it needs, null if none
     * @param places    this step places {@link #station} (it is in {@link #uses}); later steps use the same block
     * @param dimension null if anywhere
     */
    public record Step(ResourceInfo.Kind kind, String name, String recipe, String key, int count, Map<String, Integer> uses,
                       int tier, Set<String> tools, String station, boolean places, String dimension) {

        public boolean sameWork(Step other) {
            return kind == other.kind && name.equals(other.name) && java.util.Objects.equals(recipe, other.recipe)
                    && key.equals(other.key) && tier == other.tier && tools.equals(other.tools)
                    && java.util.Objects.equals(station, other.station) && java.util.Objects.equals(dimension, other.dimension);
        }

        /** Leads away (ore, mobs, ...), not just to the next tree or stone. */
        public boolean isTrip() {
            return !kind.fromRecipe() && !kind.isLimited() && kind != ResourceInfo.Kind.SMITH && (kind != ResourceInfo.Kind.MINE || tier >= 2);
        }

        /** Found in the world, uses nothing up. */
        boolean collects() {
            return (kind == ResourceInfo.Kind.MINE || kind.isLimited()) && uses.isEmpty() && station == null;
        }

        Step withCount(int count) {
            return new Step(kind, name, recipe, key, count, uses, tier, tools, station, places, dimension);
        }

        Step plus(Step other) {
            Map<String, Integer> sum = new LinkedHashMap<>(uses);
            other.uses.forEach((key, n) -> sum.merge(key, n, Integer::sum));
            return new Step(kind, name, recipe, key, count + other.count, sum, tier, tools, station,
                    places || other.places, dimension);
        }
    }

    public ShoppingPlan {
        steps = List.copyOf(steps);
        problems = List.copyOf(problems);
    }

    public boolean isComplete() {
        return problems.isEmpty();
    }

    /**
     * Everything that has to be collected in the world (not crafted or smelted): catalogue name → count.
     */
    public Map<String, Integer> raw() {
        Map<String, Integer> result = new TreeMap<>();
        for (Step step : steps) {
            if (step.kind().fromRecipe() || step.kind() == ResourceInfo.Kind.SMITH) continue;
            result.merge(step.name(), step.count(), Integer::sum);
        }
        return result;
    }

    /**
     * Plays the steps through.
     *
     * @return what goes wrong first (missing input, pickaxe, tool or station), empty if the plan works out
     */
    public Optional<String> check(Map<String, Integer> inventory, Collection<String> nearbyStations) {
        return check(steps, delivers, inventory, nearbyStations);
    }

    static Optional<String> check(List<Step> steps, Map<String, Integer> delivers, Map<String, Integer> inventory,
                                  Collection<String> nearbyStations) {
        Map<String, Integer> have = new HashMap<>(inventory);
        Set<String> stations = new HashSet<>(nearbyStations);
        int tier = 0;
        for (Map.Entry<String, Integer> entry : inventory.entrySet()) {
            if (entry.getValue() > 0) tier = Math.max(tier, ResourceInfo.PickaxeTier.of(entry.getKey()));
        }
        for (Step step : steps) {
            if (tier < step.tier()) return Optional.of(step.name() + ": pickaxe level " + step.tier() + " missing");
            for (String tool : step.tools()) {
                if (have.getOrDefault(tool, 0) <= 0) return Optional.of(step.name() + ": tool " + tool + " missing");
            }
            Optional<String> missing = take(have, step.uses());
            if (missing.isPresent()) return Optional.of(step.name() + ": " + missing.get());
            if (step.places()) stations.add(step.station());
            if (step.station() != null && !stations.contains(step.station())) {
                return Optional.of(step.name() + ": station " + step.station() + " missing");
            }
            have.merge(step.key(), step.count(), Integer::sum);
            tier = Math.max(tier, ResourceInfo.PickaxeTier.of(step.key()));
        }
        return take(have, delivers).map(missing -> "goal: " + missing);
    }

    private static Optional<String> take(Map<String, Integer> have, Map<String, Integer> uses) {
        for (Map.Entry<String, Integer> use : uses.entrySet()) {
            int left = have.getOrDefault(use.getKey(), 0) - use.getValue();
            if (left < 0) return Optional.of(-left + " " + use.getKey() + " missing");
            have.put(use.getKey(), left);
        }
        return Optional.empty();
    }

    /**
     * Moves what is collected for {@code keys} between two steps in front of the first one: mine all the iron before
     * smelting it, also if the first part is already in the inventory.
     */
    private static List<Step> collectBefore(List<Step> steps, int earlier, int later, Set<String> keys) {
        List<Step> moved = new ArrayList<>();
        List<Step> rest = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            boolean collects = !step.kind().fromRecipe() && step.uses().isEmpty() && keys.contains(step.key());
            (i > earlier && i < later && collects ? moved : rest).add(step);
        }
        rest.addAll(earlier, moved);
        return rest;
    }

    /**
     * Moves the last step that makes {@code key}, with everything it alone needs, as far forward as it works out.
     */
    ShoppingPlan craftFirst(String key, Map<String, Integer> inventory, Collection<String> nearbyStations) {
        List<Step> result = new ArrayList<>(steps);
        Set<String> wanted = new HashSet<>(Set.of(key));
        for (int i = result.size() - 1; i > 0; i--) {
            Step step = result.get(i);
            if (!wanted.contains(step.key())) continue;
            wanted.addAll(step.uses().keySet());
        }
        for (int i = 1; i < result.size(); i++) {
            if (!wanted.contains(result.get(i).key())) continue;
            for (int to = 0; to < i; to++) {
                List<Step> moved = new ArrayList<>(result);
                moved.add(to, moved.remove(i));
                if (check(moved, delivers, inventory, nearbyStations).isPresent()) continue;
                result = moved;
                break;
            }
        }
        return new ShoppingPlan(merge(result, delivers, inventory, nearbyStations), delivers, problems);
    }

    /**
     * Collecting steps that could be done right now just as well (nothing used up, pickaxe there), the first step included.
     * Empty if the first step is not such a step: then what it makes is needed first.
     */
    public List<Step> readyToCollect(Map<String, Integer> inventory, Collection<String> nearbyStations) {
        List<Step> result = new ArrayList<>();
        if (steps.isEmpty() || !steps.get(0).collects()) return result;
        for (Step step : steps) {
            if (step.collects() && canStartWith(step, inventory, nearbyStations)) result.add(step);
        }
        return result;
    }

    /**
     * The same plan with this step first, see {@link #canStartWith}.
     *
     * @param count how much of it now, the rest stays where it was
     */
    public ShoppingPlan startingWith(Step step, int count) {
        List<Step> reordered = new ArrayList<>(steps);
        int index = reordered.indexOf(step);
        if (index < 0) return this;
        if (count >= step.count()) {
            reordered.remove(index);
            reordered.add(0, step);
        } else {
            reordered.set(index, step.withCount(step.count() - count));
            reordered.add(0, step.withCount(count));
        }
        return new ShoppingPlan(reordered, delivers, problems, tables);
    }

    /**
     * The plan also works out if the step with this work is done first: no reason to leave it unfinished.
     */
    public boolean canStartWith(Step active, Map<String, Integer> inventory, Collection<String> nearbyStations) {
        List<Step> reordered = new ArrayList<>(steps);
        for (Step step : steps) {
            if (!step.sameWork(active)) continue;
            reordered.remove(step);
            reordered.add(0, step);
            return check(reordered, delivers, inventory, nearbyStations).isEmpty();
        }
        return false;
    }

    /**
     * A table is needed again after a trip (ore, mobs, ...) and there is only a found one, which stays where it is.
     * Own ones are taken along ({@link #takeAlong}).
     *
     * @param own there is a placed table that is taken along
     */
    boolean needsTableForTrip(boolean own) {
        boolean away = false;
        for (Step step : steps) {
            if (step.isTrip()) {
                away = true;
            } else if (ShoppingPlanner.CRAFTING_TABLE.equals(step.station())) {
                if (step.places()) own = true;
                else if (away) return !own;
            }
        }
        return false;
    }

    /**
     * A trip comes before this station is used again, and it is used again: take it along now. The trip need not be the
     * first step: with coal close by before it the table was left behind (2026-11-29 16:32).
     */
    public boolean takeAlong(String station) {
        boolean trip = false;
        for (Step step : steps) {
            if (station.equals(step.station())) return trip;
            trip |= step.isTrip();
        }
        return false;
    }

    /**
     * What {@code step} must not take from the stock although its recipe would: the plan uses something else for it, and this is needed by another
     * step or for the goal (birch for the table, the oak is for the door).
     *
     * @param stock item id → count
     */
    public Set<String> keptFrom(Step step, Map<String, Integer> stock) {
        Set<String> kept = new HashSet<>(delivers.keySet());
        for (Step other : steps) if (!other.sameWork(step)) kept.addAll(other.uses().keySet());
        kept.removeAll(step.uses().keySet());
        kept.removeIf(item -> stock.getOrDefault(item, 0) <= 0);
        return kept;
    }

    /** This station is needed after the first step. */
    public boolean neededLater(String station) {
        return steps.stream().skip(1).anyMatch(step -> station.equals(step.station()));
    }

    /**
     * Combines steps that do the same work into the earliest one (one trip for all the iron), wherever the plan still
     * works out afterwards.
     */
    static List<Step> merge(List<Step> steps, Map<String, Integer> delivers, Map<String, Integer> inventory,
                            Collection<String> nearbyStations) {
        List<Step> result = new ArrayList<>(steps);
        for (int later = 1; later < result.size(); later++) {
            for (int earlier = 0; earlier < later; earlier++) {
                if (!result.get(earlier).sameWork(result.get(later))) continue;
                List<Step> merged = new ArrayList<>(result);
                merged.set(earlier, result.get(earlier).plus(result.get(later)));
                merged.remove(later);
                if (check(merged, delivers, inventory, nearbyStations).isPresent()) {
                    merged = collectBefore(merged, earlier, later, result.get(later).uses().keySet());
                }
                if (check(merged, delivers, inventory, nearbyStations).isEmpty()) {
                    result = merged;
                    later--;
                    break;
                }
            }
        }
        return result;
    }
}
