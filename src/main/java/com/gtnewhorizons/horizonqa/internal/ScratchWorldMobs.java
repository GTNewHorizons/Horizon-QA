package com.gtnewhorizons.horizonqa.internal;

import java.io.File;
import java.util.ArrayList;

import net.minecraft.entity.EntityLiving;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.world.WorldEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Mob policy for the integrated scratch world. Registered only during an HQA client session. */
public final class ScratchWorldMobs {

    public static final ScratchWorldMobs INSTANCE = new ScratchWorldMobs();

    private volatile File scratchSave;
    private boolean enabled;

    private ScratchWorldMobs() {}

    public void register(File directory) {
        enabled = false;
        scratchSave = directory;
        MinecraftForge.EVENT_BUS.register(this);
    }

    public void unregister() {
        scratchSave = null;
        MinecraftForge.EVENT_BUS.unregister(this);
    }

    public boolean isRegistered() {
        return scratchSave != null;
    }

    /** All dimensions of the integrated server share the save directory chosen before launch. */
    public boolean owns(World world) {
        File save = scratchSave;
        return save != null && world instanceof WorldServer
            && save.equals(
                world.getSaveHandler()
                    .getWorldDirectory());
    }

    /** Changes mob spawning on the server thread in loaded dimensions of the active scratch save. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        for (WorldServer world : DimensionManager.getWorlds()) {
            if (!owns(world)) continue;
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
        if (owns(event.world)) applySpawnRule(event.world);
    }

    @SubscribeEvent
    public void entityJoin(EntityJoinWorldEvent event) {
        if (!enabled && event.entity instanceof EntityLiving
            && owns(event.world)
            && !FixtureEntities.isSpawning(event.entity)) event.setCanceled(true);
    }

    private void applySpawnRule(World world) {
        world.getGameRules()
            .setOrCreateGameRule("doMobSpawning", Boolean.toString(enabled));
    }
}
