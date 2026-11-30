package adris.altoclef.planning;

import adris.altoclef.planning.ResourceInfo.Kind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Remembers which way was chosen for what while a plan is made anew again and again: changed only if another one is clearly better, and
 * only where it makes sense. Does not depend on Minecraft.
 */
public final class WayChoices {

    /** Another way costs at most this much of the chosen one ... */
    static final double MAX_RATIO = 0.7;
    /** ... and so many ticks less. */
    static final double MIN_GAIN = 100;
    /** In the middle of a step: searched at least so long. */
    static final long DWELL_TICKS = 200;
    /** A way that failed isn't tried again for so long. */
    static final long BLOCKED_TICKS = 6000;

    /** @param from null if it is the first choice */
    public record Change(String name, Kind from, Offer to, List<Offer> offers) {
    }

    private record Chosen(Kind kind, long since) {
    }

    private record Way(String name, Kind kind) {
    }

    private final Map<String, Chosen> chosen = new HashMap<>();
    private final Map<Way, Long> blockedUntil = new HashMap<>();
    private final List<Change> changes = new ArrayList<>();
    private long now;
    private boolean between = true;

    /**
     * Before every plan.
     *
     * @param between no step is in the middle of something
     */
    public void update(long now, boolean between) {
        this.now = now;
        this.between = between;
    }

    /** This way failed. */
    public void block(String name, Kind kind) {
        blockedUntil.put(new Way(name, kind), now + BLOCKED_TICKS);
    }

    boolean isBlocked(ResourceInfo way) {
        return blockedUntil.getOrDefault(new Way(way.name(), way.kind()), Long.MIN_VALUE) > now;
    }

    /** @param offers the cheapest first */
    Offer choose(String name, List<Offer> offers) {
        Offer best = offers.get(0);
        Chosen before = chosen.get(name);
        Optional<Offer> current = before == null ? Optional.empty()
                : offers.stream().filter(offer -> offer.way().kind() == before.kind() && offer.isPossible()).findFirst();
        if (current.isPresent() && (best == current.get() || !change(current.get(), best, before))) return current.get();
        if (!best.isPossible()) return best;
        chosen.put(name, new Chosen(best.way().kind(), now));
        changes.add(new Change(name, before == null ? null : before.kind(), best, offers));
        return best;
    }

    private boolean change(Offer current, Offer best, Chosen before) {
        if (best.cost() > current.cost() * MAX_RATIO || best.cost() > current.cost() - MIN_GAIN) return false;
        // While searching: something else turned up, or what was known is gone.
        return between || !current.known() && now - before.since() >= DWELL_TICKS;
    }

    /** What changed since the last call, for the log. */
    public List<Change> changes() {
        List<Change> result = List.copyOf(changes);
        changes.clear();
        return result;
    }
}
