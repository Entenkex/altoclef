package adris.altoclef.combat;

import java.util.List;

/**
 * Who to fight when hunting mobs that only fight back when provoked and then are dangerous together (endermen):
 * one at a time, at most {@code maxAngry} angry ones, no new fight with low health. Pure, unit tested.
 */
public class HuntPolicy<K> {

    /**
     * @param reachable a path to it did not fail lately
     */
    public record Target<K>(K id, double distance, boolean angry, boolean reachable) {
    }

    public enum Action {
        /** Hit {@link Decision#target}. */
        FIGHT,
        /** Too many angry ones or too little health: get away. */
        RETREAT,
        /** Nobody is angry, health too low to start: wait and eat. */
        RECOVER,
        /** Nobody to fight. */
        SEARCH
    }

    public record Decision<K>(Action action, K target, int angry) {
    }

    /** Angry ones further away than this don't count (they lost us). */
    static final double ANGRY_RANGE = 32;

    private final int maxAngry;
    private final float startHealth;
    private final float retreatHealth;
    private final long maxRecoverTicks;

    private K lock;
    private boolean retreating;
    private long recoverSince = -1;
    /** Recovering took too long (no food): hunt on until the health is fine again or somebody is angry. */
    private boolean recoverGivenUp;

    public HuntPolicy(int maxAngry, float startHealth, float retreatHealth, long maxRecoverTicks) {
        this.maxAngry = maxAngry;
        this.startHealth = startHealth;
        this.retreatHealth = retreatHealth;
        this.maxRecoverTicks = maxRecoverTicks;
    }

    public Decision<K> decide(List<Target<K>> targets, float health, long now) {
        int angry = 0;
        Target<K> closestAngry = null;
        Target<K> closestCalm = null;
        Target<K> locked = null;
        for (Target<K> t : targets) {
            boolean counts = t.angry() && t.distance() <= ANGRY_RANGE;
            if (counts) angry++;
            if (!t.reachable()) continue;
            if (t.id().equals(lock)) locked = t;
            if (counts && (closestAngry == null || t.distance() < closestAngry.distance())) closestAngry = t;
            if (!t.angry() && (closestCalm == null || t.distance() < closestCalm.distance())) closestCalm = t;
        }
        if (health >= startHealth) recoverGivenUp = false;

        // Away, until it is quiet enough again (not the same threshold, else it flips at the edge).
        if (retreating && (angry == 0 || (angry <= maxAngry && health >= startHealth))) retreating = false;
        if (!retreating && angry > 0 && (angry > maxAngry || health <= retreatHealth)) retreating = true;
        if (retreating) {
            lock = null;
            recoverSince = -1;
            return new Decision<>(Action.RETREAT, null, angry);
        }

        if (angry > 0) {
            recoverSince = -1;
            // Never provoke another one while one is angry; stay with the angry one we are fighting.
            boolean keep = locked != null && locked.angry() && locked.distance() <= ANGRY_RANGE;
            if (keep) return new Decision<>(Action.FIGHT, lock, angry);
            lock = closestAngry == null ? null : closestAngry.id();
            return lock == null ? new Decision<>(Action.RETREAT, null, angry) : new Decision<>(Action.FIGHT, lock, angry);
        }

        if (health < startHealth && !recoverGivenUp) {
            lock = null;
            if (recoverSince < 0) recoverSince = now;
            if (now - recoverSince < maxRecoverTicks || health <= retreatHealth) return new Decision<>(Action.RECOVER, null, 0);
            recoverGivenUp = true;
        }
        recoverSince = -1;

        if (locked == null) lock = closestCalm == null ? null : closestCalm.id();
        return lock == null ? new Decision<>(Action.SEARCH, null, 0) : new Decision<>(Action.FIGHT, lock, 0);
    }
}
