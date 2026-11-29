package adris.altoclef.tasksystem.scheduler;

import java.util.Objects;

/**
 * Net for a source that keeps control but runs nothing (its task is finished and it keeps proposing it; 2026-11-29:
 * 3 minutes in a nether portal with a finished shimmy). After {@code limitTicks} without a task it is muted for
 * {@code muteTicks}, so the others get their turn. Never for emergencies. Pure.
 */
public class IdleWatch<K> {

    private final long limitTicks;
    private final long muteTicks;
    private K idle;
    private long idleSince;
    private K muted;
    private long mutedUntil;

    public IdleWatch(long limitTicks, long muteTicks) {
        this.limitTicks = limitTicks;
        this.muteTicks = muteTicks;
    }

    public boolean isMuted(K source, long now) {
        return Objects.equals(source, muted) && now < mutedUntil;
    }

    /**
     * After a source ran.
     *
     * @return true if it was just muted
     */
    public boolean ran(K source, Tier tier, boolean ranATask, long now) {
        if (source == null || ranATask || tier != Tier.SURVIVAL) {
            idle = null;
            return false;
        }
        if (!source.equals(idle)) {
            idle = source;
            idleSince = now;
            return false;
        }
        if (now - idleSince < limitTicks) return false;
        idle = null;
        muted = source;
        mutedUntil = now + muteTicks;
        return true;
    }

    public void reset() {
        idle = null;
        muted = null;
    }
}
