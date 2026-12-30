package com.gtnewhorizons.horizonqa.examples.tests;

import java.io.IOException;
import java.io.PrintWriter;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.passive.EntityChicken;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.FakePlayer;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.ManualSession;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.Weather;
import com.gtnewhorizons.horizonqa.api.annotation.BeforeBatch;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

@GameTestHolder(ExamplesMod.MODID)
public class HelperApiTests {

    private HelperApiTests() {}

    @BeforeBatch("")
    public static void setup() {}

    @GameTest(timeoutTicks = 20)
    public static void blockPlaceAndAssert(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.diamond_block);
        helper.assertBlockPresent(Blocks.diamond_block, 0, 0, 0);
        helper.assertBlockAbsent(Blocks.stone, 0, 0, 0);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 20)
    public static void blockDestroyAndAssert(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.iron_block);
        helper.destroyBlock(0, 0, 0);
        helper.assertBlockAbsent(Blocks.iron_block, 0, 0, 0);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 20)
    public static void blockMetaAssert(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.wool, 14);
        helper.assertBlockPresent(Blocks.wool, 14, 0, 0, 0);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 20)
    public static void chestInsertAndAssert(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> {
                helper.insertItem(0, 0, 0, new ItemStack(Items.diamond, 5));
                helper.assertInventoryContains(0, 0, 0, new ItemStack(Items.diamond, 5));
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void chestSlotAssert(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> {
                helper.insertItem(0, 0, 0, new ItemStack(Items.iron_ingot, 3));
                helper.assertSlot(0, 0, 0, 0, new ItemStack(Items.iron_ingot, 3));
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void chestDirectSlotsAndExactCount(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> {
                ItemStack template = new ItemStack(Items.diamond);
                helper.setSlot(0, 0, 0, 0, new ItemStack(Items.diamond, 3));
                helper.setSlot(0, 0, 0, 1, new ItemStack(Items.diamond, 2));
                helper.assertEquals(5L, helper.countItems(0, 0, 0, template));
                helper.assertInventoryCount(0, 0, 0, template, 5);

                helper.clearSlot(0, 0, 0, 0);
                helper.clearSlot(0, 0, 0, 1);
                helper.assertInventoryCount(0, 0, 0, template, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void itemStackEqualityIncludesNbt(GameTestHelper helper) {
        ItemStack expected = new ItemStack(Items.diamond, 3, 0);
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setString("source", "example");
        expected.setTagCompound(nbt);

        helper.assertItemEqual(expected, expected.copy(), "Crafting output mismatch");
        helper.succeed();
    }

    @GameTest(timeoutTicks = 20)
    public static void chestExtractAndEmpty(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> {
                helper.insertItem(0, 0, 0, new ItemStack(Items.gold_ingot, 10));
                helper.extractItem(0, 0, 0, new ItemStack(Items.gold_ingot), 10);
                helper.assertInventoryEmpty(0, 0, 0);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void tileEntityPresent(GameTestHelper helper) {
        TestPos chest = TestPos.at(0, 0, 0);
        helper.setBlock(chest, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> helper.assertTileEntityPresent(chest))
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void tileNbtSubset(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> {
                NBTTagCompound expected = new NBTTagCompound();
                expected.setString("id", "Chest");
                helper.assertTileNBT(0, 0, 0, expected);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void getTileNbtReturnsDeepCopy(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> {
                NBTTagCompound nbt = helper.getTileNBT(0, 0, 0);
                if (!nbt.hasKey("id")) {
                    helper.fail("Expected 'id' key in TileEntity NBT copy");
                }
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 30)
    public static void redstoneInput(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.stone);
        helper.setRedstoneInput(1, 0, 0, 15);
        helper.startSequence()
            .thenIdle(2)
            .thenExecute(() -> helper.assertRedstonePower(0, 0, 0, 1))
            .thenSucceed();
    }

    /** World controls affect every test running at the same time, so they get their own batch. */
    @GameTest(timeoutTicks = 20, batch = "world_controls")
    public static void fixWorldTimeAndWeather(GameTestHelper helper) {
        helper.fixWorldTime(6000L);
        helper.assertEquals(
            6000L,
            helper.getWorld()
                .getWorldTime());

        helper.setWeather(Weather.THUNDER);
        helper.assertTrue(
            helper.getWorld()
                .isThundering());
        helper.setWeather(Weather.CLEAR);
        helper.assertFalse(
            helper.getWorld()
                .isRaining());
        helper.succeed();
    }

    /** Random ticks turn dry farmland to dirt. Without the control about 13 of these blocks would turn. */
    @GameTest(timeoutTicks = 260, batch = "world_controls")
    public static void farmlandSurvivesWithoutRandomTicks(GameTestHelper helper) {
        helper.disableRandomTicks();
        for (int i = 0; i < 75; i++) helper.setBlock(i % 5, i / 25 * 2, i / 5 % 5, Blocks.farmland);
        helper.startSequence()
            .thenIdle(240)
            .thenExecute(
                () -> {
                    for (int i = 0; i < 75; i++)
                        helper.assertBlockPresent(Blocks.farmland, i % 5, i / 25 * 2, i / 5 % 5);
                })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void setTileNbt(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> {
                NBTTagCompound nbt = helper.getTileNBT(0, 0, 0);
                nbt.setString("CustomName", "TestChest");
                helper.setTile(0, 0, 0, nbt);

                NBTTagCompound after = helper.getTileNBT(0, 0, 0);
                String name = after.getString("CustomName");
                if (!"TestChest".equals(name)) {
                    helper.fail("Custom name was not persisted: " + name);
                }
            })
            .thenSucceed();
    }

    /** An ordinary test world must be rejected before acquiring a runner or registering mob cleanup. */
    @GameTest(timeoutTicks = 20)
    public static void rejectManualSessionOutsideLab(GameTestHelper helper) {
        FakePlayer player = helper.spawnFakePlayer("LabVisitor");
        boolean spawn = helper.getWorld()
            .getGameRules()
            .getGameRuleBooleanValue("doMobSpawning");
        EntityChicken chicken = helper.spawnEntity(new EntityChicken(helper.getWorld()), 1, 1, 1);
        helper.afterTest(chicken::setDead);
        try (ManualSession ignored = ManualSession
            .open(helper.getWorld(), player, session -> helper.fail("Setup ran"))) {
            helper.fail("Opened a laboratory outside its scratch save");
        } catch (IllegalArgumentException expected) {
            helper.assertFalse(chicken.isDead);
            helper.assertTrue(
                spawn == helper.getWorld()
                    .getGameRules()
                    .getGameRuleBooleanValue("doMobSpawning"));
            helper.succeed();
        }
    }

    @GameTest(timeoutTicks = 20)
    public static void fakePlayersDoNotShareInventory(GameTestHelper helper) {
        helper.spawnFakePlayer("GameTestBot").inventory.setInventorySlotContents(0, new ItemStack(Items.diamond));
        helper.assertNull(helper.spawnFakePlayer("GameTestBot").inventory.getStackInSlot(0));
        helper.succeed();
    }

    @GameTest(timeoutTicks = 20)
    public static void fakePlayerRightClick(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.stone);
        helper.setBlock(0, 1, 0, Blocks.lever, 5);
        FakePlayer player = helper.spawnFakePlayer("ClickBot");
        helper.assertTrue(helper.simulateRightClick(0, 1, 0, player, null));
        helper.assertBlockPresent(Blocks.lever, 13, 0, 1, 0);
        helper.succeed();
    }

    @GameTest(timeoutTicks = 60)
    public static void hopperFillsChestBelow(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.setBlock(0, 1, 0, Blocks.hopper, 0);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> helper.insertItem(0, 1, 0, new ItemStack(Items.iron_ingot, 3)));
        helper.succeedWhen(() -> {
            TileEntity te = helper.getWorld()
                .getTileEntity(helper.getOriginX(), helper.getOriginY(), helper.getOriginZ());
            if (!(te instanceof IInventory inv)) return false;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack s = inv.getStackInSlot(i);
                if (s != null && s.getItem() == Items.iron_ingot) return true;
            }
            return false;
        });
    }

    @GameTest(timeoutTicks = 20)
    public static void keepsMeasurements(GameTestHelper helper) throws IOException {
        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.insertItem(0, 0, 0, new ItemStack(Items.diamond, 5));
        IInventory chest = (IInventory) helper.assertTileEntityPresent(0, 0, 0);
        try (PrintWriter csv = new PrintWriter(helper.artifact("chest.csv"), "UTF-8")) {
            csv.println("slot,items");
            for (int slot = 0; slot < chest.getSizeInventory(); slot++) {
                ItemStack stack = chest.getStackInSlot(slot);
                csv.println(slot + "," + (stack == null ? 0 : stack.stackSize));
            }
        }
        helper.succeed();
    }

    @GameTest(timeoutTicks = 5, required = false)
    public static void succeedWhenTimesOutAsHardFail(GameTestHelper helper) {
        helper.succeedWhen(() -> false);
    }

    @GameTest(required = false)
    public static void testGhostBlockDiff(GameTestHelper helper) {
        helper.assertBlockPresent(Blocks.stone, 0, 0, 0);
    }

    @GameTest(required = false)
    public static void testNoGhostBlockDiff(GameTestHelper helper) {
        helper.fail();
    }

    @GameTest(template = "chicken")
    public static void testChicken(GameTestHelper helper) {
        helper.assertEntityCount(EntityChicken.class, 1, "chicken");
        EntityItem droppedItem = helper.assertEntityPresent(EntityItem.class, "dropped_item");
        helper.assertItemEqual(new ItemStack(Items.spawn_egg, 1, 93), droppedItem.getEntityItem());
        helper.succeed();
    }
}
