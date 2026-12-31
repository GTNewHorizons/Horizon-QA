package com.gtnewhorizons.horizonqa.examples.tests;

import java.util.Collections;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;

import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;
import com.gtnewhorizons.horizonqa.internal.ConstructionGuard;
import com.gtnewhorizons.horizonqa.internal.OverlappingPieceRetry;
import com.gtnewhorizons.horizonqa.internal.TestCell;

/**
 * Check how construction fails. Exercise the world hooks inside a real test cell so even a failed guard cannot damage
 * another test.
 */
@GameTestHolder(ExamplesMod.MODID)
public final class ConstructionIsolationTests {

    private ConstructionIsolationTests() {}

    @GameTest
    public static void protectNeighbor(GameTestHelper helper) {
        WorldServer world = helper.getWorld();
        TestPos start = helper.absolute(0, 0, 0);
        int x = start.x();
        int y = start.y();
        int z = start.z();
        ConstructionGuard guard = new ConstructionGuard(
            world,
            new TestCell(helper.getTestId(), x, y, z, x, y, z, x, y, z));
        guard.run(() -> world.setBlock(x, y, z, Blocks.stone));
        helper.assertBlockPresent(Blocks.stone, TestPos.at(0, 0, 0));
        world.setBlock(x + 1, y, z, Blocks.chest);
        TileEntityChest chest = helper.assertTileEntityPresent(TileEntityChest.class, TestPos.at(1, 0, 0));
        int meta = world.getBlockMetadata(x + 1, y, z);
        helper.assertThrows(GameTestAssertException.class, () -> guard.run(() -> world.setBlockToAir(x + 1, y, z)));
        helper.assertThrows(
            GameTestAssertException.class,
            () -> guard.run(() -> world.setBlockMetadataWithNotify(x + 1, y, z, meta + 1, 3)));
        helper.assertThrows(GameTestAssertException.class, () -> guard.run(() -> {
            world.setTileEntity(x + 1, y, z, new TileEntityChest());
            return null;
        }));
        helper.assertThrows(GameTestAssertException.class, () -> guard.run(() -> {
            world.removeTileEntity(x + 1, y, z);
            return null;
        }));
        helper.assertTrue(world.getTileEntity(x + 1, y, z) == chest, "Neighbor tile changed");
        helper.assertEquals(meta, world.getBlockMetadata(x + 1, y, z), "Neighbor metadata changed");
        helper.assertTrue(world.setBlockToAir(x + 1, y, z), "Guard leaked past construction");
        helper.succeed();
    }

    @GameTest(template = "ebf")
    public static void locateStall(GameTestHelper helper) {
        TestPos missing = helper.pos("energy_hatch");
        helper.setBlock(missing, Blocks.air);
        var controller = (ISurvivalConstructable) helper.gtnh()
            .gtTile(helper.pos("controller"))
            .getMetaTileEntity();
        var emptySource = ISurvivalBuildEnvironment
            .create((filter, simulate, count) -> Collections.emptyMap(), helper.spawnFakePlayer("StalledBuilder"));
        GameTestAssertException stall = helper.assertThrows(
            GameTestAssertException.class,
            () -> OverlappingPieceRetry.build(
                helper,
                emptySource,
                source -> controller.survivalConstruct(new ItemStack(Blocks.stone), 128, source)));
        helper.assertEquals(helper.absolute(missing), stall.getPos(), "Stall position");
        helper.succeed();
    }
}
