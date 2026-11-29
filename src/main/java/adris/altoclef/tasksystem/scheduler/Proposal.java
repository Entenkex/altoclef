package adris.altoclef.tasksystem.scheduler;

import java.util.Objects;

/**
 * What a task source wants this tick.
 * <ul>
 *   <li>{@code WANTS}: run me, with this priority.</li>
 *   <li>{@code RELEASED}: nothing to do right now, but my task may run on for a moment (see {@link #lingering()}).</li>
 *   <li>{@code NONE}: must not run now (not active, switched off, in the way of something else).</li>
 * </ul>
 *
 * @param reason short id for the log ("kill", "lava", ...)
 * @param linger a WANTS proposal whose task may go on for {@code lingerTicks} after the source says RELEASED
 */
public record Proposal(Kind kind, Priority priority, String reason, boolean linger) {

    public enum Kind {WANTS, RELEASED, NONE}

    public static final Proposal NONE = new Proposal(Kind.NONE, null, "", false);
    public static final Proposal RELEASED = new Proposal(Kind.RELEASED, null, "", false);

    public Proposal {
        if ((kind == Kind.WANTS) != (priority != null)) {
            throw new IllegalArgumentException("exactly WANTS proposals have a priority");
        }
    }

    public static Proposal of(Priority priority, String reason) {
        return new Proposal(Kind.WANTS, Objects.requireNonNull(priority), reason, false);
    }

    public static Proposal emergency(Emergency kind) {
        return of(Priority.emergency(kind), kind.name().toLowerCase(java.util.Locale.ROOT));
    }

    public static Proposal survival(double score, String reason) {
        return of(Priority.survival(score), reason);
    }

    /**
     * Against flip-flopping at a detection edge (a mob that is seen, unseen, seen ...): the source keeps control for a
     * moment after it released.
     */
    public Proposal lingering() {
        return new Proposal(kind, priority, reason, true);
    }

    public boolean isEmergency() {
        return wants() && priority.tier() == Tier.EMERGENCY;
    }

    public boolean wants() {
        return kind == Kind.WANTS;
    }

    @Override
    public String toString() {
        return wants() ? priority + " " + reason : kind == Kind.RELEASED ? "released" : "-";
    }
}
