package adris.altoclef.botstate;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the active task path asks of sources and services (docs/task-architecture.md 2.3a): "while I run, behave
 * differently". Collected anew every tick, so a task that leaves the path takes its hints with it. Hints never touch
 * emergencies. If several tasks of the path give the same hint, the deepest one wins.
 */
public class TaskHints {

    private final Map<String, Object> given = new LinkedHashMap<>();
    private final Map<String, String> givenBy = new LinkedHashMap<>();
    private String current = "";

    /** The task whose hints follow (for the log). */
    void collectingFrom(String task) {
        current = task;
    }

    /** Don't eat, and don't flee for low health while not eating. */
    public void suppressEating() {
        put("suppressEating", true);
    }

    /** This task is fighting {@code target}: mob defense doesn't flee from a single enemy. */
    public void combatTarget(Object target) {
        put("combatTarget", target);
    }

    /** Only hit mobs within this range while fighting. */
    public void forceFieldRange(double range) {
        put("forceFieldRange", range);
    }

    /** Standing in a nether portal is on purpose. */
    public void enteringPortal() {
        put("enteringPortal", true);
    }

    public boolean isEatingSuppressed() {
        return given.containsKey("suppressEating");
    }

    public boolean hasCombatTarget() {
        return given.containsKey("combatTarget");
    }

    public double getForceFieldRange() {
        return (double) given.getOrDefault("forceFieldRange", Double.POSITIVE_INFINITY);
    }

    public boolean isEnteringPortal() {
        return given.containsKey("enteringPortal");
    }

    /** Hint → task that gave it, for the log. */
    public Map<String, String> toLog() {
        return Map.copyOf(givenBy);
    }

    private void put(String hint, Object value) {
        given.put(hint, value);
        givenBy.put(hint, current);
    }
}
