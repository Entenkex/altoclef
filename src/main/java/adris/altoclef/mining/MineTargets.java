package adris.altoclef.mining;

import adris.altoclef.AltoClef;
import adris.altoclef.diagnostics.Diagnostics;
import adris.altoclef.multiversion.blockpos.BlockPosVer;
import adris.altoclef.util.helpers.BaritoneHelper;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;

/**
 * Chooses the block to mine by the time it takes to get there ({@link PathEstimate}) instead of the distance. Starts with
 * the nearest one at once and changes if the path finder, a moment later, knows a clearly better one.
 */
public final class MineTargets {

    private static final int MAX_CANDIDATES = 16;
    private static final int PER_VEIN = 3;
    private static final int VEIN = 4;
    private static final int REFRESH_TICKS = 100;
    /** This close there is nothing to gain. */
    private static final double CLOSE = 5;
    /** What can be mined without a step is taken at once. */
    private static final double DIRECT_RANGE = 5;
    private static final int MAX_DIRECT = 12;
    private static final int DIRECT_TICKS = 4;
    /** Nor is a result worth anything if the bot is somewhere else by now. */
    private static final double MOVED = 12;

    private final Block[] blocks;
    private BlockPos direct;
    private int nextDirect;
    private BlockPos chosen;
    private int chosenAt;
    private OptionalDouble estimate = OptionalDouble.empty();
    private int estimatedAt;
    private int nextSearch;
    private CompletableFuture<PathEstimate.Result> search;
    private BlockPos searchFor;
    private Vec3d searchFrom;
    private int searchAt;

    public MineTargets(Block[] blocks) {
        this.blocks = blocks;
    }

    /**
     * @param nearest the nearest known block by distance
     */
    public Optional<BlockPos> choose(AltoClef mod, Vec3d from, Optional<BlockPos> nearest) {
        int now = WorldHelper.getTicks();
        findDirect(mod, from, now);
        if (direct != null) {
            if (!direct.equals(chosen)) {
                if (chosen != null && !valid(mod, chosen)) report(mod, now);
                set(direct, now, OptionalDouble.empty(), now);
            }
            return Optional.of(direct);
        }
        if (chosen != null && !valid(mod, chosen)) {
            report(mod, now);
            chosen = null;
        }
        if (nearest.isEmpty()) return Optional.ofNullable(chosen);
        if (chosen == null) {
            set(nearest.get(), now, OptionalDouble.empty(), now);
            nextSearch = now;
        }
        if (search != null) {
            if (search.isDone()) finishSearch(from, now);
        } else if (now >= nextSearch && !chosen.isWithinDistance(from, CLOSE)) {
            startSearch(mod, from, now);
        }
        return Optional.of(chosen);
    }

    /** The block from the last {@link #choose} can be mined from where the bot stands. */
    public boolean isMineableFromHere() {
        return direct != null;
    }

    private boolean valid(AltoClef mod, BlockPos pos) {
        return mod.getBlockScanner().isBlockAtPosition(pos, blocks) && WorldHelper.canBreak(pos);
    }

    /**
     * A block in reach and in sight: no way to look for, e.g. the rest of the vein or one that is passed by. Before, the
     * bot walked around the vein, stood on the ore and had to get off again because of the drop below.
     */
    private void findDirect(AltoClef mod, Vec3d from, int now) {
        if (direct != null && mineable(mod, from, direct)) return;
        if (direct == null && now < nextDirect) return;
        direct = null;
        nextDirect = now + DIRECT_TICKS;
        Vec3d eyes = mod.getPlayer().getEyePos();
        direct = mod.getBlockScanner().getKnownLocations(blocks).stream()
                .filter(pos -> pos.isWithinDistance(from, DIRECT_RANGE))
                .sorted(Comparator.comparingDouble(pos -> BlockPosVer.getSquaredDistance(pos, eyes)))
                .limit(MAX_DIRECT)
                .filter(pos -> mineable(mod, from, pos))
                .findFirst().orElse(null);
    }

    private boolean mineable(AltoClef mod, Vec3d from, BlockPos pos) {
        if (!pos.isWithinDistance(from, DIRECT_RANGE) || !valid(mod, pos) || LookHelper.getReach(pos, null).isEmpty()) return false;
        // Standing on it: as DestroyBlockTask, which would run away first.
        boolean below = from.y > pos.getY() && pos.isWithinDistance(from, 1.2);
        return !below || !WorldHelper.dangerousToBreakIfRightAbove(pos);
    }

    private void startSearch(AltoClef mod, Vec3d from, int now) {
        nextSearch = now + REFRESH_TICKS;
        List<int[]> sorted = new ArrayList<>();
        mod.getBlockScanner().getKnownLocations(blocks).stream()
                .sorted(Comparator.comparingDouble(pos -> BaritoneHelper.calculateGenericHeuristic(from, WorldHelper.toVec3d(pos))))
                .limit(400)
                .forEach(pos -> sorted.add(new int[]{pos.getX(), pos.getY(), pos.getZ()}));
        List<BlockPos> candidates = new ArrayList<>(List.of(chosen));
        for (int[] pos : TargetChoice.somePerVein(sorted, MAX_CANDIDATES, VEIN, PER_VEIN)) {
            BlockPos candidate = new BlockPos(pos[0], pos[1], pos[2]);
            if (!candidate.equals(chosen) && valid(mod, candidate)) {
                candidates.add(candidate);
            }
        }
        if (candidates.size() < 2) return;
        searchFor = chosen;
        searchFrom = from;
        searchAt = now;
        search = PathEstimate.find(mod, candidates, chosen);
    }

    private void finishSearch(Vec3d from, int now) {
        PathEstimate.Result result = search.join();
        search = null;
        if (!searchFor.equals(chosen) || from.distanceTo(searchFrom) > MOVED || result.best() == null) return;
        boolean change = !result.best().equals(chosen) && TargetChoice.shouldSwitch(result.bestTicks(), result.currentTicks());
        Map<String, Object> fields = new HashMap<>();
        fields.put("from", chosen.toShortString());
        fields.put("best", result.best().toShortString());
        fields.put("bestTicks", Math.round(result.bestTicks().orElse(-1)));
        fields.put("currentTicks", Math.round(result.currentTicks().orElse(-1)));
        fields.put("bestDistance", Math.round(Math.sqrt(BlockPosVer.getSquaredDistance(result.best(), from))));
        fields.put("currentDistance", Math.round(Math.sqrt(BlockPosVer.getSquaredDistance(chosen, from))));
        fields.put("ms", result.ms());
        Diagnostics.note("mine_target", (change ? "Rather mine " : "Keep mining, best is ") + result.best().toShortString(), fields);
        if (change) set(result.best(), now, result.bestTicks(), searchAt);
        else if (estimate.isEmpty()) {
            estimate = result.currentTicks();
            estimatedAt = searchAt;
        }
    }

    private void set(BlockPos pos, int now, OptionalDouble ticks, int ticksSince) {
        chosen = pos;
        chosenAt = now;
        estimate = ticks;
        estimatedAt = ticksSince;
    }

    /** The chosen block is gone (usually mined): how good was the estimate? */
    private void report(AltoClef mod, int now) {
        if (estimate.isEmpty() || !chosen.isWithinDistance(mod.getPlayer().getPos(), 8)) return;
        Map<String, Object> fields = new HashMap<>();
        fields.put("estimate", Math.round(estimate.getAsDouble()));
        fields.put("ticks", now - estimatedAt);
        fields.put("since", now - chosenAt);
        Diagnostics.note("mine_done", "Mined " + chosen.toShortString() + " after " + (now - estimatedAt) + " ticks, estimated "
                + Math.round(estimate.getAsDouble()), fields);
    }
}
