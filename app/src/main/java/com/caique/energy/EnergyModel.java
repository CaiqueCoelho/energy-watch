package com.caique.energy;

/** Experimental, transparent heuristic. Units are hours and beats per minute. */
public final class EnergyModel {
    static final long FRESH_MS = 900_000L;
    static final double MAX_GAP_MINUTES = 10;
    static final int LOW = 30;
    static final double DIP_HOURS = 7.5;

    private EnergyModel() {}
    public static int score(double sleep, double awake, double load, int checkin) {
        return clamp(raw(sleep, awake, load, checkin));
    }
    public static int estimate(double sleep, double awake, double load, int checkin, double debt, int offset) {
        return estimate(sleep, awake, load, checkin, debt, offset, 0);
    }
    public static int estimate(double sleep, double awake, double load, int checkin, double debt, int offset, int bonus) {
        if (!Double.isFinite(debt)) throw new IllegalArgumentException("Finite inputs required");
        double result = raw(sleep, awake, load, checkin) + bodyClock(awake)
            - Math.min(12, Math.max(0, debt) * 1.5) + Math.max(-10, Math.min(10, offset)) + Math.max(0, bonus);
        return clamp(result);
    }
    static final int BASE = 55;
    static final int SLEEP = 0, AWAKE = 1, LOAD = 2, CHECKIN = 3, CLOCK = 4, DEBT = 5, OFFSET = 6, NAP = 7;

    /** Rounded terms of {@link #estimate} before clamping; with {@link #BASE} they add up to the unclamped score. */
    public static int[] factors(double sleep, double awake, double load, int checkin, double debt, int offset, int bonus) {
        double[] exact = new double[8];
        exact[SLEEP] = Math.min(10, Math.max(0, sleep)) * 5;
        exact[AWAKE] = -Math.max(0, awake) * 3.2;
        exact[LOAD] = -Math.min(25, Math.max(0, load));
        exact[CHECKIN] = checkin;
        exact[CLOCK] = bodyClock(awake);
        exact[DEBT] = -Math.min(12, Math.max(0, debt) * 1.5);
        exact[OFFSET] = Math.max(-10, Math.min(10, offset));
        exact[NAP] = Math.max(0, bonus);
        int[] rounded = new int[8];
        double total = BASE;
        int sum = BASE, largest = 0;
        for (int i = 0; i < exact.length; i++) {
            rounded[i] = (int) Math.round(exact[i]);
            total += exact[i];
            sum += rounded[i];
            if (Math.abs(exact[i]) > Math.abs(exact[largest])) largest = i;
        }
        rounded[largest] += (int) Math.round(total) - sum;
        return rounded;
    }

    public static double bodyClock(double awake) {
        double hours = Math.max(0, awake);
        return -8 * Math.exp(-Math.pow(hours - DIP_HOURS, 2) / (2 * 1.25 * 1.25))
            + 5 * Math.exp(-Math.pow(hours - 11.5, 2) / (2 * 1.5 * 1.5));
    }
    public static double forecastLowHours(double sleep, double awake, double load, double debt, int offset, double maxHours) {
        return forecastLowHours(sleep, awake, load, debt, offset, 0, maxHours);
    }
    public static double forecastLowHours(double sleep, double awake, double load, double debt, int offset, int bonus, double maxHours) {
        return firstAtOrBelow(LOW, sleep, awake, load, debt, offset, bonus, maxHours);
    }
    public static double firstAtOrBelow(int level, double sleep, double awake, double load, double debt, int offset, double maxHours) {
        return firstAtOrBelow(level, sleep, awake, load, debt, offset, 0, maxHours);
    }
    public static double firstAtOrBelow(int level, double sleep, double awake, double load, double debt, int offset, int bonus, double maxHours) {
        for (double ahead = 0; ahead <= maxHours; ahead += 0.25) {
            if (estimate(sleep, awake + ahead, load, 0, debt, offset, bonus) <= level) return ahead;
        }
        return -1;
    }
    public static double load(double bpm, double restingBpm, double minutes) {
        if (!Double.isFinite(bpm) || !Double.isFinite(restingBpm) || !Double.isFinite(minutes)) {
            throw new IllegalArgumentException("Finite inputs required");
        }
        return Math.max(0, bpm - restingBpm - 15) / 60 * Math.min(MAX_GAP_MINUTES, Math.max(0, minutes));
    }
    public static boolean fresh(long now, long sample) {
        return sample > 0 && now >= sample && now - sample <= FRESH_MS;
    }
    private static double raw(double sleep, double awake, double load, int checkin) {
        if (!Double.isFinite(sleep) || !Double.isFinite(awake) || !Double.isFinite(load)) {
            throw new IllegalArgumentException("Finite inputs required");
        }
        double start = 55 + Math.min(10, Math.max(0, sleep)) * 5;
        return start - Math.max(0, awake) * 3.2 - Math.min(25, Math.max(0, load)) + checkin;
    }
    private static int clamp(double result) {
        return (int) Math.round(Math.max(5, Math.min(100, result)));
    }
}
