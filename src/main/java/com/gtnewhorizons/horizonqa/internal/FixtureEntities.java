package com.gtnewhorizons.horizonqa.internal;

import net.minecraft.entity.Entity;
import net.minecraft.world.WorldServer;

/** Identifies the exact spawn requested by HQA while Forge dispatches the synchronous join event. */
public final class FixtureEntities {

    private static final ThreadLocal<Entity> SPAWNING = new ThreadLocal<>();

    private FixtureEntities() {}

    public static boolean spawn(WorldServer world, Entity entity) {
        Entity previous = SPAWNING.get();
        SPAWNING.set(entity);
        try {
            return world.spawnEntityInWorld(entity);
        } finally {
            if (previous == null) SPAWNING.remove();
            else SPAWNING.set(previous);
        }
    }

    public static boolean isSpawning(Entity entity) {
        return SPAWNING.get() == entity;
    }
}
