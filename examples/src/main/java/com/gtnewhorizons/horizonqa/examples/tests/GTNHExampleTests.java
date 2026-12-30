package com.gtnewhorizons.horizonqa.examples.tests;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.gt.GTNHGameTestHelper;
import com.gtnewhorizons.horizonqa.api.gt.MaintenanceType;
import com.gtnewhorizons.horizonqa.api.gt.Multiblock;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTRecipeBuilder;

/** Exercises GregTech formation, maintenance, power and recipe output using exported machine fixtures. */
@GameTestHolder(ExamplesMod.MODID)
public class GTNHExampleTests {

    private GTNHExampleTests() {}

    /**
     * Runs the nickel aluminide recipe through the furnace's live bus and hatch lists.
     *
     * @param helper electric blast furnace fixture
     */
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

    /**
     * Uses labeled positions to supply the nickel aluminide recipe and inspect its output directly.
     *
     * @param helper electric blast furnace fixture
     */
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

    /**
     * Checks that all six maintenance faults remain after loading inputs and scheduling power.
     *
     * @param helper unrepaired furnace fixture
     */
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

        helper.succeed();
    }

    /**
     * Demonstrates checking a specific missing maintenance action on a formed machine.
     *
     * @param helper unrepaired furnace fixture
     */
    @GameTest(template = "ebf", timeoutTicks = 20, batch = "gtnh", required = false)
    public static void testMaintenanceIssueDetection(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        TestPos controller = helper.pos("controller");

        gtnh.assertMachineFormed(controller);
        gtnh.assertMachineHasIssues(controller, MaintenanceType.WRENCH);

        helper.succeed();
    }

    /**
     * Advances simulated ticks to deliver virtual EU and checks the hatch's stored energy.
     *
     * @param helper furnace fixture with a labeled energy hatch
     */
    @GameTest(template = "ebf", timeoutTicks = 20, batch = "gtnh")
    public static void testEnergyHatchAcceptsEU(GameTestHelper helper) {
        GTNHGameTestHelper gtnh = helper.gtnh();
        TestPos energyHatch = helper.pos("energy_hatch");

        gtnh.supplyEU(energyHatch, 512, 1, 100);
        gtnh.fastForwardTicks(100);
        gtnh.assertEUStored(energyHatch, 1);

        helper.succeed();
    }

    /**
     * Checks a nitrogen fill and the error raised for an unknown fluid registry name.
     *
     * @param helper furnace fixture with a fluid input hatch
     */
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

    /**
     * Runs a temporary lead-to-gold recipe through the furnace's normal recipe processing.
     *
     * @param helper electric blast furnace fixture
     */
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

    /**
     * Supplies eight batches of a low-voltage recipe and checks for gold in the output buses.
     *
     * @param helper electric blast furnace fixture
     */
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

    /**
     * Checks that each of four gases reaches its designated output hatch.
     *
     * @param helper four-output distillation tower fixture
     */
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

    /**
     * Forces a structure check and watches for unexpected formation through the final allowed tick.
     *
     * @param helper furnace fixture with its coils removed
     */
    @GameTest(template = "ebf_no_coils", timeoutTicks = 60)
    public static void doesNotFormWithoutCoils(GameTestHelper helper) {
        Multiblock ebf = helper.gtnh()
            .multiblock(helper.pos("controller"));
        ebf.assertNeverForms("EBF formed without coils");
    }

    /**
     * Advances the cleanroom in simulated time and waits for efficiency to exceed 90 percent.
     *
     * @param helper cleanroom fixture
     */
    @GameTest(template = "cleanroom", timeoutTicks = 4600)
    public static void cleanroomEfficiencyClimbs(GameTestHelper helper) {
        Multiblock cleanroom = helper.gtnh()
            .multiblock(helper.pos("controller"));

        helper.succeedWhen(() -> cleanroom.getEfficiency() > 9000);
        helper.gtnh()
            .fastForwardTicks(4600);
    }
}
