package com.gtnewhorizons.horizonqa.examples.tests;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.api.FailureDiagnostic;
import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.event.RecipeAborted;
import com.gtnewhorizons.horizonqa.api.event.RecipeFinished;
import com.gtnewhorizons.horizonqa.api.event.TestEvent;
import com.gtnewhorizons.horizonqa.api.event.WarpFinished;
import com.gtnewhorizons.horizonqa.api.gt.ItemMatcher;
import com.gtnewhorizons.horizonqa.api.gt.Multiblock;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.recipe.metadata.PurificationPlantBaseChanceKey;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.common.items.IDMetaTool01;
import gregtech.common.items.MetaGeneratedTool01;
import gregtech.common.tileentities.machines.multi.MTEConcreteBackfiller1;
import gregtech.common.tileentities.machines.multi.purification.MTEPurificationPlant;
import gregtech.common.tileentities.machines.multi.purification.MTEPurificationUnitFlocculation;
import gregtech.common.tileentities.machines.multi.turbines.MTELargeTurbineSteam;

@GameTestHolder(ExamplesMod.MODID)
public class RunRecipeTests {

    private static final int DURATION = 200;

    private RunRecipeTests() {}

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void failsWhenNothingStarts(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 0, 300);
        GameTestAssertException failure = helper.assertThrows(GameTestAssertException.class, () -> ebf.runRecipe(10));
        helper.assertFalse(ebf.isProcessing());
        String message = failure.getMessage();
        helper.assertTrue(message.contains("never started processing") && message.contains("started=false"), message);
        helper.assertTrue(message.contains("last progress=unavailable") && message.contains("maintenance"), message);
        assertWarp(helper, 10, "timeout");
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void reportsMissingMaintenanceAtStartup(GameTestHelper helper) {
        Multiblock ebf = formedFurnace(helper);
        GameTestAssertException failure = helper.assertThrows(GameTestAssertException.class, () -> ebf.runRecipe(10));
        String message = failure.getMessage();
        helper.assertTrue(message.contains("started=false") && message.contains("no_repair"), message);
        assertWarp(helper, 10, "timeout");
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void failsWhileStillProcessing(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, 300);
        GameTestAssertException failure = helper.assertThrows(GameTestAssertException.class, () -> ebf.runRecipe(10));
        helper.assertTrue(ebf.isProcessing(), "Expected an active recipe at the deadline");
        helper.assertTrue(ebf.progress() > 0, "Expected the recipe to have made progress");
        helper.assertEquals(helper.absolute("controller"), failure.getPos());
        String message = failure.getMessage();
        helper.assertTrue(message.contains("still active") && message.contains("started=true"), message);
        helper.assertTrue(
            message.contains("10 simulated ticks") && message.contains(ebf.progress() + "/" + DURATION),
            message);
        assertActiveTimeout(helper, failure, 10, ebf.progress());
        assertWarp(helper, 10, "timeout");
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void completesOnLastTick(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, 300);
        int remaining = ticksToCompletion(helper, ebf);
        ebf.runRecipe(remaining);
        assertWarp(helper, remaining, "predicate");
        helper.assertFalse(ebf.isProcessing());
        ebf.outputs()
            .assertContains(Materials.Gold.getIngots(1));
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void failsOneTickShort(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, 300);
        int budget = ticksToCompletion(helper, ebf) - 1;
        helper.assertThrows(GameTestAssertException.class, () -> ebf.runRecipe(budget));
        assertWarp(helper, budget, "timeout");
        helper.assertTrue(ebf.isProcessing());
        helper.assertEquals(DURATION - 1L, ebf.progress());
        ebf.runRecipe(1);
        assertWarp(helper, 1, "predicate");
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void waitsForBackToBackRecipes(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 2, 500);
        int budget = ticksToCompletion(helper, ebf) + DURATION;
        ebf.runRecipe(budget);
        assertWarp(helper, budget, "predicate");
        assertRecipeEvents(helper, 2, null);
        helper.assertFalse(ebf.isProcessing());
        ebf.outputs()
            .assertContains(
                ItemMatcher.of(Materials.Gold.getIngots(1))
                    .count(2));
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void rejectsWatchedHatch(GameTestHelper helper) {
        formedFurnace(helper);
        TestPos hatch = helper.absolute("energy_hatch");
        helper.assertThrows(
            IllegalArgumentException.class,
            () -> helper.gtnh()
                .fastForwardTicks(5, Collections.singletonList(hatch)));
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void duplicateWatchReportsEachFinishOnce(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 2, 500);
        int budget = ticksToCompletion(helper, ebf) + DURATION;
        TestPos controller = helper.absolute("controller");
        helper.gtnh()
            .fastForwardTicks(budget, Arrays.asList(controller, controller));
        assertWarp(helper, budget, "completed");
        assertRecipeEvents(helper, 2, null);
        helper.assertFalse(ebf.isProcessing());
        ebf.outputs()
            .assertContains(
                ItemMatcher.of(Materials.Gold.getIngots(1))
                    .count(2));
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void secondRecipeDoesNotExtendBudget(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 2, 500);
        int budget = ticksToCompletion(helper, ebf);
        GameTestAssertException failure = helper
            .assertThrows(GameTestAssertException.class, () -> ebf.runRecipe(budget));
        assertWarp(helper, budget, "timeout");
        helper.assertTrue(ebf.isProcessing(), "Expected the second recipe to start immediately");
        helper.assertEquals(0, ebf.progress());
        assertActiveTimeout(helper, failure, budget, 0);
        helper.assertTrue(
            failure.getMessage()
                .contains("last progress=0/" + DURATION),
            failure.getMessage());
        ebf.outputs()
            .assertContains(Materials.Gold.getIngots(1));
        helper.succeed();
    }

    private static void assertActiveTimeout(GameTestHelper helper, GameTestAssertException failure, int elapsed,
        int progress) {
        FailureDiagnostic diagnostic = failure.diagnostic();
        if (diagnostic == null) throw failure;
        helper.assertEquals(helper.pos("controller"), diagnostic.position());
        helper.assertEquals(
            new FailureDiagnostic.MachineTimeout(true, elapsed, progress, DURATION),
            diagnostic.details());
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void failsOnPowerLoss(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, 10);
        assertPowerLoss(helper, ebf, 300, 0);
        ebf.outputs()
            .assertEmpty();
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void failsOnLastTickPowerLoss(GameTestHelper helper) {
        Multiblock ebf = unpoweredOnLastTick(helper);
        assertPowerLoss(helper, ebf, 1, 0);
        assertWarp(helper, 1, "predicate");
        ebf.outputs()
            .assertEmpty();
        helper.succeed();
    }

    private static Multiblock unpoweredOnLastTick(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, DURATION - 1);
        helper.gtnh()
            .fastForwardTicks(ticksToCompletion(helper, ebf) - 1);
        helper.assertEquals(DURATION - 1L, ebf.progress());
        IGregTechTileEntity hatch = helper.gtnh()
            .gtTile(helper.pos("energy_hatch"));
        hatch.decreaseStoredEnergyUnits(hatch.getStoredEU(), false);
        return ebf;
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void reenableAfterPowerLoss(GameTestHelper helper) {
        assertReenabledAfterPowerLoss(helper, furnace(helper, 1, 10), 300);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void reenableAfterLastTickPowerLoss(GameTestHelper helper) {
        assertReenabledAfterPowerLoss(helper, unpoweredOnLastTick(helper), 1);
    }

    private static void assertReenabledAfterPowerLoss(GameTestHelper helper, Multiblock ebf, int budget) {
        var gtnh = helper.gtnh();
        var tile = gtnh.gtTile(helper.pos("controller"));
        var controller = gtnh.multiBlockController(helper.pos("controller"));
        controller.setPowerfailEventCreationStatus(false);
        GameTestAssertException failure = runWithTrigger(helper, ebf, budget, helper.pos("after_controller"), () -> {
            if (tile.wasShutdown()) {
                helper.assertEquals(ShutDownReasonRegistry.POWER_LOSS, tile.getLastShutDownReason());
                controller.enableWorking();
            }
        });
        helper.assertFalse(tile.wasShutdown(), "Expected the trigger to clear the shutdown flag");
        helper.assertFalse(ebf.isProcessing());
        helper.assertTrue(
            failure.getMessage()
                .contains("power_loss"),
            failure.getMessage());
        assertRecipeEvents(helper, 0, "power_loss");
        ebf.outputs()
            .assertEmpty();
        helper.succeed();
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void stopAndReenableBetweenObservations(GameTestHelper helper) {
        interruptBeforeCompletion(helper, DURATION, DURATION / 4, 0);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void stopBeforeFinalTick(GameTestHelper helper) {
        interruptBeforeCompletion(helper, DURATION, DURATION - 1, 0);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void stopBeforeSecondFinalTick(GameTestHelper helper) {
        interruptBeforeCompletion(helper, DURATION, DURATION - 1, 1);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void interruptOneTickRecipe(GameTestHelper helper) {
        interruptBeforeCompletion(helper, 1, 0, 0);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void interruptSecondOneTickRecipe(GameTestHelper helper) {
        interruptBeforeCompletion(helper, 1, 0, 1);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void earlierTileInterruptsBeforeFinalTick(GameTestHelper helper) {
        interruptBeforeCompletion(helper, DURATION, DURATION - 1, 0, helper.pos("before_controller"), false);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void restartDoesNotHideEarlierInterruption(GameTestHelper helper) {
        interruptBeforeCompletion(helper, DURATION, DURATION / 4, 0, helper.pos("before_controller"), true);
    }

    /** Two cycles produce two ingots, but the trace sees only one transition back to idle. */
    @GameTest(template = "ebf", batch = "run_recipe")
    public static void completesTwoOneTickRecipes(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, 10, 1);
        helper.assertEquals(1, ticksToCompletion(helper, ebf));
        ebf.inputBus(0)
            .insert(Materials.Lead.getDust(1));
        ebf.runRecipe(2);
        assertWarp(helper, 2, "predicate");
        assertFinishedDurations(helper, 1);
        ebf.outputs()
            .assertContains(
                ItemMatcher.of(Materials.Gold.getIngots(1))
                    .count(2));
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void oneTickThenLongRecipe(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, 300, 1);
        var gtnh = helper.gtnh();
        gtnh.withTestRecipe(
            ebf,
            GTValues.RA.stdBuilder()
                .itemInputs(Materials.Tin.getDust(1))
                .itemOutputs(Materials.Gold.getIngots(1))
                .duration(DURATION)
                .eut(TierEU.EV));

        helper.assertEquals(1, ticksToCompletion(helper, ebf));
        ebf.inputBus(0)
            .insert(Materials.Tin.getDust(1));
        ebf.runRecipe(1 + DURATION);
        assertWarp(helper, 1 + DURATION, "predicate");
        helper.assertFalse(ebf.isProcessing());
        helper.assertEquals(
            2L,
            gtnh.adapter()
                .getRecipesDone(gtnh.multiBlockController(helper.pos("controller"))));
        ebf.outputs()
            .assertContains(
                ItemMatcher.of(Materials.Gold.getIngots(1))
                    .count(2));
        assertFinishedDurations(helper, 1, DURATION);
        helper.succeed();
    }

    private static void assertFinishedDurations(GameTestHelper helper, Integer... expected) {
        if (!HorizonQAProperties.eventsEnabled()) return;
        List<Integer> durations = new ArrayList<>();
        for (TestEvent event : helper.getRecorder()
            .snapshot()) {
            if (event instanceof RecipeFinished finish) durations.add(finish.durationTicks());
            helper.assertFalse(event instanceof RecipeAborted);
        }
        helper.assertEquals(Arrays.asList(expected), durations);
    }

    private static void interruptBeforeCompletion(GameTestHelper helper, int duration, int progress, int completed) {
        interruptBeforeCompletion(helper, duration, progress, completed, helper.pos("after_controller"), false);
    }

    private static void interruptBeforeCompletion(GameTestHelper helper, int duration, int progress, int completed,
        TestPos trigger, boolean expectRestart) {
        Multiblock ebf = furnace(helper, expectRestart ? 2 : 1, 500, duration);
        if (completed > 0) {
            ticksToCompletion(helper, ebf);
            ebf.inputBus(0)
                .insert(Materials.Lead.getDust(1));
        }
        var gtnh = helper.gtnh();
        var controller = gtnh.multiBlockController(helper.pos("controller"));
        var tile = gtnh.gtTile(helper.pos("controller"));
        var gt = gtnh.adapter();
        controller.setPowerfailEventCreationStatus(false);
        boolean[] interrupted = { false };
        GameTestAssertException failure = runWithTrigger(helper, ebf, 500, trigger, () -> {
            if (interrupted[0]) return;
            if (ebf.isProcessing() && gt.getRecipesDone(controller) == completed && ebf.progress() == progress) {
                interrupted[0] = true;
                controller.stopMachine(ShutDownReasonRegistry.POWER_LOSS);
                helper.assertTrue(tile.wasShutdown());
                controller.enableWorking();
            }
        });
        helper.assertTrue(interrupted[0]);
        helper.assertNull(failure.diagnostic());
        String message = failure.getMessage();
        helper.assertTrue(
            message.contains("stopped early") && message.contains("last progress=" + progress + "/" + duration),
            message);
        helper.assertFalse(tile.wasShutdown());
        helper.assertEquals(expectRestart, ebf.isProcessing());
        if (expectRestart) helper.assertEquals(0, ebf.progress());
        helper.assertEquals((long) completed, gt.getRecipesDone(controller));
        RecipeAborted abort = assertRecipeEvents(
            helper,
            duration == 1 ? 0 : completed,
            gt.getCheckRecipeResultId(controller));
        if (abort != null) {
            helper.assertEquals(progress, abort.progressAtAbort());
            helper.assertEquals(duration, abort.maxProgress());
        }
        if (completed == 0) ebf.outputs()
            .assertEmpty();
        else ebf.outputs()
            .assertContains(
                ItemMatcher.of(Materials.Gold.getIngots(1))
                    .count(completed));
        helper.succeed();
    }

    @GameTest(template = "ebf", batch = "run_recipe")
    public static void firstCompletionDoesNotHideSecondAbort(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 2, DURATION + 10);
        assertPowerLoss(helper, ebf, 500, 1);
        ebf.outputs()
            .assertContains(
                ItemMatcher.of(Materials.Gold.getIngots(1))
                    .count(1));
        helper.succeed();
    }

    private static void assertPowerLoss(GameTestHelper helper, Multiblock ebf, int budget, int completed) {
        helper.gtnh()
            .multiBlockController(helper.pos("controller"))
            .setPowerfailEventCreationStatus(false);
        GameTestAssertException failure = helper
            .assertThrows(GameTestAssertException.class, () -> ebf.runRecipe(budget));
        helper.assertFalse(ebf.isProcessing());
        String message = failure.getMessage();
        helper.assertTrue(message.contains("power_loss") && message.contains("started=true"), message);
        helper.assertNull(failure.diagnostic());
        assertRecipeEvents(helper, completed, "power_loss");
    }

    private static RecipeAborted assertRecipeEvents(GameTestHelper helper, int completed, String expectedAbort) {
        if (!HorizonQAProperties.eventsEnabled()) return null;
        int finishes = 0;
        RecipeAborted aborted = null;
        for (TestEvent event : helper.getRecorder()
            .snapshot()) {
            if (event instanceof RecipeFinished) finishes++;
            if (event instanceof RecipeAborted abort) {
                helper.assertNull(aborted);
                helper.assertEquals(completed, finishes);
                helper.assertEquals(expectedAbort, abort.reason());
                aborted = abort;
            }
        }
        helper.assertEquals(completed, finishes);
        if (expectedAbort == null) helper.assertNull(aborted);
        else helper.assertNotNull(aborted);
        return aborted;
    }

    @GameTest(template = "backfiller", batch = "run_recipe")
    public static void backfillerShutsDownAfterCompletingJob(GameTestHelper helper) {
        IGregTechTileEntity tile = placeMachine(
            helper,
            "controller",
            ItemList.ConcreteBackfiller1,
            ForgeDirection.NORTH);
        MTEConcreteBackfiller1 machine = (MTEConcreteBackfiller1) tile.getMetaTileEntity();
        machine.construct(new ItemStack(Blocks.stone), false);
        placeMachine(helper, "maintenance_hatch", ItemList.Hatch_Maintenance, ForgeDirection.NORTH);
        IGregTechTileEntity energy = placeMachine(
            helper,
            "energy_hatch",
            ItemList.Hatch_Energy_MV,
            ForgeDirection.NORTH);
        energy.increaseStoredEnergyUnits(energy.getEUCapacity(), true);
        placeMachine(helper, "input_hatch", ItemList.Hatch_Input_MV, ForgeDirection.WEST);
        tile.setInventorySlotContents(1, GTModHandler.getIC2Item("miningPipe", 4));

        Multiblock backfiller = helper.gtnh()
            .withWarpRange(7)
            .multiblock(helper.pos("controller"));
        backfiller.assertFormed();
        backfiller.fixMaintenance();
        backfiller.energyHatch(0)
            .supply(TierEU.MV, 1, 400);
        backfiller.runRecipe(400);

        helper.assertFalse(backfiller.isProcessing());
        helper.assertTrue(tile.wasShutdown());
        helper.assertEquals(
            2L,
            helper.gtnh()
                .adapter()
                .getRecipesDone(machine));
        assertRecipeEvents(helper, 2, null);
        helper.succeed();
    }

    private static IGregTechTileEntity placeMachine(GameTestHelper helper, String label, ItemList machine,
        ForgeDirection facing) {
        short id = (short) machine.get(1)
            .getItemDamage();
        helper.setBlock(label, GregTechAPI.sBlockMachines, GregTechAPI.METATILEENTITIES[id].getTileEntityBaseType());
        IGregTechTileEntity tile = helper.gtnh()
            .gtTile(helper.pos(label));
        tile.setInitialValuesAsNBT(null, id);
        tile.setFrontFacing(facing);
        return tile;
    }

    @GameTest(template = "purification_plant", batch = "run_recipe")
    public static void plantRestartsWithoutCountingRecipes(GameTestHelper helper) {
        IGregTechTileEntity tile = placeMachine(
            helper,
            "controller",
            ItemList.Machine_Multi_PurificationPlant,
            ForgeDirection.NORTH);
        MTEPurificationPlant machine = (MTEPurificationPlant) tile.getMetaTileEntity();
        machine.construct(new ItemStack(Blocks.stone), false);
        placeMachine(helper, "maintenance_hatch", ItemList.Hatch_Maintenance, ForgeDirection.NORTH);
        placeMachine(helper, "energy_hatch", ItemList.Hatch_Energy_MV, ForgeDirection.NORTH);

        var gtnh = helper.gtnh();
        Multiblock plant = gtnh.withWarpRange(7)
            .multiblock(helper.pos("controller"));
        plant.assertFormed();
        plant.fixMaintenance();
        int budget = ticksToCompletion(helper, plant);
        helper.assertThrows(GameTestAssertException.class, () -> plant.runRecipe(budget));
        helper.assertTrue(plant.isProcessing());
        helper.assertEquals(0, plant.progress());
        helper.assertEquals(
            0L,
            gtnh.adapter()
                .getRecipesDone(machine));
        assertWarp(helper, budget, "timeout");
        assertRecipeEvents(helper, 1, null);
        helper.succeed();
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void plantTicksBeforeUnit(GameTestHelper helper) {
        runLinkedUnit(helper, ForgeDirection.NORTH, 1);
    }

    /** Rotating the fixture reverses the order in which the plant and unit tick during a warp. */
    @GameTest(template = "linked_purification", batch = "linked_purification", rotation = 2)
    public static void unitTicksBeforePlant(GameTestHelper helper) {
        runLinkedUnit(helper, ForgeDirection.SOUTH, 1);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void chainedPlantTicksBeforeUnit(GameTestHelper helper) {
        runLinkedUnit(helper, ForgeDirection.NORTH, 2);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification", rotation = 2)
    public static void chainedUnitTicksBeforePlant(GameTestHelper helper) {
        runLinkedUnit(helper, ForgeDirection.SOUTH, 2);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void watchPlantAndUnitInRequestOrder(GameTestHelper helper) {
        Multiblock unit = linkedUnit(helper, ForgeDirection.NORTH, 2);
        TestPos controller = helper.absolute("controller");
        TestPos plant = helper.absolute("plant");
        int budget = ticksToCompletion(helper, unit) + MTEPurificationPlant.CYCLE_TIME_TICKS;
        helper.gtnh()
            .fastForwardTicks(budget, Arrays.asList(controller, plant, controller));
        assertWarp(helper, budget, "completed");
        assertFinishOrder(helper, Arrays.asList(controller, plant), 2);
        helper.assertFalse(unit.isProcessing());
        unit.outputHatch(0)
            .assertContains(GTModHandler.getDistilledWater(1400));
        helper.succeed();
    }

    private static void assertFinishOrder(GameTestHelper helper, List<TestPos> order, int cycles) {
        if (!HorizonQAProperties.eventsEnabled()) return;
        List<TestPos> expected = new ArrayList<>();
        for (int i = 0; i < cycles; i++) expected.addAll(order);
        List<TestPos> finished = new ArrayList<>();
        for (TestEvent event : helper.getRecorder()
            .snapshot()) {
            if (event instanceof RecipeFinished finish) finished.add(finish.controller());
            helper.assertFalse(event instanceof RecipeAborted);
        }
        helper.assertEquals(expected, finished);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void relinkOnLastTick(GameTestHelper helper) {
        relinkUnit(helper, RelinkTiming.BEFORE_BOTH, 1, false);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void watchChainedRelinkOnLastTick(GameTestHelper helper) {
        relinkUnit(helper, RelinkTiming.BEFORE_BOTH, 2, true);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void relinkToPlantOneTickAhead(GameTestHelper helper) {
        relinkUnit(helper, RelinkTiming.ONE_TICK_AHEAD, 1, false);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void relinkBetweenPlantUpdates(GameTestHelper helper) {
        relinkUnit(helper, RelinkTiming.BETWEEN_UPDATES, 1, false);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void twoPlantsFinishInOneTick(GameTestHelper helper) {
        relinkUnit(helper, RelinkTiming.BETWEEN_UPDATES, 2, false);
    }

    @GameTest(template = "linked_purification", batch = "linked_purification")
    public static void relinkStartsThirdCycleAtZero(GameTestHelper helper) {
        relinkUnit(helper, RelinkTiming.BETWEEN_UPDATES, 3, false);
    }

    private enum RelinkTiming {
        BEFORE_BOTH,
        ONE_TICK_AHEAD,
        BETWEEN_UPDATES
    }

    private static void relinkUnit(GameTestHelper helper, RelinkTiming timing, int cycles, boolean directWatch) {
        var gtnh = helper.gtnh()
            .withWarpRange(17);
        var otherTile = placePlant(helper, ForgeDirection.NORTH, cycles, "other_");
        var other = gtnh.multiblock(helper.pos("other_plant"));
        if (timing == RelinkTiming.ONE_TICK_AHEAD) waitForStart(helper, other);
        Multiblock target = linkedUnit(helper, ForgeDirection.NORTH, cycles);
        waitForStart(helper, target);
        helper.assertEquals(timing == RelinkTiming.ONE_TICK_AHEAD ? 1 : 0, other.progress());
        // The first plant can start the second cycle just before the new plant finishes it.
        boolean between = timing == RelinkTiming.BETWEEN_UPDATES;
        int plantCycles = between && cycles > 1 ? cycles - 1 : cycles;
        int remaining = plantCycles * MTEPurificationPlant.CYCLE_TIME_TICKS - other.progress();
        // The two plants tick in the opposite order from the requested trace.
        TestPos unit = helper.absolute("controller");
        List<TestPos> order = directWatch
            ? Arrays.asList(unit, helper.absolute("other_plant"), helper.absolute("plant"))
            : Collections.singletonList(unit);
        boolean[] relinked = { false };
        withTrigger(helper, helper.pos(between ? "between_plants" : "relink_trigger"), () -> {
            if (relinked[0] || other.progress() != MTEPurificationPlant.CYCLE_TIME_TICKS - 1) return;
            if (between) {
                helper.assertEquals(cycles > 1, target.isProcessing());
                helper.assertEquals(0, target.progress());
            } else {
                long lead = timing == RelinkTiming.ONE_TICK_AHEAD ? 1L : 0L;
                helper.assertEquals(other.progress() - lead, target.progress());
            }
            linkUnit(helper, otherTile);
            relinked[0] = true;
        }, () -> {
            if (directWatch) {
                helper.gtnh()
                    .fastForwardTicks(remaining, order);
            } else {
                target.runRecipe(remaining);
            }
        });
        helper.assertTrue(relinked[0]);
        assertWarp(helper, remaining, directWatch ? "completed" : "predicate");
        helper.assertFalse(target.isProcessing());
        target.outputHatch(0)
            .assertContains(GTModHandler.getDistilledWater(700L * cycles));
        assertFinishOrder(helper, order, cycles);
        helper.succeed();
    }

    private static void runLinkedUnit(GameTestHelper helper, ForgeDirection facing, int cycles) {
        var gtnh = helper.gtnh();
        Multiblock target = linkedUnit(helper, facing, cycles);
        target.runRecipe(linkedBudget(cycles));
        helper.assertFalse(target.isProcessing());
        helper.assertTrue(
            gtnh.multiblock(helper.pos("plant"))
                .isProcessing());
        helper.assertEquals(
            0L,
            gtnh.adapter()
                .getRecipesDone(gtnh.multiBlockController(helper.pos("controller"))));
        assertRecipeEvents(helper, cycles, null);
        target.outputHatch(0)
            .assertContains(GTModHandler.getDistilledWater(700L * cycles));
        helper.succeed();
    }

    private static int linkedBudget(int cycles) {
        return cycles * MTEPurificationPlant.CYCLE_TIME_TICKS + 10;
    }

    private static IGregTechTileEntity placePlant(GameTestHelper helper, ForgeDirection facing, int cycles,
        String prefix) {
        var plantTile = placeMachine(helper, prefix + "plant", ItemList.Machine_Multi_PurificationPlant, facing);
        var plant = (MTEPurificationPlant) plantTile.getMetaTileEntity();
        plant.construct(new ItemStack(Blocks.stone), false);
        placeMachine(helper, prefix + "maintenance_hatch", ItemList.Hatch_Maintenance, facing);
        placeMachine(helper, prefix + "energy_hatch", ItemList.Hatch_Energy_UV, facing);
        var plantMachine = helper.gtnh()
            .multiblock(helper.pos(prefix + "plant"));
        plantMachine.assertFormed();
        plantMachine.fixMaintenance();
        plantMachine.energyHatch(0)
            .supply(TierEU.UV, 1, linkedBudget(cycles));
        return plantTile;
    }

    private static void linkUnit(GameTestHelper helper, IGregTechTileEntity plantTile) {
        var plant = (MTEPurificationPlant) plantTile.getMetaTileEntity();
        var tile = helper.gtnh()
            .gtTile(helper.pos("controller"));
        var unit = (MTEPurificationUnitFlocculation) tile.getMetaTileEntity();
        var player = helper.spawnFakePlayer("HqaPlantLink");
        int slot = player.inventory.currentItem;
        ItemStack held = player.inventory.getCurrentItem();
        try {
            player.inventory.mainInventory[slot] = ItemList.Tool_DataStick.get(1);
            plant.onLeftclick(plantTile, player);
            helper.assertTrue(unit.onRightclick(tile, player));
            helper.assertSame(plant, unit.getController());
        } finally {
            player.inventory.mainInventory[slot] = held;
        }
    }

    private static Multiblock linkedUnit(GameTestHelper helper, ForgeDirection facing, int cycles) {
        var gtnh = helper.gtnh()
            .withWarpRange(17);
        var plantTile = placePlant(helper, facing, cycles, "");
        var tile = placeMachine(helper, "controller", ItemList.Machine_Multi_PurificationUnitFlocculator, facing);
        var unit = (MTEPurificationUnitFlocculation) tile.getMetaTileEntity();
        unit.construct(new ItemStack(Blocks.stone), false);
        placeMachine(helper, "input_hatch", ItemList.Hatch_Input_EV, facing);
        placeMachine(helper, "output_hatch", ItemList.Hatch_Output_EV, facing);
        var target = gtnh.multiblock(helper.pos("controller"));
        target.assertFormed();
        target.fixMaintenance();
        linkUnit(helper, plantTile);

        gtnh.withTestRecipe(
            target,
            GTValues.RA.stdBuilder()
                .fluidInputs(Materials.Water.getFluid(1000))
                .fluidOutputs(GTModHandler.getDistilledWater(700))
                .metadata(PurificationPlantBaseChanceKey.INSTANCE, 100.0f)
                .duration(MTEPurificationPlant.CYCLE_TIME_TICKS)
                .eut(TierEU.RECIPE_ZPM));
        target.inputHatch(0)
            .fill(Materials.Water.getFluid(1000L * cycles));
        return target;
    }

    @GameTest(template = "steam_turbine", batch = "run_recipe")
    public static void turbineReportsOneFinishWhenIdle(GameTestHelper helper) {
        var tile = placeMachine(helper, "controller", ItemList.SteamTurbine, ForgeDirection.NORTH);
        MTELargeTurbineSteam turbine = (MTELargeTurbineSteam) tile.getMetaTileEntity();
        turbine.construct(new ItemStack(Blocks.stone), false);
        placeMachine(helper, "maintenance_hatch", ItemList.Hatch_Maintenance, ForgeDirection.WEST);
        placeMachine(helper, "steam_input", ItemList.Hatch_Input_EV, ForgeDirection.EAST);
        placeMachine(helper, "water_output", ItemList.Hatch_Output_EV, ForgeDirection.WEST);
        placeMachine(helper, "dynamo", ItemList.Hatch_Dynamo_EV, ForgeDirection.SOUTH);
        tile.setInventorySlotContents(
            1,
            MetaGeneratedTool01.INSTANCE
                .getToolWithStats(IDMetaTool01.TURBINE_LARGE.ID, 1, Materials.Steel, Materials.Steel, null));

        var gtnh = helper.gtnh();
        Multiblock machine = gtnh.withWarpRange(4)
            .multiblock(helper.pos("controller"));
        machine.assertFormed();
        machine.fixMaintenance();
        machine.inputHatch(0)
            .fill(Materials.Steam.getGas(64000));
        machine.runRecipe();
        helper.assertFalse(machine.isProcessing());
        helper.assertTrue(
            gtnh.adapter()
                .getRecipesDone(turbine) > 1,
            "Expected multiple one-tick cycles");
        assertFinishedDurations(helper, 1);
        helper.succeed();
    }

    @GameTest(template = "steam_turbine", batch = "run_recipe")
    public static void warpLeavesSleepingMachinesAlone(GameTestHelper helper) {
        var muffler = placeMachine(helper, "controller", ItemList.Hatch_Muffler_LV, ForgeDirection.UP);
        // GregTech takes a muffler hatch off the tick list after 100 ticks.
        helper.gtnh()
            .fastForwardTicks(250);
        helper.assertTrue(muffler.isTickDisabled());
        helper.assertEquals(100L, muffler.getTimer());
        helper.succeed();
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void removeControllerDuringWarp(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, 300);
        assertInterrupted(helper, ebf, () -> helper.destroyBlock("controller"), "lost its controller");
        helper.assertBlockPresent(Blocks.air, "controller");
        helper.succeed();
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void replaceControllerDuringWarp(GameTestHelper helper) {
        Multiblock ebf = furnace(helper, 1, 300);
        IGregTechTileEntity controller = helper.gtnh()
            .gtTile(helper.pos("controller"));
        short bus = (short) helper.gtnh()
            .gtTile(helper.pos("input_bus"))
            .getMetaTileID();
        assertInterrupted(helper, ebf, () -> controller.setInitialValuesAsNBT(null, bus), "lost its controller");
        helper.assertInstanceOf(
            MTEHatchInputBus.class,
            helper.gtnh()
                .metaTileEntity(helper.pos("controller")));
        helper.succeed();
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void shutdownWithoutReasonDuringSecondCycleIsAnAbort(GameTestHelper helper) {
        interruptSecondCycle(helper, 1, ShutDownReasonRegistry.NONE);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void abortAsSecondRecipeStarts(GameTestHelper helper) {
        interruptSecondCycle(helper, 0, ShutDownReasonRegistry.NONE);
    }

    @GameTest(template = "ebf_with_triggers", batch = "run_recipe")
    public static void powerLossAsSecondRecipeStarts(GameTestHelper helper) {
        interruptSecondCycle(helper, 0, ShutDownReasonRegistry.POWER_LOSS);
    }

    private static void interruptSecondCycle(GameTestHelper helper, int progress, ShutDownReason reason) {
        Multiblock ebf = furnace(helper, 2, 500);
        var gtnh = helper.gtnh();
        var controller = gtnh.multiBlockController(helper.pos("controller"));
        controller.setPowerfailEventCreationStatus(false);
        GameTestAssertException failure = assertInterrupted(helper, ebf, () -> {
            if (gtnh.adapter()
                .getRecipesDone(controller) == 1 && ebf.progress() == progress) {
                controller.stopMachine(reason);
            }
        }, "aborted processing (" + reason.getKey());
        helper.assertEquals(
            reason.wasCritical(),
            failure.getMessage()
                .contains(", critical"));
        helper.assertTrue(
            failure.getMessage()
                .contains("last progress=" + progress + "/" + DURATION),
            failure.getMessage());
        RecipeAborted abort = assertRecipeEvents(helper, 1, reason.getKey());
        if (abort != null) {
            helper.assertEquals(progress, abort.progressAtAbort());
            helper.assertEquals(DURATION, abort.maxProgress());
        }
        ebf.outputs()
            .assertContains(
                ItemMatcher.of(Materials.Gold.getIngots(1))
                    .count(1));
        helper.succeed();
    }

    private static GameTestAssertException assertInterrupted(GameTestHelper helper, Multiblock ebf, Runnable interrupt,
        String reason) {
        ticksToCompletion(helper, ebf);
        GameTestAssertException failure = runWithTrigger(
            helper,
            ebf,
            300,
            helper.pos("after_controller"),
            () -> { if (ebf.isProcessing()) interrupt.run(); });
        String message = failure.getMessage();
        helper.assertTrue(message.contains(reason) && message.contains("started=true"), message);
        helper.assertNull(failure.diagnostic());
        return failure;
    }

    private static GameTestAssertException runWithTrigger(GameTestHelper helper, Multiblock ebf, int budget,
        TestPos trigger, Runnable interrupt) {
        return helper.assertThrows(
            GameTestAssertException.class,
            () -> withTrigger(helper, trigger, interrupt, () -> ebf.runRecipe(budget)));
    }

    private static void withTrigger(GameTestHelper helper, TestPos trigger, Runnable onTick, Runnable run) {
        // Only GT tiles tick inside a synchronous warp. Keep the trigger outside the machine during rescans.
        TestPos abs = helper.absolute(trigger);
        helper.assertBlockPresent(Blocks.air, trigger);
        try {
            helper.setBlock(trigger, GregTechAPI.sBlockMachines);
            helper.getWorld()
                .setTileEntity(abs.x(), abs.y(), abs.z(), new BaseMetaPipeEntity() {

                    @Override
                    public void updateEntityProfiled() {
                        onTick.run();
                    }
                });
            run.run();
        } finally {
            helper.destroyBlock(trigger);
        }
    }

    private static void waitForStart(GameTestHelper helper, Multiblock machine) {
        var gtnh = helper.gtnh();
        for (int tick = 0; tick < 10 && !machine.isProcessing(); tick++) {
            gtnh.fastForwardTicks(1);
        }
        helper.assertTrue(machine.isProcessing(), "Expected the machine to start within 10 ticks");
    }

    private static int ticksToCompletion(GameTestHelper helper, Multiblock machine) {
        waitForStart(helper, machine);
        var gtnh = helper.gtnh();
        var controller = gtnh.multiBlockController(helper.pos("controller"));
        return gtnh.adapter()
            .getMaxProgressTime(controller) - machine.progress();
    }

    private static void assertWarp(GameTestHelper helper, int ticks, String reason) {
        if (!HorizonQAProperties.eventsEnabled()) return;
        List<TestEvent> events = helper.getRecorder()
            .snapshot();
        WarpFinished warp = helper.assertInstanceOf(WarpFinished.class, events.get(events.size() - 1));
        helper.assertEquals(ticks, warp.simulatedTicks());
        helper.assertEquals(reason, warp.stopReason());
    }

    private static Multiblock formedFurnace(GameTestHelper helper) {
        // Keep warps inside the fixture so other furnaces cannot start before their own tests.
        Multiblock ebf = helper.gtnh()
            .withWarpRange(3)
            .multiblock(helper.pos("controller"));
        ebf.assertFormed();
        return ebf;
    }

    private static Multiblock furnace(GameTestHelper helper, int inputs, int supplyTicks) {
        return furnace(helper, inputs, supplyTicks, DURATION);
    }

    private static Multiblock furnace(GameTestHelper helper, int inputs, int supplyTicks, int duration) {
        Multiblock ebf = formedFurnace(helper);
        ebf.fixMaintenance();
        helper.gtnh()
            .withTestRecipe(
                ebf,
                GTValues.RA.stdBuilder()
                    .itemInputs(Materials.Lead.getDust(1))
                    .itemOutputs(Materials.Gold.getIngots(1))
                    .duration(duration)
                    .eut(TierEU.EV));
        if (inputs > 0) ebf.inputBus(0)
            .insert(Materials.Lead.getDust(inputs));
        ebf.energyHatch(0)
            .supply(TierEU.EV, 1, supplyTicks);
        return ebf;
    }
}
