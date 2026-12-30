package com.gtnewhorizons.horizonqa.examples.tests;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.horizonqa.api.GameTestArguments;
import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.annotation.MethodSource;
import com.gtnewhorizons.horizonqa.api.gt.GTNHGameTestHelper;
import com.gtnewhorizons.horizonqa.api.gt.MaintenanceType;
import com.gtnewhorizons.horizonqa.api.gt.Multiblock;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.GTRecipeBuilder;

/** The two {@code testTitaniumSmelting} IDs are historical. Both recipes produce nickel aluminide. */
@GameTestHolder(ExamplesMod.MODID)
public class GTNHExampleTests {

    private GTNHExampleTests() {}

    @GameTest(template = "ebf", timeoutTicks = 1500, batch = "gtnh")
    public static void testTitaniumSmelting(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        Multiblock ebf = gtnh.multiblock(helper.pos("controller"));
        ebf.assertFormed();
        ebf.fixMaintenance();
        ebf.inputBus(0)
            .insert(Materials.Nickel.getDust(1), Materials.Aluminium.getDust(3))
            .programmedCircuit(0);
        ebf.energyHatch(0)
            .supply(TierEU.EV, 1, 900);
        ebf.runRecipe();
        ebf.outputs()
            .assertContains(Materials.NickelAluminide.getIngots(4));
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "gtnh")
    public static void busContentsAreSummedMinimums(GameTestHelper helper) {
        Multiblock ebf = helper.gtnh()
            .multiblock(helper.pos("controller"));
        ebf.assertFormed();
        ebf.outputBus(0)
            .setSlot(0, Materials.Gold.getIngots(1))
            .setSlot(1, Materials.Gold.getIngots(2));
        ebf.outputBus(0)
            .assertContains(Materials.Gold.getIngots(3));
        ebf.outputs()
            .assertContains(Materials.Gold.getIngots(3));
        helper.assertThrows(
            GameTestAssertException.class,
            () -> ebf.outputBus(0)
                .assertContains(Materials.Gold.getIngots(4)));
        helper.assertThrows(
            GameTestAssertException.class,
            () -> ebf.outputs()
                .assertContains(Materials.Gold.getIngots(4)));
        helper.assertThrows(
            IllegalArgumentException.class,
            () -> ebf.outputs()
                .assertContains(new ItemStack(Items.apple, 0)));
        helper.succeed();
    }

    @GameTest(template = "ebf", timeoutTicks = 1500, batch = "gtnh")
    public static void testTitaniumSmeltingImperative(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();

        TestPos controller = helper.pos("controller");
        TestPos energyHatch = helper.pos("energy_hatch");
        TestPos inputBus = helper.pos("input_bus");
        TestPos outputBus = helper.pos("output_bus");

        gtnh.assertMachineFormed(controller);
        gtnh.fixAllMaintenanceIssues(controller);

        helper.insertItem(inputBus, Materials.Nickel.getDust(1));
        helper.insertItem(inputBus, Materials.Aluminium.getDust(3));
        gtnh.insertProgrammedCircuit(inputBus, 0);

        gtnh.supplyEU(energyHatch, TierEU.EV, 1, 900);
        gtnh.runUntilMachineIdle(controller, 1500);

        gtnh.assertItemInBus(outputBus, Materials.NickelAluminide.getIngots(4));

        helper.succeed();
    }

    @GameTest(template = "ebf", timeoutTicks = 20, batch = "gtnh")
    public static void maintenanceGatesRecipeEvenWithFullSupply(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        Multiblock ebf = gtnh.multiblock(helper.pos("controller"));

        ebf.assertFormed();
        ebf.inputBus(0)
            .insert(Materials.Nickel.getDust(1), Materials.Aluminium.getDust(3))
            .programmedCircuit(0);
        ebf.energyHatch(0)
            .supply(TierEU.EV, 1, 20);

        gtnh.assertMachineHasIssues(
            helper.pos("controller"),
            MaintenanceType.WRENCH,
            MaintenanceType.SCREWDRIVER,
            MaintenanceType.SOFT_MALLET,
            MaintenanceType.HARD_HAMMER,
            MaintenanceType.SOLDERING_TOOL,
            MaintenanceType.CROWBAR);

        gtnh.fastForwardTicks(20);
        helper.assertFalse(ebf.isProcessing(), "Maintenance issues should prevent the recipe from starting");
        helper.succeed();
    }

    @GameTest(template = "ebf", timeoutTicks = 20, batch = "gtnh", required = false)
    public static void testMaintenanceIssueDetection(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        TestPos controller = helper.pos("controller");

        gtnh.assertMachineFormed(controller);
        gtnh.assertMachineHasIssues(controller, MaintenanceType.WRENCH);

        helper.succeed();
    }

    @GameTest(template = "ebf", timeoutTicks = 20, batch = "gtnh")
    public static void testEnergyHatchAcceptsEU(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        TestPos energyHatch = helper.pos("energy_hatch");

        gtnh.supplyEU(energyHatch, 512, 1, 100);
        gtnh.fastForwardTicks(100);
        gtnh.assertEUStored(energyHatch, 1);

        helper.succeed();
    }

    /** Cases run side by side, at least two of them in the same grid row. Each may only see its own time-warp. */
    @GameTest(template = "ebf", timeoutTicks = 40, batch = "warp_isolation")
    @MethodSource("warpTicks")
    public static void warpStaysInsideOwnCell(GameTestHelper helper, int warpTick) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        IGregTechTileEntity tile = gtnh.gtTile(helper.pos("controller"));
        long[] age = { tile.getTimer() };
        helper.onEachTick("one machine tick per server tick", () -> {
            long now = tile.getTimer();
            if (now - age[0] > 1) helper.fail("Another test advanced this machine by " + (now - age[0]) + " ticks");
            age[0] = now;
        });
        helper.startSequence()
            .thenIdle(warpTick)
            .thenExecute(() -> {
                gtnh.fastForwardTicks(100);
                age[0] = tile.getTimer();
            });
        helper.succeedAtTimeout();
    }

    public static List<GameTestArguments> warpTicks() {
        return Arrays.asList(
            GameTestArguments.named("first", 10),
            GameTestArguments.named("second", 20),
            GameTestArguments.named("third", 30));
    }

    @GameTest(timeoutTicks = 20, batch = "gtnh")
    public static void missingMachineFailsInsteadOfPassing(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        TestPos air = TestPos.at(0, 0, 0);
        helper.assertThrows(GameTestAssertException.class, () -> gtnh.runUntilMachineIdle(air, 1));
        helper.assertThrows(GameTestAssertException.class, () -> gtnh.supplyEU(air, TierEU.LV, 1, 1));
        helper.assertThrows(
            IllegalArgumentException.class,
            () -> gtnh.fastForwardTicks(1, Collections.singletonList(helper.absolute(0, 0, 0))));
        helper.succeed();
    }

    @GameTest(template = "ebf", timeoutTicks = 20, batch = "gtnh")
    public static void testFluidHatchFillAndAssert(GameTestHelper helper) {
        Multiblock ebf = helper.gtnh()
            .multiblock(helper.pos("controller"));
        ebf.assertFormed();

        ebf.inputHatch(0)
            .fill("nitrogen", 2000)
            .assertContains("nitrogen", 2000);
        IllegalArgumentException failure = helper.assertThrows(
            IllegalArgumentException.class,
            () -> ebf.inputHatch(0)
                .assertContains("missing_fluid", 1));
        helper.assertEquals("Unknown fluid registry name: missing_fluid", failure.getMessage());

        helper.succeed();
    }

    @GameTest(template = "ebf", timeoutTicks = 1500, batch = "gtnh")
    public static void testSyntheticRecipe(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        Multiblock ebf = gtnh.multiblock(helper.pos("controller"));
        ebf.assertFormed();
        ebf.fixMaintenance();

        GTRecipeBuilder synthetic = GTValues.RA.stdBuilder()
            .itemInputs(Materials.Lead.getDust(1))
            .itemOutputs(Materials.Gold.getIngots(1))
            .duration(200)
            .eut(TierEU.EV);

        gtnh.withTestRecipe(ebf, synthetic);
        ebf.inputBus(0)
            .insert(Materials.Lead.getDust(1));
        ebf.energyHatch(0)
            .supply(TierEU.EV, 1, 300);
        ebf.runRecipe();
        ebf.outputs()
            .assertContains(Materials.Gold.getIngots(1));

        helper.succeed();
    }

    @GameTest(template = "ebf", timeoutTicks = 1500, batch = "gtnh")
    public static void testParallelHelper(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        Multiblock ebf = gtnh.multiblock(helper.pos("controller"));
        ebf.assertFormed();
        ebf.fixMaintenance();

        GTRecipeBuilder synthetic = GTValues.RA.stdBuilder()
            .itemInputs(Materials.Lead.getDust(1))
            .itemOutputs(Materials.Gold.getIngots(1))
            .duration(10)
            .eut(TierEU.LV);

        gtnh.withTestRecipe(ebf, synthetic);
        ebf.inputBus(0)
            .insert(Materials.Lead.getDust(8));
        ebf.energyHatch(0)
            .supply(TierEU.EV, 1, 300);
        ebf.runRecipe();
        ebf.outputs()
            .assertContains(Materials.Gold.getIngots(1));

        helper.succeed();
    }

    @GameTest(template = "distillation_tower_4", timeoutTicks = 1500, batch = "gtnh")
    public static void testDistillationTowerOutputRouting(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        Multiblock dt = gtnh.multiblock(helper.pos("controller"));
        dt.assertFormed();
        dt.fixMaintenance();

        GTRecipeBuilder synthetic = GTValues.RA.stdBuilder()
            .fluidInputs(Materials.Helium.getGas(120))
            .fluidOutputs(
                Materials.Oxygen.getGas(1000),
                Materials.Hydrogen.getGas(2000),
                Materials.Nitrogen.getGas(500),
                Materials.Helium.getGas(500))
            .duration(200)
            .eut(TierEU.EV);

        gtnh.withTestRecipe(dt, synthetic);
        dt.inputHatch(0)
            .fill("helium", 120);
        dt.energyHatch(0)
            .supply(TierEU.EV, 1, 300);
        dt.runRecipe();

        dt.outputHatch(0)
            .assertContains(Materials.Oxygen.getGas(1000));
        dt.outputHatch(1)
            .assertContains(Materials.Hydrogen.getGas(2000));
        dt.outputHatch(2)
            .assertContains(Materials.Nitrogen.getGas(500));
        dt.outputHatch(3)
            .assertContains(Materials.Helium.getGas(500));

        helper.succeed();
    }

    @GameTest(template = "ebf_no_coils", timeoutTicks = 60)
    public static void doesNotFormWithoutCoils(GameTestHelper helper) {
        Multiblock ebf = helper.gtnh()
            .multiblock(helper.pos("controller"));
        ebf.assertNeverForms("EBF formed without coils");
    }

    @GameTest(template = "cleanroom", timeoutTicks = 4600)
    public static void cleanroomEfficiencyClimbs(GameTestHelper helper) {
        Multiblock cleanroom = helper.gtnh()
            .multiblock(helper.pos("controller"));

        helper.succeedWhen(() -> cleanroom.getEfficiency() > 9000);
        helper.gtnh()
            .fastForwardTicks(4600);
    }
}
