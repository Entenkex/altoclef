package adris.altoclef.util;

import adris.altoclef.AltoClef;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.Vec3d;

import java.util.Optional;

/** What lies around of some targets, for {@link DropOrMine}: the same for mining, hunting and harvesting. */
public final class WantedDrops {

    private final ItemTarget[] targets;

    public WantedDrops(ItemTarget... targets) {
        this.targets = targets;
    }

    /** Distance to the closest one, infinite if there is none. */
    public double distance(AltoClef mod, Vec3d pos) {
        Optional<ItemEntity> closest = mod.getEntityTracker().getClosestItemDrop(pos, targets);
        return closest.map(drop -> Math.sqrt(drop.squaredDistanceTo(pos))).orElse(Double.POSITIVE_INFINITY);
    }

    /** Matching, reachable items lying within {@link DropOrMine#ENOUGH_ON_GROUND_RANGE}. */
    public int nearby(AltoClef mod, Vec3d pos) {
        double rangeSq = DropOrMine.ENOUGH_ON_GROUND_RANGE * DropOrMine.ENOUGH_ON_GROUND_RANGE;
        int count = 0;
        for (ItemEntity drop : mod.getEntityTracker().getDroppedItems()) {
            if (!matches(drop) || !mod.getEntityTracker().isEntityReachable(drop)) continue;
            if (drop.squaredDistanceTo(pos) > rangeSq) continue;
            count += drop.getStack().getCount();
        }
        return count;
    }

    public boolean matches(ItemEntity drop) {
        for (ItemTarget target : targets) {
            if (target.matches(drop.getStack().getItem())) return true;
        }
        return false;
    }

    public int stillNeeded(AltoClef mod) {
        int needed = 0;
        for (ItemTarget target : targets) {
            needed += Math.max(0, target.getTargetCount() - mod.getItemStorage().getItemCount(target));
        }
        return needed;
    }
}
