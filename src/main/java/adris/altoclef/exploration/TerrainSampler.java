package adris.altoclef.exploration;

import adris.altoclef.AltoClef;
import adris.altoclef.util.Dimension;
import net.minecraft.block.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

/**
 * Reads what the client knows about the terrain along a heading (only loaded chunks, nothing is requested) and turns
 * it into a {@link HeadingChooser.Sample}. Samples every {@link #STEP} blocks from {@link #STEP} to {@code length}.
 * <ul>
 *   <li>Overworld / End: the top block (motion-blocking heightmap, fluids included): water → wet, lava or void → blocked,
 *   a height jump of more than {@link #CLIFF} between two samples → blocked (cliff / ravine).</li>
 *   <li>Nether: no usable heightmap (ceiling). Looks for a floor near the previous floor height (start: the player):
 *   solid block with two free blocks above; none, or lava as floor → blocked.</li>
 * </ul>
 */
public final class TerrainSampler {

    static final int STEP = 8;
    static final int CLIFF = 10;
    private static final int NETHER_FLOOR_DOWN = 8;
    private static final int NETHER_FLOOR_UP = 4;

    private TerrainSampler() {
    }

    public static HeadingChooser.Sample sample(AltoClef mod, Dimension dimension, Vec3d from, double angle, double length,
                                               double visitedShare, double recentPenalty) {
        ClientWorld world = mod.getWorld();
        double dx = Math.cos(angle), dz = Math.sin(angle);
        int total = 0, known = 0, water = 0, blocked = 0;
        int previousY = (int) Math.floor(from.y);
        boolean hasPrevious = dimension == Dimension.NETHER;
        for (double d = STEP; d <= length; d += STEP) {
            total++;
            int x = (int) Math.floor(from.x + dx * d);
            int z = (int) Math.floor(from.z + dz * d);
            if (!mod.getChunkTracker().isChunkLoaded(new BlockPos(x, 0, z))) {
                hasPrevious = dimension == Dimension.NETHER && hasPrevious;
                continue;
            }
            known++;
            if (dimension == Dimension.NETHER) {
                int floor = netherFloor(world, x, z, previousY);
                if (floor == Integer.MIN_VALUE) {
                    blocked++;
                } else {
                    BlockState floorState = world.getBlockState(new BlockPos(x, floor, z));
                    if (isLava(floorState)) blocked++;
                    previousY = floor + 1;
                }
                continue;
            }
            int top = world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
            if (top <= 1) { // empty column: the End's void (no overworld column is that low)
                blocked++;
                continue;
            }
            BlockState state = world.getBlockState(new BlockPos(x, top - 1, z));
            if (isLava(state)) {
                blocked++;
            } else if (!state.getFluidState().isEmpty()) {
                water++;
            } else if (hasPrevious && Math.abs(top - previousY) > CLIFF) {
                blocked++;
            }
            previousY = top;
            hasPrevious = true;
        }
        double knownShare = total == 0 ? 0 : (double) known / total;
        double waterShare = known == 0 ? 0 : (double) water / known;
        double blockedShare = known == 0 ? 0 : (double) blocked / known;
        return new HeadingChooser.Sample(waterShare, blockedShare, knownShare, visitedShare, recentPenalty);
    }

    /**
     * Whether a bot can stand on the top block here: loaded, not a fluid, not the void.
     * (Nether: a floor near {@code nearY}.) Used by {@code MoveAwayTask} to pick a target.
     *
     * @return the y to stand at, or {@link Integer#MIN_VALUE}
     */
    public static int standY(AltoClef mod, Dimension dimension, int x, int z, int nearY) {
        ClientWorld world = mod.getWorld();
        if (!mod.getChunkTracker().isChunkLoaded(new BlockPos(x, 0, z))) return Integer.MIN_VALUE;
        if (dimension == Dimension.NETHER) {
            int floor = netherFloor(world, x, z, nearY);
            if (floor == Integer.MIN_VALUE || isLava(world.getBlockState(new BlockPos(x, floor, z)))) return Integer.MIN_VALUE;
            return floor + 1;
        }
        int top = world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z);
        if (top <= 1) return Integer.MIN_VALUE;
        BlockState state = world.getBlockState(new BlockPos(x, top - 1, z));
        if (!state.getFluidState().isEmpty()) return Integer.MIN_VALUE;
        return top;
    }

    private static int netherFloor(ClientWorld world, int x, int z, int nearY) {
        // Closest floor to nearY first: nearY-1, nearY, nearY-2, nearY+1, ...
        for (int offset = 0; offset <= NETHER_FLOOR_DOWN + NETHER_FLOOR_UP; offset++) {
            int dy = (offset % 2 == 0) ? -(offset / 2) - 1 : (offset / 2);
            if (dy < -NETHER_FLOOR_DOWN - 1 || dy > NETHER_FLOOR_UP) continue;
            int y = nearY + dy;
            BlockPos floor = new BlockPos(x, y, z);
            BlockState floorState = world.getBlockState(floor);
            boolean standable = floorState.isSolidBlock(world, floor) || isLava(floorState);
            if (standable && isFree(world, floor.up()) && isFree(world, floor.up(2))) return y;
        }
        return Integer.MIN_VALUE;
    }

    private static boolean isFree(ClientWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.getCollisionShape(world, pos).isEmpty();
    }

    private static boolean isLava(BlockState state) {
        return state.getBlock() == net.minecraft.block.Blocks.LAVA;
    }
}
