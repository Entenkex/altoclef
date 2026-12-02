package adris.altoclef.planning;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Remembers what a {@link Finder} answered for a while, because asking takes about a millisecond each and the plan is made every few ticks.
 * Only a few old answers are renewed per plan. Does not depend on Minecraft.
 */
public final class FinderCache implements Finder {

    static final long MAX_AGE = 40;
    static final double MAX_MOVED = 8;

    private record Answer(Optional<Found> found, long at, double x, double y, double z) {
    }

    private final Finder finder;
    private final Map<ResourceInfo, Answer> answers = new HashMap<>();
    private long now;
    private double x, y, z;
    private int renewals;

    public FinderCache(Finder finder) {
        this.finder = finder;
    }

    /**
     * Before every plan.
     *
     * @param renewals so many old answers may be renewed; what was never asked is always asked
     */
    public void update(long now, double x, double y, double z, int renewals) {
        this.now = now;
        this.x = x;
        this.y = y;
        this.z = z;
        this.renewals = renewals;
    }

    @Override
    public Optional<Found> find(ResourceInfo way) {
        // Cheap, and gone the moment it is taken.
        if (way.kind().isLimited()) return finder.find(way);
        Answer answer = answers.get(way);
        if (answer != null && (!isOld(answer) || renewals-- <= 0)) return answer.found();
        answer = new Answer(finder.find(way), now, x, y, z);
        answers.put(way, answer);
        return answer.found();
    }

    private boolean isOld(Answer answer) {
        double dx = x - answer.x(), dy = y - answer.y(), dz = z - answer.z();
        return now - answer.at() >= MAX_AGE || dx * dx + dy * dy + dz * dz >= MAX_MOVED * MAX_MOVED;
    }
}
