package com.gtnewhorizons.horizonqa.api.gt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.event.WarpFinished;
import com.gtnewhorizons.horizonqa.api.event.WarpStarted;
import com.gtnewhorizons.horizonqa.api.gt.adapter.GTAdapter;
import com.gtnewhorizons.horizonqa.internal.TestEventRecorder;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

class TimeWarpHandler {

    static int fastForward(WorldServer world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int maxTicks,
        VirtualEUDynamo dynamo, StopCondition stopCondition, TestEventRecorder recorder, GTAdapter adapter,
        List<TestPos> watchedControllers) {

        WarpDiffer differ = null;
        if (recorder != null && adapter != null && watchedControllers != null && !watchedControllers.isEmpty()) {
            if (watchedControllers.size() > 1) {
                watchedControllers = new ArrayList<>(new LinkedHashSet<>(watchedControllers));
            }
            // Validate watched controllers at warp start even when recording is disabled.
            WarpDiffer watches = new WarpDiffer(world, recorder, adapter);
            watches.primeBeforeWarp(watchedControllers);
            if (TestEventRecorder.isEnabled()) differ = watches;
        }
        if (recorder != null) {
            final int watched = watchedControllers == null ? 0 : watchedControllers.size();
            recorder.record(
                () -> new WarpStarted(
                    recorder.clock()
                        .tick(),
                    maxTicks,
                    watched));
        }

        var beforeTick = recipeObserver(stopCondition, differ, false);
        var afterTick = recipeObserver(stopCondition, differ, true);
        int simulated = 0;
        String stopReason = stopCondition == null ? "completed" : "timeout";
        for (int t = 0; t < maxTicks; t++) {
            if (recorder != null) recorder.clock()
                .advance();
            if (dynamo != null) dynamo.tick();
            tickGTRegion(world, minX, minY, minZ, maxX, maxY, maxZ, adapter, beforeTick, afterTick);
            simulated++;
            if (differ != null) differ.onTickEnd();
            if (stopCondition != null && stopCondition.shouldStop()) {
                stopReason = "predicate";
                break;
            }
        }
        if (recorder != null) {
            final int s = simulated;
            final String reason = stopReason;
            recorder.record(
                () -> new WarpFinished(
                    recorder.clock()
                        .tick(),
                    s,
                    reason));
        }
        return simulated;
    }

    private static List<TileEntity> collectGTTileEntities(WorldServer world, int minX, int minY, int minZ, int maxX,
        int maxY, int maxZ) {

        List<TileEntity> result = new ArrayList<>();
        int chunkMinX = minX >> 4;
        int chunkMaxX = maxX >> 4;
        int chunkMinZ = minZ >> 4;
        int chunkMaxZ = maxZ >> 4;

        for (int cx = chunkMinX; cx <= chunkMaxX; cx++) {
            for (int cz = chunkMinZ; cz <= chunkMaxZ; cz++) {
                Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
                for (TileEntity te : chunk.chunkTileEntityMap.values()) {
                    if (te == null) continue;
                    if (te.xCoord >= minX && te.xCoord <= maxX
                        && te.yCoord >= minY
                        && te.yCoord <= maxY
                        && te.zCoord >= minZ
                        && te.zCoord <= maxZ
                        && te instanceof IGregTechTileEntity) {
                        result.add(te);
                    }
                }
            }
        }
        result.sort(
            Comparator.comparingInt((TileEntity te) -> te.xCoord)
                .thenComparingInt(te -> te.yCoord)
                .thenComparingInt(te -> te.zCoord));

        return result;
    }

    private static Consumer<IMetaTileEntity> recipeObserver(StopCondition stopCondition, WarpDiffer differ,
        boolean afterTick) {
        if (stopCondition == null && differ == null) return null;
        return controller -> {
            if (stopCondition != null) stopCondition.observeController(controller, afterTick);
            if (differ != null) differ.observeController(controller, afterTick);
        };
    }

    private static void tickGTRegion(WorldServer world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
        GTAdapter adapter, Consumer<IMetaTileEntity> beforeTick, Consumer<IMetaTileEntity> afterTick) {

        List<TileEntity> gtTileEntities = collectGTTileEntities(world, minX, minY, minZ, maxX, maxY, maxZ);

        for (TileEntity te : gtTileEntities) {
            IGregTechTileEntity tile = (IGregTechTileEntity) te;
            // GT takes idle tiles off the world's tick list, so the server would not update them either.
            if (!te.isInvalid() && te.canUpdate() && !tile.isTickDisabled()) {
                // Only the tile driving a recipe can account for a missing final tick of progress.
                if (beforeTick != null) adapter.forEachRecipeController(tile, beforeTick);
                te.updateEntity();
                if (afterTick != null && !te.isInvalid()) adapter.forEachRecipeController(tile, afterTick);
            }
        }
    }

    @FunctionalInterface
    interface StopCondition {

        default void observeController(IMetaTileEntity controller, boolean afterTick) {}

        boolean shouldStop();
    }
}
