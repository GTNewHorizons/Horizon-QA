package com.gtnewhorizons.horizonqa.api;

import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;

public enum Weather {

    CLEAR(false, false),
    RAIN(true, false),
    THUNDER(true, true);

    private final boolean raining;
    private final boolean thundering;

    Weather(boolean raining, boolean thundering) {
        this.raining = raining;
        this.thundering = thundering;
    }

    private static final int LOCKED_DURATION_TICKS = 1_000_000_000;

    public void applyTo(WorldServer world) {
        set(world, raining, thundering, LOCKED_DURATION_TICKS, LOCKED_DURATION_TICKS);
    }

    static void set(WorldServer world, boolean raining, boolean thundering, int rainTime, int thunderTime) {
        WorldInfo info = world.getWorldInfo();
        info.setRaining(raining);
        info.setThundering(thundering);
        info.setRainTime(rainTime);
        info.setThunderTime(thunderTime);
        // The world reads these strengths, which otherwise fade over 100 ticks. The next world tick
        // completes the last step and sends it to clients
        world.rainingStrength = world.prevRainingStrength = raining ? 0.99F : 0.01F;
        world.thunderingStrength = world.prevThunderingStrength = thundering ? 0.99F : 0.01F;
    }
}
