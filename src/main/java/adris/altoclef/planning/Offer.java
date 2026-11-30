package adris.altoclef.planning;

/**
 * One way to get something, with what it costs (docs/procurement.md 2.1).
 *
 * @param way    how
 * @param recipe recipe id for CRAFT / SMELT, otherwise null
 * @param count  how many items
 * @param cost   ticks, with everything it needs in turn; infinite if it can't be done
 * @param known  somewhere known (or a recipe); otherwise the cost contains a guess for searching
 */
public record Offer(ResourceInfo way, String recipe, int count, double cost, boolean known) {
    public boolean isPossible() {
        return !Double.isInfinite(cost);
    }

    /** For log and chat. */
    public String describe() {
        String costs = isPossible() ? String.valueOf(Math.round(cost)) : "not possible";
        String from = recipe == null ? "" : " " + (recipe.startsWith("minecraft:") ? recipe.substring("minecraft:".length()) : recipe);
        return way.kind().name().toLowerCase(java.util.Locale.ROOT) + from + " " + costs + (known || !isPossible() ? "" : " (search)");
    }
}
