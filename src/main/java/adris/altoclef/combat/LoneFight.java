package adris.altoclef.combat;

/**
 * A single slow melee mob (zombie) is no reason to run, even without a sword or armor: that only costs time, and it
 * keeps the bot away from where it wants to go. Pure, unit tested.
 */
public final class LoneFight {

    /** General limit from which mob defense flees from anything. */
    public static final float FLEE_HEALTH = 10;

    private LoneFight() {
    }

    /**
     * @param hostiles    all hostile mobs that matter right now
     * @param easy        how many of them are slow melee mobs: grown up zombies and the like
     * @param fighting    already fighting it: go on until {@link #FLEE_HEALTH}, else it flips at the edge
     * @param startHealth from this health on a fight is started; above 20: never
     */
    public static boolean fight(int hostiles, int easy, float health, boolean fighting, float startHealth) {
        if (hostiles != 1 || easy != 1 || startHealth > 20) return false;
        return fighting ? health > FLEE_HEALTH : health >= startHealth;
    }
}
