package com.caique.energy;

import org.junit.Test;
import static org.junit.Assert.*;

public class EnergyModelUnitTest {

    @Test
    public void testRestedStartScore() {
        // 8 hours sleep, 0 awake, 0 load, 0 checkin -> start = 55 + 8*5 = 95
        assertEquals(95, EnergyModel.score(8, 0, 0, 0));
    }

    @Test
    public void testScoreCapsSleepAtTenHours() {
        // 12 hours sleep capped at 10 -> start = 55 + 10*5 = 105; - 0 awake - 0 load + 0 = 105 -> score capped at 100
        assertEquals(100, EnergyModel.score(12, 0, 0, 0));
    }

    @Test
    public void testScoreLowerAndUpperBounds() {
        // Lower bound clamp to 5
        assertEquals(5, EnergyModel.score(0, 100, 100, -12));
        // Upper bound clamp to 100
        assertEquals(100, EnergyModel.score(10, 0, 0, 8));
    }

    @Test
    public void testDailyDrainAndCheckin() {
        int base = EnergyModel.score(8, 5, 10, 0);
        int positiveCheckin = EnergyModel.score(8, 5, 10, 8);
        int negativeCheckin = EnergyModel.score(8, 5, 10, -12);

        assertTrue(positiveCheckin > base);
        assertTrue(negativeCheckin < base);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testScoreRejectsNaN() {
        EnergyModel.score(Double.NaN, 0, 0, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testScoreRejectsInfinite() {
        EnergyModel.score(8, Double.POSITIVE_INFINITY, 0, 0);
    }

    @Test
    public void testRestingLoadIsZero() {
        // HR at or below resting + 15 (65 + 15 = 80) yields 0 load
        assertEquals(0.0, EnergyModel.load(65, 65, 1.0), 1e-6);
        assertEquals(0.0, EnergyModel.load(80, 65, 1.0), 1e-6);
    }

    @Test
    public void testElevatedLoadCalculation() {
        // 125 bpm with resting 65: bpm - resting - 15 = 125 - 65 - 15 = 45.
        // load = 45 / 60 * 1.0 = 0.75
        assertEquals(0.75, EnergyModel.load(125, 65, 1.0), 1e-6);
    }

    @Test
    public void loadCountsGapsUpToTenMinutes() {
        assertEquals(7.5, EnergyModel.load(125, 65, 10.0), 1e-6);
        assertEquals(7.5, EnergyModel.load(125, 65, 30.0), 1e-6);
    }

    @Test
    public void testLoadHandlesNegativeMinutes() {
        assertEquals(0.0, EnergyModel.load(125, 65, -5.0), 1e-6);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testLoadRejectsNaN() {
        EnergyModel.load(Double.NaN, 65, 1.0);
    }

    @Test
    public void testFreshnessLogic() {
        long now = 1_000_000_000L;
        assertTrue(EnergyModel.fresh(now, now - 100_000L));
        assertTrue(EnergyModel.fresh(now, now - 900_000L));
        assertFalse(EnergyModel.fresh(now, now - 900_001L));

        // Missing or future samples
        assertFalse(EnergyModel.fresh(now, 0L));
        assertFalse(EnergyModel.fresh(now, now + 1_000L));
    }

    @Test
    public void testScoreCapsLoadAt25() {
        assertEquals(EnergyModel.score(8, 0, 25, 0), EnergyModel.score(8, 0, 1000, 0));
        assertEquals(70, EnergyModel.score(8, 0, 25, 0));
    }

    @Test
    public void testScoreTreatsNegativeInputsAsZero() {
        assertEquals(55, EnergyModel.score(-3, 0, 0, 0));
        assertEquals(95, EnergyModel.score(8, -2, -5, 0));
    }

    @Test
    public void testScoreDrainsPerAwakeHour() {
        assertEquals(79, EnergyModel.score(8, 5, 0, 0));
    }

    @Test
    public void testFreshAtExactlyNow() {
        assertTrue(EnergyModel.fresh(1_000_000L, 1_000_000L));
    }

    @Test
    public void bodyClockDipPeaksSevenAndAHalfHoursAfterWaking() {
        assertEquals(-7.86, EnergyModel.bodyClock(7.5), 0.01);
        assertTrue(EnergyModel.bodyClock(7.5) < EnergyModel.bodyClock(7.25));
        assertTrue(EnergyModel.bodyClock(7.5) < EnergyModel.bodyClock(7.75));
        assertEquals(0.0, EnergyModel.bodyClock(0), 0.01);
        assertEquals(4.95, EnergyModel.bodyClock(11.5), 0.01);
    }

    @Test
    public void estimateAddsTheAfternoonDip() {
        assertEquals(63, EnergyModel.estimate(8, 7.5, 0, 0, 0, 0));
    }

    @Test
    public void estimateRemovesOneAndAHalfPointsPerHourOfDebtUpToTwelve() {
        assertEquals(89, EnergyModel.estimate(8, 0, 0, 0, 4, 0));
        assertEquals(83, EnergyModel.estimate(8, 0, 0, 0, 20, 0));
    }

    @Test
    public void estimateAppliesCheckinOffsetCappedAtTenPoints() {
        assertEquals(85, EnergyModel.estimate(8, 0, 0, 0, 0, -10));
        assertEquals(85, EnergyModel.estimate(8, 0, 0, 0, 0, -30));
    }

    @Test
    public void forecastFindsFirstQuarterHourAtOrBelowThirty() {
        assertEquals(15.25, EnergyModel.forecastLowHours(6, 2, 0, 0, 0, 20), 1e-9);
    }

    @Test
    public void forecastReturnsMinusOneWhenNoLowWithinRange() {
        assertEquals(-1, EnergyModel.forecastLowHours(6, 2, 0, 0, 0, 15), 1e-9);
    }

    @Test
    public void firstAtOrBelowFindsTheFirstQuarterHourAtTheGivenLevel() {
        assertEquals(2.5, EnergyModel.firstAtOrBelow(50, 8, 3, 25, 0, 0, 10), 1e-9);
        assertEquals(-1, EnergyModel.firstAtOrBelow(50, 8, 3, 25, 0, 0, 2.25), 1e-9);
    }

    @Test
    public void napBoostIsAddedToTheEstimate() {
        assertEquals(67, EnergyModel.estimate(8, 7.5, 0, 0, 0, 0, 4));
        assertEquals(63, EnergyModel.estimate(8, 7.5, 0, 0, 0, 0, 0));
    }

    @Test
    public void napBoostDelaysTheForecast() {
        assertEquals(3.75, EnergyModel.firstAtOrBelow(50, 8, 3, 25, 0, 0, 8, 10), 1e-9);
    }

    @Test
    public void afternoonDipIsSevenAndAHalfHoursAfterWaking() {
        assertEquals(7.5, EnergyModel.DIP_HOURS, 0);
    }

    @Test
    public void factorsAddUpToTheEstimate() {
        double[][] cases = {{7.5, 6, 4, 0, 0, 0, 0}, {5.2, 7.4, 13.7, -12, 3.3, -4, 4}, {9, 11.3, 0.6, 8, 1.1, 7, 8}, {6.66, 2.71, 25, 0, 0.4, 2, 0}};
        for (double[] c : cases) {
            int[] f = EnergyModel.factors(c[0], c[1], c[2], (int) c[3], c[4], (int) c[5], (int) c[6]);
            int total = EnergyModel.BASE;
            for (int value : f) total += value;
            assertEquals(EnergyModel.estimate(c[0], c[1], c[2], (int) c[3], c[4], (int) c[5], (int) c[6]), total);
        }
    }

    @Test
    public void factorsFollowTheFormulaTerms() {
        int[] f = EnergyModel.factors(8, 1, 30, -12, 10, 15, 4);
        assertEquals(40, f[EnergyModel.SLEEP]);
        assertEquals(-3, f[EnergyModel.AWAKE]);
        assertEquals(-25, f[EnergyModel.LOAD]);
        assertEquals(-12, f[EnergyModel.CHECKIN]);
        assertEquals(0, f[EnergyModel.CLOCK]);
        assertEquals(-12, f[EnergyModel.DEBT]);
        assertEquals(10, f[EnergyModel.OFFSET]);
        assertEquals(4, f[EnergyModel.NAP]);
        assertEquals(-8, EnergyModel.factors(8, 7.5, 0, 0, 0, 0, 0)[EnergyModel.CLOCK]);
    }

}
