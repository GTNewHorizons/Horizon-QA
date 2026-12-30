package com.gtnewhorizons.horizonqa.internal;

import java.util.function.ToIntFunction;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;

import com.gtnewhorizon.structurelib.StructureEvent.StructureElementVisitedEvent;
import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** A later piece can require a hatch where an earlier piece already placed a solid casing. */
public final class OverlappingPieceRetry implements ISurvivalBuildEnvironment {

    private final GameTestHelper helper;
    private final ISurvivalBuildEnvironment environment;
    private StructureElementVisitedEvent visit;
    private StructureElementVisitedEvent lastPlacement;
    private StructureElementVisitedEvent target;
    private boolean overlapped;

    private OverlappingPieceRetry(GameTestHelper helper, ISurvivalBuildEnvironment environment) {
        this.helper = helper;
        this.environment = environment;
    }

    /** Run under the construction guard. On a stall, trace the blocked element and retry it at most once. */
    public static int build(GameTestHelper helper, ISurvivalBuildEnvironment environment,
        ToIntFunction<ISurvivalBuildEnvironment> build) {
        int placed = build.applyAsInt(environment);
        if (placed != 0 || StructureLibAPI.isInstrumentEnabled()) return placed;
        OverlappingPieceRetry retry = new OverlappingPieceRetry(helper, environment);
        MinecraftForge.EVENT_BUS.register(retry);
        try {
            StructureLibAPI.enableInstrument(retry);
            try {
                int result = build.applyAsInt(retry);
                if (result != 0 || retry.lastPlacement == null || !canReplace(retry.lastPlacement)) return result;
                retry.target = retry.lastPlacement;
                retry.visit = null;
                return build.applyAsInt(retry);
            } finally {
                StructureLibAPI.disableInstrument();
            }
        } finally {
            MinecraftForge.EVENT_BUS.unregister(retry);
        }
    }

    @SubscribeEvent
    public void onVisit(StructureElementVisitedEvent event) {
        if (event.getInstrumentIdentifier() == this && event.getWorld() == helper.getWorld()) visit = event;
    }

    @Override
    public EntityPlayer getActor() {
        return environment.getActor();
    }

    @Override
    public IItemSource getSource() {
        // StructureLib also emits visits during validation. Only the survival walker requests an item source.
        if (visit != null) {
            lastPlacement = visit;
            visit = null;
            if (target != null) checkOverlap(lastPlacement);
        }
        return environment.getSource();
    }

    private static boolean canReplace(StructureElementVisitedEvent event) {
        World world = event.getWorld();
        int x = event.getX();
        int y = event.getY();
        int z = event.getZ();
        Block block = world.getBlock(x, y, z);
        return !block.isAir(world, x, y, z) && !block.hasTileEntity(world.getBlockMetadata(x, y, z))
            && world.getTileEntity(x, y, z) == null;
    }

    private void checkOverlap(StructureElementVisitedEvent current) {
        int x = target.getX();
        int y = target.getY();
        int z = target.getZ();
        if (current.getX() != x || current.getY() != y || current.getZ() != z) return;
        if (current.getElement() != target.getElement()) {
            overlapped = true;
            return;
        }
        if (!overlapped || !canReplace(current)) return;
        target = null;
        World world = current.getWorld();
        String block = world.getBlock(x, y, z)
            .getUnlocalizedName();
        if (world.setBlockToAir(x, y, z)) {
            helper.recordDiagnostic("Cleared " + block + " for an overlapping piece at " + x + ", " + y + ", " + z);
        }
    }
}
