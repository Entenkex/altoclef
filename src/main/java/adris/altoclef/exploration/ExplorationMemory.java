package adris.altoclef.exploration;

import adris.altoclef.AltoClef;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Vec3d;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/**
 * What the bot remembers about exploring, independent of any task (so a new {@code TravelExploreTask} continues in the
 * same direction): visited regions and the current heading per dimension, plus a decaying penalty for headings that
 * just failed. Lives on {@code AltoClef} for now; moves into the shared bot state with the scheduler (step 4).
 * Cleared when the player leaves the world.
 */
public class ExplorationMemory {

    /** How far ahead headings are judged (about the render distance most players use). */
    public static final double LOOK_AHEAD = 160;
    private static final int MARK_INTERVAL_TICKS = 20;
    /** A failed heading's penalty halves every this many ticks. */
    private static final double PENALTY_HALF_LIFE_TICKS = 1200;

    private final VisitedRegions<Dimension> visited = new VisitedRegions<>(Dimension.class);
    private final Map<Dimension, Integer> heading = new EnumMap<>(Dimension.class);
    private final Map<Dimension, double[]> penaltyAtTick = new EnumMap<>(Dimension.class);
    private final Map<Dimension, double[]> penaltyValue = new EnumMap<>(Dimension.class);
    private long tick;
    private boolean inWorld;

    public void tick(AltoClef mod) {
        tick++;
        if (MinecraftClient.getInstance().world == null || mod.getPlayer() == null) {
            if (inWorld) clear();
            inWorld = false;
            return;
        }
        inWorld = true;
        if (tick % MARK_INTERVAL_TICKS == 0) {
            visited.markVisited(WorldHelper.getCurrentDimension(), mod.getPlayer().getX(), mod.getPlayer().getZ());
        }
    }

    public void clear() {
        visited.clear();
        heading.clear();
        penaltyAtTick.clear();
        penaltyValue.clear();
    }

    public int heading(Dimension dimension) {
        return heading.getOrDefault(dimension, -1);
    }

    public void setHeading(Dimension dimension, int newHeading) {
        heading.put(dimension, newHeading);
    }

    /** The heading did not work out (no progress, budget used up): avoid it for a while. */
    public void penalize(Dimension dimension, int failedHeading, double amount) {
        double[] at = penaltyAtTick.computeIfAbsent(dimension, d -> new double[HeadingChooser.DIRECTIONS]);
        double[] value = penaltyValue.computeIfAbsent(dimension, d -> new double[HeadingChooser.DIRECTIONS]);
        value[failedHeading] = Math.min(0.95, currentPenalty(dimension, failedHeading) + amount);
        at[failedHeading] = tick;
    }

    double currentPenalty(Dimension dimension, int h) {
        double[] at = penaltyAtTick.get(dimension);
        double[] value = penaltyValue.get(dimension);
        if (at == null || value[h] <= 0) return 0;
        return value[h] * Math.pow(0.5, (tick - at[h]) / PENALTY_HALF_LIFE_TICKS);
    }

    /** One sample per heading around {@code from}, from the loaded terrain and this memory. */
    public HeadingChooser.Sample[] sampleHeadings(AltoClef mod, Dimension dimension, Vec3d from) {
        HeadingChooser.Sample[] samples = new HeadingChooser.Sample[HeadingChooser.DIRECTIONS];
        for (int h = 0; h < samples.length; h++) {
            double angle = HeadingChooser.angle(h);
            double visitedShare = visited.visitedShareAlong(dimension, from.x, from.z, angle, LOOK_AHEAD);
            samples[h] = TerrainSampler.sample(mod, dimension, from, angle, LOOK_AHEAD, visitedShare, currentPenalty(dimension, h));
        }
        return samples;
    }

    public int visitedCount(Dimension dimension) {
        return visited.visitedCount(dimension);
    }

    /** Scores rounded for the log. */
    public static double[] rounded(double[] scores) {
        return Arrays.stream(scores).map(s -> Math.round(s * 100) / 100.0).toArray();
    }
}
