package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.L2_Processes.container.DoStuffInContainerTask;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.trackers.storage.ContainerType;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.Comparator;
import java.util.Optional;
import java.util.Set;

/** Chests and the like the bot may take from (docs/procurement.md): whose they are is a matter of protected areas. */
public final class Containers {

    /** Not the furnaces: what is in there is being smelted. */
    private static final Set<ContainerType> TYPES = Set.of(ContainerType.CHEST, ContainerType.SHULKER, ContainerType.MISC);
    private static final Block[] LOOKED_INTO = {Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL};

    private Containers() {
    }

    /** The nearest one that is known to contain any of these. */
    public static Optional<ContainerCache> nearestWith(AltoClef mod, Item... items) {
        return mod.getItemStorage().getContainersWithItem(items).stream()
                .filter(container -> container.getDimension() == WorldHelper.getCurrentDimension() && TYPES.contains(container.getContainerType()))
                .filter(container -> mayOpen(mod, container.getBlockPos()))
                .min(Comparator.comparingDouble(container -> cost(mod, container.getBlockPos())));
    }

    /** The nearest one nobody has looked into yet. */
    public static Optional<BlockPos> nearestUnknown(AltoClef mod, double maxCost, Set<BlockPos> not) {
        return mod.getBlockScanner().getNearestBlock(mod.getPlayer().getPos(),
                pos -> !not.contains(pos) && cost(mod, pos) <= maxCost && mayOpen(mod, pos) && !isKnown(mod, pos), LOOKED_INTO);
    }

    /** Also if it is the other half of a double chest. */
    private static boolean isKnown(AltoClef mod, BlockPos pos) {
        if (mod.getItemStorage().getContainerAtPosition(pos).isPresent()) return true;
        Block block = mod.getWorld().getBlockState(pos).getBlock();
        if (block == Blocks.BARREL) return false;
        for (Direction side : Direction.Type.HORIZONTAL) {
            BlockPos other = pos.offset(side);
            if (mod.getWorld().getBlockState(other).getBlock() == block && mod.getItemStorage().getContainerAtPosition(other).isPresent()) return true;
        }
        return false;
    }

    private static boolean mayOpen(AltoClef mod, BlockPos pos) {
        return !mod.getModSettings().isPositionExplicitlyProtected(pos) && WorldHelper.canReach(pos)
                // A chest with a block on it doesn't open.
                && !(WorldHelper.isChest(pos) && mod.getWorld().getBlockState(pos.up()).isSolidBlock(mod.getWorld(), pos.up()));
    }

    public static double cost(AltoClef mod, BlockPos pos) {
        return DoStuffInContainerTask.walkCost(mod.getPlayer().getPos(), WorldHelper.toVec3d(pos));
    }
}
