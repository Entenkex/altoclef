package adris.altoclef.combat;

import adris.altoclef.combat.HuntPolicy.Action;
import adris.altoclef.combat.HuntPolicy.Decision;
import adris.altoclef.combat.HuntPolicy.Target;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HuntPolicyTest {

    private final HuntPolicy<String> policy = new HuntPolicy<>(2, 14, 8, 400);
    private long now;

    private static Target<String> calm(String id, double distance) {
        return new Target<>(id, distance, false, true);
    }

    private static Target<String> angry(String id, double distance) {
        return new Target<>(id, distance, true, true);
    }

    @SafeVarargs
    private Decision<String> decide(float health, Target<String>... targets) {
        return policy.decide(List.of(targets), health, now++);
    }

    private static void check(Decision<String> d, Action action, String target) {
        assertEquals(action, d.action());
        assertEquals(target, d.target());
    }

    @Test
    void staysWithOneTarget() {
        check(decide(20, calm("a", 10), calm("b", 12)), Action.FIGHT, "a");
        // b teleports closer: still a
        check(decide(20, calm("a", 10), calm("b", 2)), Action.FIGHT, "a");
        check(decide(20, angry("a", 3), calm("b", 2)), Action.FIGHT, "a");
        // a is dead
        check(decide(20, calm("b", 2)), Action.FIGHT, "b");
    }

    @Test
    void doesNotProvokeWhileOneIsAngry() {
        check(decide(20, calm("a", 5), angry("b", 20)), Action.FIGHT, "b");
        // The angry one can't be reached: don't start with a calm one instead.
        check(decide(20, calm("a", 5), new Target<>("b", 20, true, false)), Action.RETREAT, null);
    }

    @Test
    void anAngryOneReplacesACalmTarget() {
        check(decide(20, calm("a", 5), calm("b", 20)), Action.FIGHT, "a");
        check(decide(20, calm("a", 5), angry("b", 15)), Action.FIGHT, "b");
    }

    @Test
    void twoAngryAreFoughtThreeAreNot() {
        check(decide(20, angry("a", 3), angry("b", 6)), Action.FIGHT, "a");
        check(decide(20, angry("a", 6), angry("b", 3)), Action.FIGHT, "a");
        check(decide(20, angry("a", 3), angry("b", 6), angry("c", 6)), Action.RETREAT, null);
        // Two left with full health: go on.
        check(decide(20, angry("a", 3), angry("b", 6)), Action.FIGHT, "a");
    }

    @Test
    void angryOnesFarAwayDoNotCount() {
        check(decide(20, angry("a", 3), angry("b", 40), angry("c", 50)), Action.FIGHT, "a");
        check(decide(20, calm("a", 3), angry("b", 40)), Action.FIGHT, "a");
    }

    @Test
    void retreatsWithLowHealthUntilHealedOrQuiet() {
        check(decide(20, angry("a", 3)), Action.FIGHT, "a");
        check(decide(8, angry("a", 3)), Action.RETREAT, null);
        check(decide(10, angry("a", 3)), Action.RETREAT, null); // not yet
        check(decide(14, angry("a", 3)), Action.FIGHT, "a");
        check(decide(8, angry("a", 3)), Action.RETREAT, null);
        check(decide(8, calm("a", 3)), Action.RECOVER, null);
    }

    @Test
    void startsNoFightWithLowHealth() {
        check(decide(13, calm("a", 3)), Action.RECOVER, null);
        check(decide(14, calm("a", 3)), Action.FIGHT, "a");
        // ... but finishes one
        check(decide(12, angry("a", 3)), Action.FIGHT, "a");
    }

    @Test
    void doesNotRecoverForever() {
        check(decide(10, calm("a", 3)), Action.RECOVER, null);
        now = 400;
        check(decide(10, calm("a", 3)), Action.FIGHT, "a");
        check(decide(10, calm("a", 3)), Action.FIGHT, "a");
        // Nearly dead: waits, whatever it takes.
        HuntPolicy<String> other = new HuntPolicy<>(2, 14, 8, 400);
        for (long t = 0; t < 2000; t += 100) assertEquals(Action.RECOVER, other.decide(List.of(calm("a", 3)), 6, t).action());
    }

    @Test
    void unreachableCalmOnesAreSkipped() {
        check(decide(20, new Target<>("a", 3, false, false), calm("b", 9)), Action.FIGHT, "b");
        check(decide(20, new Target<>("a", 3, false, false)), Action.SEARCH, null);
        check(decide(20), Action.SEARCH, null);
    }

    @Test
    void reportsHowManyAreAngry() {
        assertEquals(2, decide(20, angry("a", 3), angry("b", 6), calm("c", 2)).angry());
    }
}
