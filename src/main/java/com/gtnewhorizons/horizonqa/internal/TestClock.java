package com.gtnewhorizons.horizonqa.internal;

/**
 * Logical time for one test's {@link TestEventRecorder}. Both {@link GameTestInstance#tickStart()}
 * and each simulated GregTech tick advance this counter. Event timestamps can therefore exceed
 * the number of server ticks reported for the case.
 */
public final class TestClock {

    private int tick;

    public int tick() {
        return tick;
    }

    public void advance() {
        tick++;
    }
}
