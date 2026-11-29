package adris.altoclef.botstate;

import java.util.EnumMap;
import java.util.Map;

/**
 * One owner for the use key (right mouse button): eating and shielding both hold it, and taking it away restarts a
 * 32 tick meal from zero (2026-11-29: 143 of 215 ticks eating, 62 shielding, no meal finished, shot by a skeleton).
 * Everyone asks every tick; pure, time in ticks and health are passed in.
 * <ul>
 *   <li>A needed meal runs to its end (filling up beyond that gives way at once). The shield only interrupts it if it is urgent (creeper), if the meal cost too much
 *   health already, or if it takes far too long.</li>
 *   <li>A shield that somebody keeps from eating yields after a while, so a mob that shoots all the time can't stop
 *   the bot from ever eating; the next meal is protected again.</li>
 * </ul>
 */
public class UseKeyArbiter {

    public enum User {EAT, SHIELD}

    /** Longer than any meal (32 ticks, dried kelp less) plus some delay to start it. */
    public static final long MEAL_MAX_TICKS = 50;
    /** Health lost since the meal began that makes blocking better than going on. */
    static final float MEAL_MAX_DAMAGE = 5;
    /** A shield with a hungry bot behind it yields after this. */
    static final long SHIELD_MAX_TICKS = 40;
    /** Against flicker: once raised, the shield stays up this long (see {@link #heldTicks}). */
    public static final long SHIELD_MIN_TICKS = 10;
    /** An owner or wish that was not renewed for this long is gone. */
    static final long STALE_TICKS = 3;

    private final Map<User, Long> lastAsked = new EnumMap<>(User.class);
    private User owner;
    private long since;
    private float mealHealth;
    private boolean mealFinished;
    /** Whether the last wish to eat was for a needed meal. */
    private boolean mealWanted;
    private User reservedFor;

    /**
     * @param urgent shield: may interrupt a meal (creeper); eating: the bot needs this meal, it is not just filling up
     * @return whether {@code user} may hold the key this tick
     */
    public boolean acquire(User user, boolean urgent, long now, float health) {
        expire(now);
        lastAsked.put(user, now);
        if (user == User.EAT) mealWanted = urgent;
        if (owner == null) {
            if (reservedFor != null && reservedFor != user && !urgent && askedRecently(reservedFor, now)) return false;
            return take(user, now, health);
        }
        if (owner == user) {
            if (user == User.SHIELD && !urgent && now - since >= SHIELD_MAX_TICKS && mealWanted && askedRecently(User.EAT, now)) {
                owner = null;
                reservedFor = User.EAT;
                return false;
            }
            if (user == User.EAT && mealFinished) return take(user, now, health); // next meal
            return true;
        }
        if (owner == User.EAT && (urgent || mealFinished || !mealWanted || now - since >= MEAL_MAX_TICKS
                || mealHealth - health >= MEAL_MAX_DAMAGE)) {
            return take(user, now, health);
        }
        return false;
    }

    /** The bot ate something: from now on the shield may take the key, otherwise the next meal begins. */
    public void mealFinished() {
        if (owner == User.EAT) mealFinished = true;
    }

    public void release(User user) {
        if (owner == user) owner = null;
    }

    public boolean isOwner(User user) {
        return owner == user;
    }

    /** How long {@code user} has held the key; 0 if it doesn't. */
    public long heldTicks(User user, long now) {
        return owner == user ? now - since : 0;
    }

    public User owner() {
        return owner;
    }

    public void reset() {
        owner = null;
        reservedFor = null;
        lastAsked.clear();
    }

    private boolean take(User user, long now, float health) {
        owner = user;
        since = now;
        mealHealth = health;
        mealFinished = false;
        reservedFor = null;
        return true;
    }

    private void expire(long now) {
        if (owner != null && !askedRecently(owner, now)) owner = null;
        if (reservedFor != null && !askedRecently(reservedFor, now)) reservedFor = null;
    }

    private boolean askedRecently(User user, long now) {
        Long asked = lastAsked.get(user);
        return asked != null && now - asked <= STALE_TICKS;
    }
}
