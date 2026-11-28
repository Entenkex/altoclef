package adris.altoclef.exploration;

import java.util.Arrays;

/**
 * Picks the direction to explore in (pure, tested). Candidates are {@link #DIRECTIONS} evenly spaced headings; each is
 * described by a {@link Sample} built from what the client knows about the terrain ahead (loaded chunks) and from the
 * visited-regions memory.
 * <p>
 * Score per heading: {@code dry × passable × fresh × (1 - recentPenalty)}, factors 0..1:
 * <ul>
 *   <li>dry = 1 - WATER_WEIGHT × waterShare: oceans and rivers are a high cost, never a goal;</li>
 *   <li>passable = 1 - blockedShare: lava, void, no floor (nether/end), cliffs;</li>
 *   <li>fresh = 1 - VISITED_WEIGHT × visitedShare: prefer land we have not seen;</li>
 *   <li>recentPenalty: set when this heading just failed (no progress), decays in the caller.</li>
 * </ul>
 * Unknown terrain (chunks not loaded) counts with {@link #UNKNOWN_WATER} water and no blocking, so a known dry
 * direction wins over an unknown one, but unknown beats known ocean.
 * <p>
 * Hysteresis: the current heading is kept unless another one scores more than {@code (1 + SWITCH_MARGIN)} times as
 * much, so the bot travels instead of turning around (same relative margin idea as the strategy selector). For that
 * comparison every other heading also pays for the turn ({@link #TURN_WEIGHT}): a slight correction is cheap, turning
 * around is not. Without it the first in-game test changed heading every reevaluation (NW → N → NE → NNE → ESE).
 */
public final class HeadingChooser {

    public static final int DIRECTIONS = 16;
    static final double WATER_WEIGHT = 0.9;
    static final double VISITED_WEIGHT = 0.7;
    static final double UNKNOWN_WATER = 0.3;
    static final double SWITCH_MARGIN = 0.25;
    /** Turning costs: a candidate's score × (1 - TURN_WEIGHT × turn / 180°) when compared with the current heading. */
    static final double TURN_WEIGHT = 0.4;
    /** Below this every heading is considered bad; the best one is still taken, but the caller can log it. */
    static final double MIN_USEFUL_SCORE = 0.05;

    private HeadingChooser() {
    }

    /**
     * What is known about one heading. Shares are of the samples taken along it; {@code knownShare} is the share of
     * samples in loaded chunks (water/blocked shares refer to those).
     */
    public record Sample(double waterShare, double blockedShare, double knownShare, double visitedShare,
                         double recentPenalty) {
        public static Sample unknown() {
            return new Sample(0, 0, 0, 0, 0);
        }
    }

    public enum Reason {
        /** no heading yet */
        INITIAL,
        /** current heading kept (best other one not better by the margin) */
        KEPT,
        /** another heading is better by the margin */
        BETTER,
        /** the current heading cannot be kept at all (score 0, e.g. blocked) */
        BLOCKED
    }

    public record Decision(int heading, Reason reason, double[] scores) {
        public double score() {
            return scores[heading];
        }

        public boolean allBad() {
            return score() < MIN_USEFUL_SCORE;
        }

        @Override
        public String toString() {
            return "heading " + heading + " (" + reason + ", " + String.format(java.util.Locale.US, "%.2f", score()) + ")";
        }
    }

    public static double angle(int heading) {
        return 2 * Math.PI * heading / DIRECTIONS;
    }

    public static double score(Sample s) {
        double water = s.knownShare() * s.waterShare() + (1 - s.knownShare()) * UNKNOWN_WATER;
        double blocked = s.knownShare() * s.blockedShare();
        double dry = 1 - WATER_WEIGHT * clamp(water);
        double passable = 1 - clamp(blocked);
        double fresh = 1 - VISITED_WEIGHT * clamp(s.visitedShare());
        return dry * passable * fresh * (1 - clamp(s.recentPenalty()));
    }

    /**
     * @param samples one per heading ({@link #DIRECTIONS} entries)
     * @param current the heading in use, or -1
     */
    public static Decision choose(Sample[] samples, int current) {
        if (samples.length != DIRECTIONS) throw new IllegalArgumentException("need " + DIRECTIONS + " samples");
        double[] scores = Arrays.stream(samples).mapToDouble(HeadingChooser::score).toArray();
        int best = 0;
        for (int i = 1; i < scores.length; i++) {
            if (scores[i] > scores[best]) best = i;
        }
        if (current < 0 || current >= DIRECTIONS) return new Decision(best, Reason.INITIAL, scores);
        if (scores[current] <= 0) return new Decision(best, Reason.BLOCKED, scores);
        int bestTurned = current;
        double bestTurnedScore = scores[current];
        for (int i = 0; i < scores.length; i++) {
            double turned = scores[i] * turnFactor(i, current);
            if (turned > bestTurnedScore) {
                bestTurnedScore = turned;
                bestTurned = i;
            }
        }
        if (bestTurned != current && bestTurnedScore > scores[current] * (1 + SWITCH_MARGIN)) {
            return new Decision(bestTurned, Reason.BETTER, scores);
        }
        return new Decision(current, Reason.KEPT, scores);
    }

    /** 1 for the same heading, 1 - TURN_WEIGHT for the opposite one. */
    static double turnFactor(int heading, int current) {
        int steps = Math.abs(heading - current) % DIRECTIONS;
        steps = Math.min(steps, DIRECTIONS - steps);
        return 1 - TURN_WEIGHT * steps / (DIRECTIONS / 2.0);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
