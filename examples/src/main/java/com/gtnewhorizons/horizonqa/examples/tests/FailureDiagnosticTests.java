package com.gtnewhorizons.horizonqa.examples.tests;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.horizonqa.api.FailureDiagnostic;
import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.gt.GTNHGameTestHelper;
import com.gtnewhorizons.horizonqa.api.gt.Multiblock;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;

/** Required checks of assertion facts and optional failures for inspecting the JSON and JUnit reports. */
@GameTestHolder(ExamplesMod.MODID)
public class FailureDiagnosticTests {

    private FailureDiagnosticTests() {}

    /**
     * Verify the label, metadata and nonzero count captured from a real inventory.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf")
    public static void verifyCountDetails(GameTestHelper helper) {
        TestPos output = helper.pos("output_bus");
        ItemStack dye = new ItemStack(Items.dye, 1, 4);
        helper.setSlot(output, 0, new ItemStack(Items.dye, 3, 4));
        FailureDiagnostic named = diagnostic(helper, () -> helper.assertInventoryCount("output_bus", dye, 2));
        helper.assertEquals(output, named.position());
        helper.assertEquals(
            new FailureDiagnostic.ItemCountMismatch("output_bus", "minecraft:dye", 4, 2, 3),
            named.details());

        FailureDiagnostic positional = diagnostic(helper, () -> helper.assertInventoryCount(output, dye, 2));
        helper.assertEquals(output, positional.position());
        helper.assertEquals(
            new FailureDiagnostic.ItemCountMismatch(null, "minecraft:dye", 4, 2, 3),
            positional.details());
        helper.succeed();
    }

    /**
     * Verify that a startup timeout leaves progress and duration unknown.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf")
    public static void verifyStartupDetails(GameTestHelper helper) {
        Multiblock furnace = prepareFurnace(helper);
        FailureDiagnostic initial = diagnostic(helper, () -> furnace.runRecipe(0));
        helper.assertEquals(new FailureDiagnostic.MachineTimeout(false, 0, null, null), initial.details());
        FailureDiagnostic idle = diagnostic(helper, () -> furnace.runRecipe(10));
        helper.assertEquals(helper.pos("controller"), idle.position());
        helper.assertEquals(new FailureDiagnostic.MachineTimeout(false, 10, null, null), idle.details());
        helper.succeed();
    }

    /**
     * Compare the timeout diagnostic with the furnace's current recipe progress and duration.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf")
    public static void verifyActiveDetails(GameTestHelper helper) {
        TestPos controller = helper.pos("controller");
        GTNHGameTestHelper gt = helper.gtnh();
        Multiblock furnace = prepareFurnace(helper);
        supplyRecipe(furnace, 10);
        FailureDiagnostic active = diagnostic(helper, () -> gt.runUntilMachineIdle(controller, 10));
        helper.assertEquals(controller, active.position());
        int duration = gt.adapter()
            .getMaxProgressTime(gt.metaTileEntity(controller));
        helper.assertTrue(duration > furnace.progress());
        helper.assertEquals(
            new FailureDiagnostic.MachineTimeout(true, 10, furnace.progress(), duration),
            active.details());
        FailureDiagnostic immediate = diagnostic(helper, () -> furnace.runRecipe(0));
        helper.assertEquals(
            new FailureDiagnostic.MachineTimeout(true, 0, furnace.progress(), duration),
            immediate.details());
        helper.succeed();
    }

    /**
     * An already active recipe can finish before the first post-tick observation.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf")
    public static void activeRecipeFinishesInOneRemainingTick(GameTestHelper helper) {
        Multiblock furnace = furnaceOnLastTick(helper);
        furnace.energyHatch(0)
            .supply(TierEU.EV, 1, 1);
        furnace.runRecipe(1);
        helper.assertFalse(furnace.isProcessing(), "The recipe should have completed on its final tick");
        helper.assertInventoryCount("output_bus", Materials.NickelAluminide.getIngots(1), 4);
        helper.succeed();
    }

    /**
     * Power loss on the same tick must preserve its own failure cause.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf")
    public static void activeRecipeLosesPowerOnLastTick(GameTestHelper helper) {
        Multiblock furnace = furnaceOnLastTick(helper);
        GTNHGameTestHelper gt = helper.gtnh();
        gt.multiBlockController(helper.pos("controller"))
            .setPowerfailEventCreationStatus(false);
        var hatch = gt.gtTile(helper.pos("energy_hatch"));
        hatch.decreaseStoredEnergyUnits(hatch.getStoredEU(), false);
        GameTestAssertException failure = helper
            .assertThrows(GameTestAssertException.class, () -> furnace.runRecipe(1));
        helper.assertTrue(
            failure.getMessage()
                .contains("power_loss"),
            failure.getMessage());
        helper.assertNull(failure.diagnostic());
        furnace.outputs()
            .assertEmpty();
        helper.succeed();
    }

    private static Multiblock furnaceOnLastTick(GameTestHelper helper) {
        GTNHGameTestHelper gt = helper.gtnh();
        Multiblock furnace = prepareFurnace(helper);
        supplyRecipe(furnace, 1);
        for (int tick = 0; tick < 100 && !furnace.isProcessing(); tick++) {
            gt.fastForwardTicks(1);
        }
        helper.assertTrue(furnace.isProcessing(), "Expected an active recipe before runRecipe");
        int duration = gt.adapter()
            .getMaxProgressTime(gt.metaTileEntity(helper.pos("controller")));
        int advance = duration - furnace.progress() - 1;
        if (advance > 0) {
            furnace.energyHatch(0)
                .supply(TierEU.EV, 1, advance);
            gt.fastForwardTicks(advance);
        }
        helper.assertEquals(duration - 1L, furnace.progress());
        return furnace;
    }

    private static FailureDiagnostic diagnostic(GameTestHelper helper, Runnable action) {
        GameTestAssertException failure = helper.assertThrows(GameTestAssertException.class, action);
        FailureDiagnostic diagnostic = failure.diagnostic();
        if (diagnostic == null) throw failure;
        return diagnostic;
    }

    /**
     * The diagnostic identifies both the output label and the sequence step.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf", required = false)
    public static void countByLabel(GameTestHelper helper) {
        helper.startSequence()
            .thenExecute(
                "check output",
                () -> helper.assertInventoryCount("output_bus", new ItemStack(Items.iron_ingot), 4))
            .thenSucceed();
    }

    /**
     * Passing the resolved coordinates leaves the target label absent.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf", required = false)
    public static void countByPosition(GameTestHelper helper) {
        TestPos output = helper.pos("output_bus");
        helper.assertInventoryCount(output.x(), output.y(), output.z(), new ItemStack(Items.dye, 1, 4), 2);
        helper.succeed();
    }

    /**
     * A furnace without inputs has no recipe duration or progress to report.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf", required = false)
    public static void neverStarted(GameTestHelper helper) {
        prepareFurnace(helper).runRecipe(10);
        helper.succeed();
    }

    /**
     * A short deadline exposes the progress of a real nickel aluminide recipe.
     *
     * @param helper test fixture
     */
    @GameTest(template = "ebf", required = false)
    public static void stillRunning(GameTestHelper helper) {
        supplyRecipe(prepareFurnace(helper), 10);
        helper.gtnh()
            .runUntilMachineIdle(helper.pos("controller"), 10);
        helper.succeed();
    }

    private static Multiblock prepareFurnace(GameTestHelper helper) {
        Multiblock furnace = helper.gtnh()
            .withWarpRange(3)
            .multiblock(helper.pos("controller"));
        furnace.assertFormed();
        furnace.fixMaintenance();
        return furnace;
    }

    private static void supplyRecipe(Multiblock furnace, int ticks) {
        furnace.inputBus(0)
            .insert(Materials.Nickel.getDust(1), Materials.Aluminium.getDust(3))
            .programmedCircuit(0);
        furnace.energyHatch(0)
            .supply(TierEU.EV, 1, ticks);
    }
}
