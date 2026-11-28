package adris.altoclef.exploration;

import adris.altoclef.exploration.HeadingChooser.Decision;
import adris.altoclef.exploration.HeadingChooser.Reason;
import adris.altoclef.exploration.HeadingChooser.Sample;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class ExplorationCoreTest {

    enum Dim {A, B}

    private static Sample land() {
        return new Sample(0, 0, 1, 0, 0);
    }

    private static Sample[] all(Sample s) {
        Sample[] samples = new Sample[HeadingChooser.DIRECTIONS];
        Arrays.fill(samples, s);
        return samples;
    }

    @Test
    void oceanIsAvoided() {
        Sample[] samples = all(new Sample(1, 0, 1, 0, 0)); // ocean everywhere
        samples[5] = land();
        assertEquals(5, HeadingChooser.choose(samples, -1).heading());
    }

    @Test
    void unknownBeatsKnownOceanButLosesToKnownLand() {
        Sample ocean = new Sample(1, 0, 1, 0, 0);
        assertTrue(HeadingChooser.score(Sample.unknown()) > HeadingChooser.score(ocean));
        assertTrue(HeadingChooser.score(land()) > HeadingChooser.score(Sample.unknown()));
    }

    @Test
    void visitedLandIsLessAttractive() {
        Sample[] samples = all(new Sample(0, 0, 1, 1, 0));
        samples[9] = land();
        assertEquals(9, HeadingChooser.choose(samples, -1).heading());
    }

    @Test
    void currentHeadingIsKeptUnlessClearlyWorse() {
        Sample[] samples = all(land());
        samples[3] = new Sample(0.2, 0, 1, 0, 0); // a bit wetter: 0.82 vs 1.0, inside the margin
        Decision kept = HeadingChooser.choose(samples, 3);
        assertEquals(3, kept.heading());
        assertEquals(Reason.KEPT, kept.reason());

        samples[3] = new Sample(0.6, 0, 1, 0, 0); // 0.46 vs 1.0 → switch
        Decision switched = HeadingChooser.choose(samples, 3);
        assertNotEquals(3, switched.heading());
        assertEquals(Reason.BETTER, switched.reason());
    }

    @Test
    void turningAroundCostsMoreThanASlightCorrection() {
        Sample[] samples = all(new Sample(0.5, 0, 1, 0, 0)); // 0.55 everywhere
        samples[1] = land();                                   // 1.0, one step off the current heading 0
        samples[8] = land();                                   // 1.0, opposite
        assertEquals(1, HeadingChooser.choose(samples, 0).heading());

        samples[1] = new Sample(0.5, 0, 1, 0, 0);
        samples[0] = new Sample(0.3, 0, 1, 0, 0);              // current 0.73; opposite 1.0 × 0.6 = 0.6 → keep
        assertEquals(0, HeadingChooser.choose(samples, 0).heading());
    }

    @Test
    void blockedHeadingIsLeftAtOnce() {
        Sample[] samples = all(land());
        samples[7] = new Sample(0, 1, 1, 0, 0);
        Decision d = HeadingChooser.choose(samples, 7);
        assertNotEquals(7, d.heading());
        assertEquals(Reason.BLOCKED, d.reason());
    }

    @Test
    void recentFailurePenalisesAHeading() {
        Sample[] samples = all(new Sample(0, 0, 1, 0.5, 0));
        samples[2] = new Sample(0, 0, 1, 0, 0.9);
        samples[12] = land();
        assertEquals(12, HeadingChooser.choose(samples, -1).heading());
    }

    @Test
    void allBadIsReported() {
        assertTrue(HeadingChooser.choose(all(new Sample(0, 1, 1, 0, 0)), -1).allBad());
        assertFalse(HeadingChooser.choose(all(land()), -1).allBad());
    }

    @Test
    void visitedRegionsPerDimension() {
        VisitedRegions<Dim> regions = new VisitedRegions<>(Dim.class);
        assertTrue(regions.markVisited(Dim.A, 10, 10));
        assertFalse(regions.markVisited(Dim.A, 20, 50), "same 64-block cell");
        assertTrue(regions.markVisited(Dim.A, -1, 10), "negative coordinates are their own cell");
        assertTrue(regions.isVisited(Dim.A, 63, 63));
        assertFalse(regions.isVisited(Dim.B, 10, 10));
        assertEquals(2, regions.visitedCount(Dim.A));
    }

    @Test
    void visitedShareAlongARay() {
        VisitedRegions<Dim> regions = new VisitedRegions<>(Dim.class);
        // Walked east from x=0 to x=300 along z=32.
        for (int x = 0; x <= 300; x += 16) regions.markVisited(Dim.A, x, 32);
        double east = regions.visitedShareAlong(Dim.A, 0, 32, 0, 256);
        double west = regions.visitedShareAlong(Dim.A, 0, 32, Math.PI, 256);
        assertEquals(1.0, east, 1e-9);
        assertEquals(0.0, west, 1e-9);
        assertEquals(0.0, regions.visitedShareAlong(Dim.B, 0, 32, 0, 256));
    }
}
