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
 * @param problems things the planner could not resolve (empty: the plan is complete)
 */
public record ShoppingPlan(List<Step> steps, Map<String, Integer> delivers, List<String> problems) {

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

        boolean sameWork(Step other) {
            return kind == other.kind && name.equals(other.name) && java.util.Objects.equals(recipe, other.recipe)
                    && key.equals(other.key) && tier == other.tier && tools.equals(other.tools)
                    && java.util.Objects.equals(station, other.station) && java.util.Objects.equals(dimension, other.dimension);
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
