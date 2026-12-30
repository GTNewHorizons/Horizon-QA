package com.gtnewhorizons.horizonqa.examples.tests;

import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;

import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;
import com.gtnewhorizons.horizonqa.internal.ConstructionGuard;
import com.gtnewhorizons.horizonqa.internal.TestCell;

/** Exercise the world hooks inside a real test cell so even a failed guard cannot damage another test. */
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
}
