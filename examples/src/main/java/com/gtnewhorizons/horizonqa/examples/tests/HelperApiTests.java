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

/** Demonstrates world interaction, inventory assertions and diagnostics in server-side GameTests. */
@GameTestHolder(ExamplesMod.MODID)
public class HelperApiTests {

    private HelperApiTests() {}

    /** Registers a setup hook shared by all holders in the unnamed batch. */
    @BeforeBatch("")
    public static void setup() {}

    /**
     * Distinguishes the block placed at the test origin from a different block type.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 20)
    public static void blockPlaceAndAssert(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.diamond_block);
        helper.assertBlockPresent(Blocks.diamond_block, 0, 0, 0);
        helper.assertBlockAbsent(Blocks.stone, 0, 0, 0);
        helper.succeed();
    }

    /**
     * Checks that destroying a placed iron block removes it from the test origin.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 20)
    public static void blockDestroyAndAssert(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.iron_block);
        helper.destroyBlock(0, 0, 0);
        helper.assertBlockAbsent(Blocks.iron_block, 0, 0, 0);
        helper.succeed();
    }

    /**
     * Uses metadata to distinguish red wool from other colors of the same block.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 20)
    public static void blockMetaAssert(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.wool, 14);
        helper.assertBlockPresent(Blocks.wool, 14, 0, 0, 0);
        helper.succeed();
    }

    /**
     * Inserts five diamonds and checks the inventory without choosing a slot.
     *
     * @param helper test context with access to the world and cell origin
     */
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

    /**
     * Checks that the first stack inserted into an empty chest occupies slot zero.
     *
     * @param helper test context with access to the world and cell origin
     */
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

    /**
     * Counts diamonds across two slots, then verifies that clearing both brings the total to zero.
     *
     * @param helper test context with access to the world and cell origin
     */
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

    /**
     * Compares a tagged stack with its copy using the item equality assertion.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 20)
    public static void itemStackEqualityIncludesNbt(GameTestHelper helper) {
        ItemStack expected = new ItemStack(Items.diamond, 3, 0);
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setString("source", "example");
        expected.setTagCompound(nbt);

        helper.assertItemEqual(expected, expected.copy(), "Crafting output mismatch");
        helper.succeed();
    }

    /**
     * Extracts all ten gold ingots and checks the entire chest for leftover items.
     *
     * @param helper test context with access to the world and cell origin
     */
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

    /**
     * Uses the same test-local position for placing a chest and finding its tile entity.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 20)
    public static void tileEntityPresent(GameTestHelper helper) {
        TestPos chest = TestPos.at(0, 0, 0);
        helper.setBlock(chest, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> helper.assertTileEntityPresent(chest))
            .thenSucceed();
    }

    /**
     * Matches the chest's NBT identifier while leaving unrelated fields unspecified.
     *
     * @param helper test context with access to the world and cell origin
     */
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

    /**
     * Checks that the chest's NBT snapshot includes its tile identifier.
     *
     * @param helper test context with access to the world and cell origin
     */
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

    /**
     * Applies a neighboring redstone signal and checks that the stone block receives power.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 30)
    public static void redstoneInput(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.stone);
        helper.setRedstoneInput(1, 0, 0, 15);
        helper.startSequence()
            .thenIdle(2)
            .thenExecute(() -> helper.assertRedstonePower(0, 0, 0, 1))
            .thenSucceed();
    }

    /**
     * Disables random ticks, requests clear weather and checks that the world clock reads noon.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 20)
    public static void fixWorldTimeAndWeather(GameTestHelper helper) {
        helper.disableRandomTicks();
        helper.fixWorldTime(6000L);
        helper.setWeather(Weather.CLEAR);

        long time = helper.getWorld()
            .getWorldTime();
        if (time != 6000L) {
            helper.fail("World time was not set to 6000");
        }
        helper.succeed();
    }

    /**
     * Changes a chest's custom name through NBT and reads it back from the tile.
     *
     * @param helper test context with access to the world and cell origin
     */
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

    /**
     * Checks that an ordinary test world rejects a lab session before setup or mob cleanup can run.
     *
     * @param helper ordinary test world outside a manual laboratory
     */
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

    /**
     * Obtains a server-side player for interactions that require a player identity.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 20)
    public static void fakePlayerSpawn(GameTestHelper helper) {
        FakePlayer player = helper.spawnFakePlayer("GameTestBot");
        if (player == null) {
            helper.fail("spawnFakePlayer returned null");
        }
        helper.succeed();
    }

    /**
     * Demonstrates an empty-handed lever interaction through a fake player.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 20)
    public static void fakePlayerRightClick(GameTestHelper helper) {
        helper.setBlock(0, 0, 0, Blocks.lever);
        FakePlayer player = helper.spawnFakePlayer("ClickBot");
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> helper.simulateRightClick(0, 0, 0, player, null))
            .thenIdle(1)
            .thenSucceed();
    }

    /**
     * Waits for the first iron ingot to reach the chest through the hopper's normal transfer logic.
     *
     * @param helper test context with access to the world and cell origin
     */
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

    /**
     * Saves per-slot item counts as a {@code chest.csv} test artifact.
     *
     * @param helper test fixture that supplies the chest and artifact path
     * @throws IOException if the CSV file cannot be opened
     */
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

    /**
     * Leaves the success predicate false to demonstrate a timeout on an optional case.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(timeoutTicks = 5, required = false)
    public static void succeedWhenTimesOutAsHardFail(GameTestHelper helper) {
        helper.succeedWhen(() -> false);
    }

    /**
     * Intentionally fails a block assertion to display the expected stone at the failure position.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(required = false)
    public static void testGhostBlockDiff(GameTestHelper helper) {
        helper.assertBlockPresent(Blocks.stone, 0, 0, 0);
    }

    /**
     * Intentionally fails without an expected block to exercise the plain failure marker.
     *
     * @param helper test context with access to the world and cell origin
     */
    @GameTest(required = false)
    public static void testNoGhostBlockDiff(GameTestHelper helper) {
        helper.fail();
    }

    /**
     * Checks the chicken and the dropped spawn egg at their separate fixture labels.
     *
     * @param helper test fixture with both entities restored from structure data
     */
    @GameTest(template = "chicken")
    public static void testChicken(GameTestHelper helper) {
        helper.assertEntityCount(EntityChicken.class, 1, "chicken");
        EntityItem droppedItem = helper.assertEntityPresent(EntityItem.class, "dropped_item");
        helper.assertItemEqual(new ItemStack(Items.spawn_egg, 1, 93), droppedItem.getEntityItem());
        helper.succeed();
    }
}
