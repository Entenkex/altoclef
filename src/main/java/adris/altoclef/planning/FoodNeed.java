package adris.altoclef.planning;

/**
 * Whether food is wanted and what it may cost (docs/procurement.md 2.5). Only about what is in the inventory, when to eat is not decided here.
 * Counted in hunger points. Does not depend on Minecraft.
 *
 * @param kind    why
 * @param missing points up to the wanted amount
 * @param least   points up to the minimum: if it can't wait, or all of it would cost too much
 * @param cook    there is something to cook and nothing ready
 * @param worth   ticks it may cost at most; 0: not wanted, infinite: before everything else
 */
public record FoodNeed(Kind kind, int missing, int least, boolean cook, double worth) {

    public enum Kind {
        NONE,
        /** There is enough, but only raw. */
        COOK,
        /** It has nearly run out. */
        REFILL,
        /** Hungry and nothing to eat. */
        URGENT
    }

    /**
     * From the settings.
     *
     * @param minimum with less food it has nearly run out, 0: never
     * @param wanted  how much there should be then
     * @param urgent  with this hunger and nothing to eat it can't wait
     * @param worth   ticks that food may cost if it can wait
     */
    public record Rules(int minimum, int wanted, int urgent, double worth) {
    }

    /**
     * @param hunger   0 to 20
     * @param ready    points in the inventory that need no cooking
     * @param edible   the same with raw food, as it is
     * @param cookable something could be cooked
     */
    public static FoodNeed of(int hunger, int ready, int edible, boolean cookable, Rules rules) {
        int minimum = rules.minimum();
        if (minimum <= 0) return new FoodNeed(Kind.NONE, 0, 0, false, 0);
        int missing = Math.max(0, Math.max(minimum, rules.wanted()) - edible);
        int least = Math.max(0, minimum - edible);
        boolean cook = cookable && ready == 0;
        if (edible == 0 && hunger <= rules.urgent()) return new FoodNeed(Kind.URGENT, missing, least, cook, Double.POSITIVE_INFINITY);
        Kind kind = least > 0 ? Kind.REFILL : cook ? Kind.COOK : Kind.NONE;
        return new FoodNeed(kind, missing, least, cook, kind == Kind.NONE ? 0 : rules.worth());
    }

    public boolean isUrgent() {
        return kind == Kind.URGENT;
    }

    /** What couldn't wait could wait again. */
    public boolean relieved() {
        return least == 0;
    }
}
