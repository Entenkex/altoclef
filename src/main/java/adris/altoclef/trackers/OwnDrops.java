package adris.altoclef.trackers;

import java.util.ArrayList;
import java.util.List;

/**
 * What the bot has thrown away itself, so that it doesn't pick it up again right away. Does not depend on Minecraft.
 *
 * @param <I> item
 */
public final class OwnDrops<I> {

    public static final long TICKS = 1200;
    static final double RANGE = 6;

    private record Thrown<I>(I item, double x, double y, double z, long at) {
    }

    private final List<Thrown<I>> thrown = new ArrayList<>();

    public void add(I item, double x, double y, double z, long now) {
        thrown.removeIf(old -> now < old.at() || now - old.at() > TICKS);
        thrown.add(new Thrown<>(item, x, y, z, now));
    }

    public boolean contains(I item, double x, double y, double z, long now) {
        for (Thrown<I> old : thrown) {
            if (now < old.at() || now - old.at() > TICKS || !old.item().equals(item)) continue;
            double dx = x - old.x(), dz = z - old.z();
            // Falls, also from a cliff.
            if (dx * dx + dz * dz <= RANGE * RANGE && y <= old.y() + RANGE) return true;
        }
        return false;
    }
}
