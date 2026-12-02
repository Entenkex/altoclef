package adris.altoclef.planning;

import adris.altoclef.planning.ResourceInfo.Kind;
import adris.altoclef.planning.ResourceInfo.PickaxeTier;

import java.util.Map;
import java.util.Optional;

/**
 * Whether the pickaxes last for a plan. Does not depend on Minecraft.
 */
public final class ToolWear {

    /** Tunnels and detours, a guess. */
    static final double DETOURS = 1.5;
    /** More spare ones aren't taken along at once. */
    static final int MAX_SPARE = 4;
    /** With fewer uses than that left there is not enough for a stone pickaxe, a wooden one comes first. */
    private static final int NEARLY_NONE = 10;
    private static final Map<String, Integer> FULL = Map.of("minecraft:wooden_pickaxe", 59, "minecraft:golden_pickaxe", 32, "minecraft:stone_pickaxe", 131,
            "minecraft:iron_pickaxe", 250, "minecraft:diamond_pickaxe", 1561, "minecraft:netherite_pickaxe", 2031);

    public record Spare(String item, int count) {
    }

    private ToolWear() {
    }

    /**
     * @param uses item id → uses left, all of them together
     * @return what to make in addition, empty if the pickaxes last
     */
    public static Optional<Spare> spare(ShoppingPlan plan, Map<String, Integer> uses) {
        for (int tier = 4; tier > 0; tier--) {
            double needed = 0;
            int there = 0;
            for (ShoppingPlan.Step step : plan.steps()) {
                if (step.kind() == Kind.MINE && step.tier() >= tier) needed += step.count() * DETOURS;
                if (PickaxeTier.of(step.key()) >= tier) there += step.count() * FULL.get(step.key());
            }
            for (Map.Entry<String, Integer> entry : uses.entrySet()) {
                if (PickaxeTier.of(entry.getKey()) >= tier) there += entry.getValue();
            }
            String item = PickaxeTier.pickaxe(tier > 1 || there < NEARLY_NONE ? tier : 2);
            int full = FULL.get(item);
            double missing = Math.min(needed, MAX_SPARE * full) - there;
            if (missing > 0) return Optional.of(new Spare(item, (int) Math.ceil(missing / full)));
        }
        return Optional.empty();
    }
}
