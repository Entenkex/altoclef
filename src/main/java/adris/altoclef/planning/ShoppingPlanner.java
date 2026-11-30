package adris.altoclef.planning;

import adris.altoclef.planning.ResourceInfo.Kind;
import adris.altoclef.planning.ResourceInfo.PickaxeTier;
import adris.altoclef.planning.ShoppingPlan.Step;
import adris.altoclef.recipes.Ingredient;
import adris.altoclef.recipes.IngredientResolver;
import adris.altoclef.recipes.ItemAmount;
import adris.altoclef.recipes.ItemIds;
import adris.altoclef.recipes.Recipe;
import adris.altoclef.recipes.RecipeRegistry;
import adris.altoclef.recipes.RecipeShape;
import adris.altoclef.recipes.Station;
import adris.altoclef.recipes.VariantFamily;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Works out everything that is needed for some goals: raw materials, intermediate items, pickaxes, stations and fuel,
 * minus the inventory. Does not depend on Minecraft. See docs/shopping-list.md.
 * <p>
 * Greedy: one recipe per item (the one {@link RecipeRegistry#choose} prefers), no search over combinations.
 */
public final class ShoppingPlanner {

    static final String CRAFTING_TABLE = "minecraft:crafting_table";
    private static final String FURNACE = "minecraft:furnace";

    /**
     * @param items any of these
     * @param name  catalogue name that collects them, or null (single item: looked up)
     */
    public record Goal(String name, Set<String> items, int count) {
    }

    private final Map<String, ResourceInfo> byName = new LinkedHashMap<>();
    private final Map<String, ResourceInfo> byItem = new HashMap<>();
    private final RecipeRegistry registry;
    private final IngredientResolver resolver;
    private final Map<String, Double> fuels;
    private final String collectedFuel;
    private final Map<String, Optional<VariantFamily>> families = new HashMap<>();

    /**
     * @param catalogue     entry name → info; an alias maps to the info of the original
     * @param fuels         item id → how many items it smelts
     * @param collectedFuel which of them is collected when there is not enough
     */
    public ShoppingPlanner(Map<String, ResourceInfo> catalogue, RecipeRegistry registry, IngredientResolver resolver,
                           Map<String, Double> fuels, String collectedFuel) {
        byName.putAll(catalogue);
        for (ResourceInfo info : catalogue.values()) {
            if (info.items().size() == 1) byItem.putIfAbsent(info.items().iterator().next(), info);
        }
        this.registry = registry;
        this.resolver = resolver;
        this.fuels = new TreeMap<>(fuels);
        this.collectedFuel = collectedFuel;
    }

    /**
     * @param inventory      item id → count
     * @param nearbyStations item ids of crafting tables, furnaces, ... that are already placed and close enough
     */
    public ShoppingPlan plan(List<Goal> goals, Map<String, Integer> inventory, Collection<String> nearbyStations) {
        return plan(goals, inventory, nearbyStations, Set.of(), false);
    }

    /**
     * @param ownStations those of the nearby stations that are taken along on trips
     * @param keepTables  make a table to take along on trips even if wood is needed only for that. For a plan that is being
     *                   carried out: the wood for the rest is there first, the table must not drop out then.
     */
    public ShoppingPlan plan(List<Goal> goals, Map<String, Integer> inventory, Collection<String> nearbyStations,
                             Collection<String> ownStations, boolean keepTables) {
        ShoppingPlan plan = planOnce(goals, inventory, nearbyStations);
        if (!plan.isComplete() || !plan.needsTableForTrip(ownStations.contains(CRAFTING_TABLE))) return plan;
        // Make a table for crafting in the cave, but don't go for wood only because of that.
        int tables = 1;
        List<Goal> withTables = new ArrayList<>(goals);
        withTables.add(new Goal(byItem.containsKey(CRAFTING_TABLE) ? byItem.get(CRAFTING_TABLE).name() : null,
                Set.of(CRAFTING_TABLE), tables));
        ShoppingPlan equipped = planOnce(withTables, inventory, nearbyStations);
        if (!equipped.isComplete() || !keepTables && !plan.raw().keySet().containsAll(equipped.raw().keySet())) return plan;
        ShoppingPlan early = equipped.craftFirst(CRAFTING_TABLE, inventory, nearbyStations);
        // Not a goal: it is used on the way.
        Map<String, Integer> delivers = new TreeMap<>(early.delivers());
        delivers.computeIfPresent(CRAFTING_TABLE, (key, count) -> count > tables ? Integer.valueOf(count - tables) : null);
        return new ShoppingPlan(early.steps(), delivers, early.problems(), tables);
    }

    private ShoppingPlan planOnce(List<Goal> goals, Map<String, Integer> inventory, Collection<String> nearbyStations) {
        Run run = new Run(inventory, nearbyStations);
        Map<String, Integer> delivers = new TreeMap<>();
        // First what is already there, so that making one goal doesn't use up another one.
        int[] missing = new int[goals.size()];
        for (int i = 0; i < missing.length; i++) {
            missing[i] = run.take(goals.get(i).items(), goals.get(i).count(), true, delivers);
        }
        for (int i = 0; i < missing.length; i++) {
            if (missing[i] == 0) continue;
            Goal goal = goals.get(i);
            ResourceInfo info = goal.name() != null ? byName.get(goal.name())
                    : goal.items().size() == 1 ? byItem.get(goal.items().iterator().next()) : null;
            String label = goal.name() != null ? goal.name() : String.join("|", goal.items());
            run.need(goal.items(), missing[i], info != null ? info : unknown(label, goal.items()), true, delivers);
        }
        List<Step> steps = ShoppingPlan.merge(run.steps, delivers, inventory, nearbyStations);
        List<String> problems = new ArrayList<>(run.problems);
        ShoppingPlan.check(steps, delivers, inventory, nearbyStations).ifPresent(p -> problems.add("plan does not work out: " + p));
        return new ShoppingPlan(steps, delivers, problems);
    }

    private static ResourceInfo unknown(String label, Set<String> items) {
        return new ResourceInfo(label, items, Kind.UNKNOWN, 0, null, Map.of(), List.of(), null);
    }

    private Optional<ResourceInfo> resolve(Ingredient ingredient, Optional<VariantFamily> family) {
        boolean material = family.map(f -> f.materials().equals(ingredient.items())).orElse(false);
        return (material ? resolver.anyOf(ingredient.items()) : resolver.resolve(ingredient)).map(r -> r.isCatalogue() ? byName.get(r.catalogueName()) : byItem.get(r.item()));
    }

    // ------------------------------------------------------------------ recipes

    /**
     * The recipes for an entry. An entry for several items ("any bed") gets one recipe with the ingredients of all
     * variants united per slot (any wool). Where all have to be the same ({@link #family}), see {@link Run#material}.
     */
    private List<Recipe> recipes(ResourceInfo info, Station station) {
        if (info.items().size() > 1) {
            List<Recipe> variants = VariantFamily.sameLayout(registry, info.items(), station);
            return variants.isEmpty() ? List.of() : List.of(unite(info, variants));
        }
        List<Recipe> all = new ArrayList<>(registry.byOutput(info.key(), station));
        all.removeIf(r -> r.shape().ingredients().stream().anyMatch(i -> i.matches(info.key())));
        return all;
    }

    /** Empty if it doesn't matter which material: only one per craft, or the same for all variants. */
    private Optional<VariantFamily> family(ResourceInfo info, Station station) {
        if (info.items().size() < 2 || station != Station.CRAFTING) return Optional.empty();
        return families.computeIfAbsent(info.name(), name -> VariantFamily.of(registry, info.items()))
                .filter(family -> family.materialPerCraft() > 1);
    }

    private static Recipe unite(ResourceInfo info, List<Recipe> variants) {
        Recipe first = variants.get(0);
        RecipeShape shape;
        if (first.shape() instanceof RecipeShape.Shaped shaped) {
            shape = new RecipeShape.Shaped(shaped.width(), shaped.height(),
                    uniteSlots(variants, r -> ((RecipeShape.Shaped) r.shape()).cells()));
        } else if (first.shape() instanceof RecipeShape.Cooking cooking) {
            shape = new RecipeShape.Cooking(uniteSlots(variants, r -> r.shape().ingredients()).get(0), cooking.cookTicks());
        } else {
            shape = new RecipeShape.Shapeless(uniteSlots(variants, r -> r.shape().ingredients()));
        }
        return new Recipe("any:" + info.name(), first.station(), shape,
                new ItemAmount(first.output().item(), first.output().count()), first.source());
    }

    private static List<Ingredient> uniteSlots(List<Recipe> variants, Function<Recipe, List<Ingredient>> slots) {
        List<Ingredient> result = new ArrayList<>();
        for (int i = 0; i < slots.apply(variants.get(0)).size(); i++) {
            Set<String> items = new TreeSet<>();
            for (Recipe variant : variants) items.addAll(slots.apply(variant).get(i).items());
            result.add(items.isEmpty() ? Ingredient.EMPTY : new Ingredient(items, ""));
        }
        return result;
    }

    // ------------------------------------------------------------------ one planning run

    private final class Run {
        private final Map<String, Integer> stock = new TreeMap<>();
        /** Key → items it may turn out to be. */
        private final Map<String, Set<String>> keyItems = new HashMap<>();
        /** Tools that must not be used up as an ingredient. */
        private final Set<String> reserved = new HashSet<>();
        /** Must not be used at the moment: wood of another kind than the one for the door. */
        private Set<String> blocked = Set.of();
        private final Set<String> stations;
        private final List<Step> steps = new ArrayList<>();
        private final Set<String> problems = new java.util.LinkedHashSet<>();
        /** What is being made right now, to notice circles. */
        private final Deque<String> path = new ArrayDeque<>();
        private int tier;
        private double burnLeft;

        Run(Map<String, Integer> inventory, Collection<String> nearbyStations) {
            stations = new HashSet<>(nearbyStations);
            inventory.forEach((item, count) -> {
                if (count <= 0) return;
                add(ItemIds.normalize(item), Set.of(ItemIds.normalize(item)), count);
            });
        }

        private void add(String key, Set<String> items, int count) {
            stock.merge(key, count, Integer::sum);
            keyItems.put(key, items);
            int pickaxe = PickaxeTier.of(key);
            if (pickaxe > tier) {
                tier = pickaxe;
                reserved.removeIf(tool -> PickaxeTier.of(tool) > 0);
                reserved.add(key);
            }
        }

        /**
         * Takes up to {@code count} from the stock, what there is most of first.
         *
         * @return how many are still missing
         */
        int take(Set<String> items, int count, boolean evenReserved, Map<String, Integer> uses) {
            List<String> keys = new ArrayList<>(stock.keySet());
            keys.removeIf(key -> blocked.contains(key) || !items.containsAll(keyItems.get(key)));
            keys.sort(Comparator.comparing((String key) -> -stock.get(key)).thenComparing(Comparator.naturalOrder()));
            for (String key : keys) {
                int available = stock.get(key) - (!evenReserved && reserved.contains(key) ? 1 : 0);
                int taken = Math.min(count, available);
                if (taken <= 0) continue;
                stock.merge(key, -taken, Integer::sum);
                uses.merge(key, taken, Integer::sum);
                count -= taken;
            }
            return count;
        }

        /** Takes {@code count} from the stock, makes what is missing. */
        void need(Set<String> items, int count, ResourceInfo info, boolean evenReserved, Map<String, Integer> uses) {
            int missing = take(items, count, evenReserved, uses);
            if (missing == 0) return;
            obtain(info, missing);
            // Not through take(): the entry may collect something the ingredient doesn't list (then it is still ours).
            int direct = Math.min(missing, stock.getOrDefault(info.key(), 0));
            stock.merge(info.key(), -direct, Integer::sum);
            uses.merge(info.key(), direct, Integer::sum);
        }

        /** Adds the steps that bring at least {@code count} more into the stock. */
        private void obtain(ResourceInfo info, int count) {
            if (path.contains(info.name())) {
                unknownStep(info, count, "needs itself: " + String.join(" <- ", path));
                return;
            }
            path.push(info.name());
            try {
                if (info.kind().fromRecipe()) make(info, count);
                else collect(info, count);
            } finally {
                path.pop();
            }
        }

        private void make(ResourceInfo info, int count) {
            Station station = info.kind() == Kind.SMELT ? Station.FURNACE : Station.CRAFTING;
            Optional<Recipe> chosen = choose(info, count, station);
            if (chosen.isEmpty()) {
                unknownStep(info, count, "no usable recipe");
                return;
            }
            Recipe recipe = chosen.get();
            int crafts = recipe.craftsFor(count);
            Optional<VariantFamily> family = family(info, station);
            Map<String, Integer> uses = new TreeMap<>();
            for (Map.Entry<Ingredient, Integer> input : recipe.inputsPerCraft().entrySet()) {
                Ingredient ingredient = input.getKey();
                ResourceInfo from = resolve(ingredient, family).orElseGet(() -> unknown(ingredient.toString(), ingredient.items()));
                if (family.isPresent() && family.get().materials().equals(ingredient.items())) material(family.get(), crafts, from, uses);
                else need(ingredient.items(), input.getValue() * crafts, from, false, uses);
            }
            String block = null;
            boolean places = false;
            if (station == Station.FURNACE) {
                fuel(crafts, uses);
                block = FURNACE;
            } else if (!recipe.fitsInventory()) {
                block = CRAFTING_TABLE;
            }
            if (block != null) places = station(block, uses);
            steps.add(new Step(info.kind(), info.name(), recipe.id(), info.key(), crafts * recipe.output().count(), uses, 0,
                    Set.of(), block, places, null));
            add(info.key(), info.items(), crafts * recipe.output().count());
        }

        /**
         * The same material within a craft: each variant as often as its material is there, the rest from the one there is
         * most of. Two white and one black wool are no bed. What is collected then ("any wool") counts as the right one; if
         * it isn't, the next plan sees that.
         */
        private void material(VariantFamily family, int crafts, ResourceInfo from, Map<String, Integer> uses) {
            int left = crafts;
            for (VariantFamily.Variant variant : family.byMaterial(stock)) {
                int now = Math.min(left, family.crafts(variant, stock));
                if (now > 0) material(family, variant, now, from, uses);
                left -= now;
            }
            if (left > 0) material(family, family.byMaterial(stock).get(0), left, from, uses);
        }

        private void material(VariantFamily family, VariantFamily.Variant variant, int crafts, ResourceInfo from,
                              Map<String, Integer> uses) {
            Set<String> before = blocked;
            blocked = new HashSet<>(before);
            for (VariantFamily.Variant other : family.variants()) {
                if (other == variant) continue;
                blocked.add(other.material());
                blocked.addAll(other.sources().keySet());
            }
            int count = crafts * family.materialPerCraft();
            // By its own name, else "planks" is made of whatever log comes first.
            ResourceInfo own = byItem.get(variant.material());
            int there = own == null ? 0 : Math.min(count, variant.material(stock));
            if (there > 0) need(Set.of(variant.material()), there, own, false, uses);
            if (count > there) need(family.materials(), count - there, from, false, uses);
            blocked = before;
        }

        private Optional<Recipe> choose(ResourceInfo info, int count, Station station) {
            List<Recipe> usable = new ArrayList<>(recipes(info, station));
            usable.removeIf(recipe -> recipe.inputsPerCraft().entrySet().stream().anyMatch(input -> {
                if (input.getKey().available(stock) >= input.getValue() * recipe.craftsFor(count)) return false;
                Optional<ResourceInfo> from = resolve(input.getKey(), family(info, station));
                return from.isEmpty() || path.contains(from.get().name());
            }));
            if (info.items().size() > 1) return usable.stream().findFirst();
            Set<String> ids = new HashSet<>();
            for (Recipe recipe : usable) ids.add(recipe.id());
            return registry.choose(info.key(), stock, r -> r.station() == station && ids.contains(r.id()));
        }

        private void collect(ResourceInfo info, int count) {
            if (info.kind() == Kind.UNKNOWN) {
                unknownStep(info, count, "the bot cannot collect it");
                return;
            }
            pickaxe(info.tier());
            Set<String> tools = new TreeSet<>();
            for (String tool : info.tools()) tool(tool, tools);
            Map<String, Integer> uses = new TreeMap<>();
            info.inputs().forEach((name, perItem) -> {
                ResourceInfo input = byName.getOrDefault(name, unknown(name, Set.of(name)));
                // Upgrading the only diamond pickaxe is fine, it is still there for the debris before.
                need(input.items(), perItem * count, input, info.kind() == Kind.SMITH, uses);
            });
            String block = null;
            boolean places = false;
            ResourceInfo stationInfo = info.station() == null ? null : byName.get(info.station());
            if (stationInfo != null) {
                block = stationInfo.key();
                places = station(block, uses);
            }
            steps.add(new Step(info.kind(), info.name(), null, info.key(), count, uses, info.tier(), tools, block, places,
                    info.dimension()));
            add(info.key(), info.items(), count);
        }

        private void unknownStep(ResourceInfo info, int count, String why) {
            problems.add(info.name() + ": " + why);
            steps.add(new Step(Kind.UNKNOWN, info.name(), null, info.key(), count, Collections.emptyMap(), 0, Set.of(), null,
                    false, null));
            add(info.key(), info.items(), count);
        }

        private void pickaxe(int needed) {
            if (tier >= needed) return;
            String item = PickaxeTier.pickaxe(needed);
            obtain(byItem.getOrDefault(item, unknown(item, Set.of(item))), 1);
        }

        private void tool(String name, Set<String> tools) {
            ResourceInfo info = byName.getOrDefault(name, unknown(name, Set.of(name)));
            if (stock.getOrDefault(info.key(), 0) <= 0) obtain(info, 1);
            reserved.add(info.key());
            tools.add(info.key());
        }

        /**
         * The station is placed once and stays: the block is used up, everything after uses the same one.
         *
         * @return true if the step that asks places it
         */
        private boolean station(String item, Map<String, Integer> uses) {
            if (stations.contains(item)) return false;
            need(Set.of(item), 1, byItem.getOrDefault(item, unknown(item, Set.of(item))), false, uses);
            // Making it may have placed one of these already (a furnace needs a table, never itself).
            return stations.add(item);
        }

        private void fuel(int smelts, Map<String, Integer> uses) {
            double missing = smelts - burnLeft;
            if (missing > 0) {
                for (Map.Entry<String, Double> fuel : fuels.entrySet()) {
                    int wanted = (int) Math.ceil(missing / fuel.getValue());
                    if (wanted <= 0) break;
                    int taken = wanted - take(Set.of(fuel.getKey()), wanted, false, uses);
                    missing -= taken * fuel.getValue();
                }
                if (missing > 0) {
                    ResourceInfo info = byItem.getOrDefault(collectedFuel, unknown(collectedFuel, Set.of(collectedFuel)));
                    double each = fuels.getOrDefault(collectedFuel, 8.0);
                    int wanted = (int) Math.ceil(missing / each);
                    need(Set.of(collectedFuel), wanted, info, false, uses);
                    missing -= wanted * each;
                }
            }
            burnLeft = -missing;
        }
    }
}
