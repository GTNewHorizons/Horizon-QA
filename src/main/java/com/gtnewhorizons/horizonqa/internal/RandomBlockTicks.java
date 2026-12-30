package com.gtnewhorizons.horizonqa.internal;

/** Random block tick policy. Vanilla 1.7.10 has no {@code randomTickSpeed} game rule. Server thread only. */
public final class RandomBlockTicks {

    private static int disabledBy;

    private RandomBlockTicks() {}

    /** Disables random block ticks until the returned action runs. Concurrent tests can overlap. */
    public static Runnable disable() {
        disabledBy++;
        return () -> disabledBy--;
    }

    public static boolean enabled() {
        return disabledBy == 0;
    }
}
