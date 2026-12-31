package com.gtnewhorizons.horizonqa.internal;

import java.util.function.ToIntFunction;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.structurelib.StructureEvent.StructureElementVisitedEvent;
import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** A later piece can require a hatch where an earlier piece already placed a solid casing. */
public final class OverlappingPieceRetry implements ISurvivalBuildEnvironment {

    /** StructureLib forbids keeping its events after the callback. */
    @Desugar
    private record Visit(TestPos pos, IStructureElement<?> element) {}

    private final GameTestHelper helper;
    private final ISurvivalBuildEnvironment environment;
    private Visit visit;
    private Visit lastPlacement;
    private Visit target;
    private boolean overlapped;

    private OverlappingPieceRetry(GameTestHelper helper, ISurvivalBuildEnvironment environment) {
        this.helper = helper;
        this.environment = environment;
    }

    /**
     * Run under the construction guard. On a stall, trace the blocked element and retry it at most once.
     * An unresolved stall fails at the blocked position.
     */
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
                if (result == 0 && retry.lastPlacement != null && retry.canReplace(retry.lastPlacement.pos())) {
                    retry.target = retry.lastPlacement;
                    retry.visit = null;
                    result = build.applyAsInt(retry);
                }
                if (result == 0 && retry.lastPlacement != null) throw retry.stalled();
                return result;
            } finally {
                StructureLibAPI.disableInstrument();
            }
        } finally {
            MinecraftForge.EVENT_BUS.unregister(retry);
        }
    }

    @SubscribeEvent
    public void onVisit(StructureElementVisitedEvent event) {
        if (event.getInstrumentIdentifier() == this && event.getWorld() == helper.getWorld()) {
            visit = new Visit(TestPos.at(event.getX(), event.getY(), event.getZ()), event.getElement());
        }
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

    private boolean canReplace(TestPos pos) {
        World world = helper.getWorld();
        Block block = world.getBlock(pos.x(), pos.y(), pos.z());
        return !block.isAir(world, pos.x(), pos.y(), pos.z())
            && !block.hasTileEntity(world.getBlockMetadata(pos.x(), pos.y(), pos.z()))
            && world.getTileEntity(pos.x(), pos.y(), pos.z()) == null;
    }

    private void checkOverlap(Visit current) {
        TestPos pos = target.pos();
        if (!current.pos()
            .equals(pos)) return;
        if (current.element() != target.element()) {
            overlapped = true;
            return;
        }
        if (!overlapped || !canReplace(pos)) return;
        target = null;
        String block = blockName(pos);
        if (helper.getWorld()
            .setBlockToAir(pos.x(), pos.y(), pos.z())) {
            helper.recordDiagnostic("Cleared " + block + " for an overlapping piece at " + describe(pos));
        }
    }

    private GameTestAssertException stalled() {
        TestPos pos = lastPlacement.pos();
        return new GameTestAssertException(
            "Construction stalled at " + describe(pos)
                + ", which holds "
                + blockName(pos)
                + ". Check the component choices and channels",
            pos);
    }

    private String blockName(TestPos pos) {
        return helper.getWorld()
            .getBlock(pos.x(), pos.y(), pos.z())
            .getUnlocalizedName();
    }

    private static String describe(TestPos pos) {
        return pos.x() + ", " + pos.y() + ", " + pos.z();
    }
}
