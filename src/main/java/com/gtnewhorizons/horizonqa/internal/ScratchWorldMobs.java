package com.gtnewhorizons.horizonqa.internal;

import java.util.ArrayList;

import net.minecraft.entity.EntityLiving;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.world.WorldEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Mob policy for the integrated scratch world. Registered only during an HQA client session. */
public final class ScratchWorldMobs {

    public static final ScratchWorldMobs INSTANCE = new ScratchWorldMobs();

    private boolean enabled;

    private ScratchWorldMobs() {}

    /** Changes mob spawning on the server thread in all loaded dimensions. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        for (WorldServer world : DimensionManager.getWorlds()) {
            applySpawnRule(world);
            if (!enabled) {
                for (Object entity : new ArrayList<>(world.loadedEntityList)) {
                    if (entity instanceof EntityLiving) ((EntityLiving) entity).setDead();
                }
            }
        }
    }

    @SubscribeEvent
    public void worldLoad(WorldEvent.Load event) {
        if (!event.world.isRemote) applySpawnRule(event.world);
    }

    @SubscribeEvent
    public void entityJoin(EntityJoinWorldEvent event) {
        if (!event.world.isRemote && !enabled && event.entity instanceof EntityLiving) event.setCanceled(true);
    }

    private void applySpawnRule(World world) {
        world.getGameRules()
            .setOrCreateGameRule("doMobSpawning", Boolean.toString(enabled));
    }
}
