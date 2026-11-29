package adris.altoclef.combat;

import java.util.function.LongSupplier;

/**
 * Net for fights that never end (spawners, trial chambers): counts how long mob defense was in control around one
 * place. Too long → {@link State#LEAVE}, afterwards {@link State#AVOID} (don't chase there) for a while. Pure.
 */
public class DefenseStall {

    public enum State {NORMAL, LEAVE, AVOID}

    private final LongSupplier stallTicks;
    private final double radius;
    private final long quietTicks;
    private final long maxLeaveTicks;
    private final long avoidTicks;

    private State state = State.NORMAL;
    private boolean hasAnchor;
    private double anchorX, anchorZ;
    private long fought;
    private long lastFight;
    private long since;

    /**
     * @param stallTicks this long in control around one place is too long; 0 = off
     * @param quietTicks without a fight for this long it starts over
     */
    public DefenseStall(LongSupplier stallTicks, double radius, long quietTicks, long maxLeaveTicks, long avoidTicks) {
        this.stallTicks = stallTicks;
        this.radius = radius;
        this.quietTicks = quietTicks;
        this.maxLeaveTicks = maxLeaveTicks;
        this.avoidTicks = avoidTicks;
    }

    /** Called every tick with whether mob defense controls the player. */
    public State update(double x, double z, boolean inControl, long now) {
        long limit = stallTicks.getAsLong();
        if (limit <= 0) return State.NORMAL;
        double distance = hasAnchor ? Math.hypot(x - anchorX, z - anchorZ) : Double.POSITIVE_INFINITY;
        switch (state) {
            case LEAVE -> {
                if (distance > leaveDistance() || now - since >= maxLeaveTicks) {
                    state = State.AVOID;
                    since = now;
                }
            }
            case AVOID -> {
                if (now - since >= avoidTicks) reset();
            }
            case NORMAL -> {
                if (distance > radius || now - lastFight > quietTicks) {
                    hasAnchor = false;
                    fought = 0;
                }
                if (!inControl) break;
                if (!hasAnchor) {
                    hasAnchor = true;
                    anchorX = x;
                    anchorZ = z;
                }
                lastFight = now;
                if (++fought >= limit) {
                    state = State.LEAVE;
                    since = now;
                }
            }
        }
        // Far from the place nothing is avoided.
        return state == State.AVOID && distance > leaveDistance() ? State.NORMAL : state;
    }

    public double leaveDistance() {
        return radius * 1.5;
    }

    public double anchorX() {
        return anchorX;
    }

    public double anchorZ() {
        return anchorZ;
    }

    public void reset() {
        state = State.NORMAL;
        hasAnchor = false;
        fought = 0;
    }
}
