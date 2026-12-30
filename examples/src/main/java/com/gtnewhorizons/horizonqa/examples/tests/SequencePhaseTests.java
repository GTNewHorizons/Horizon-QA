package com.gtnewhorizons.horizonqa.examples.tests;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TickCallbackHandle;
import com.gtnewhorizons.horizonqa.api.annotation.BeforeBatch;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

@GameTestHolder(ExamplesMod.MODID)
public class SequencePhaseTests {

    private SequencePhaseTests() {}

    @BeforeBatch("")
    public static void setup() {}

    /** Request the exact JVM descriptor used by mods compiled before the sequence API moved. */
    @GameTest(timeoutTicks = 10)
    @SuppressWarnings("deprecation")
    public static void legacySequenceBridge(GameTestHelper helper) throws Throwable {
        var start = MethodHandles.publicLookup()
            .findVirtual(
                GameTestHelper.class,
                "startSequence",
                MethodType.methodType(com.gtnewhorizons.horizonqa.internal.GameTestSequence.class));
        var sequence = (com.gtnewhorizons.horizonqa.internal.GameTestSequence) start.invokeExact(helper);
        helper.assertThrows(IllegalStateException.class, helper::startSequence);
        List<String> events = new ArrayList<>();
        sequence.thenExecuteAtStart(() -> events.add("start"))
            .thenExecute(() -> events.add("end"))
            .thenIdle(1)
            .thenWaitUntil(
                "check phase order",
                3,
                () -> helper.assertIterableEquals(Arrays.asList("start", "end"), events))
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void phaseOrder(GameTestHelper helper) {
        List<String> events = new ArrayList<>();
        helper.startSequence()
            .thenExecuteAtStart(() -> events.add("start-0"))
            .thenExecute(() -> events.add("end-0"))
            .thenIdle(1)
            .thenExecuteAtStart(() -> events.add("start-1"))
            .thenExecute(() -> {
                events.add("end-1");
                helper.assertIterableEquals(Arrays.asList("start-0", "end-0", "start-1", "end-1"), events);
            })
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 40)
    public static void waitsForTrueCondition(GameTestHelper helper) {
        ItemStack apple = new ItemStack(Items.apple);
        helper.setBlock(1, 1, 1, Blocks.chest);
        helper.setBlock(1, 2, 1, Blocks.hopper);
        helper.insertItem(1, 2, 1, apple);
        helper.startSequence()
            .thenWaitUntil("hopper empties into chest", 20, () -> helper.countItems(1, 1, 1, apple) == 1)
            .thenExecute(() -> helper.assertInventoryContains(1, 1, 1, apple))
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 20)
    public static void invalidOrderingThrows(GameTestHelper helper) {
        try {
            helper.startSequence()
                .thenExecuteAtEnd(() -> {})
                .thenExecuteAtStart(() -> {});
            helper.fail("Expected IllegalStateException for END->START at the same tick");
        } catch (IllegalStateException e) {
            helper.succeed();
        }
    }

    @GameTest(timeoutTicks = 5)
    public static void boundarySequenceRunsBeforeTimeout(GameTestHelper helper) {
        helper.startSequence()
            .thenIdle(5)
            .thenSucceed();
    }

    @GameTest(timeoutTicks = 5)
    public static void succeedAtTimeoutObservesFinalTick(GameTestHelper helper) {
        final int[] observedTicks = { 0 };
        helper.onEachTick("observe every allowed tick", () -> observedTicks[0]++);
        helper.startSequence()
            .thenIdle(5)
            .thenExecute(() -> helper.assertEquals(5, observedTicks[0], "Expected final tick to be observed"));
        helper.succeedAtTimeout();
    }

    @GameTest(timeoutTicks = 10)
    public static void scopedEachTickCallback(GameTestHelper helper) {
        final int[] observedTicks = { 0 };
        TickCallbackHandle callback = helper
            .onEachTickDisabled("count ticks inside the sequence window", () -> observedTicks[0]++);

        helper.startSequence()
            .thenExecuteAtStart("enable scoped callback", callback::enable)
            .thenExecute(
                "assert START enable affects the current tick",
                () -> helper.assertEquals(1, observedTicks[0], "START enable should affect this tick"))
            .thenIdle(1)
            .thenExecute("disable scoped callback at END", () -> {
                helper.assertEquals(2, observedTicks[0], "END disable should happen after this tick's callback");
                callback.disable();
            })
            .thenIdle(1)
            .thenExecute("re-enable scoped callback", () -> {
                helper.assertEquals(2, observedTicks[0], "Disabled callback should not run");
                callback.enable();
            })
            .thenIdle(1)
            .thenExecute("remove scoped callback", () -> {
                helper.assertEquals(3, observedTicks[0], "Re-enabled callback should resume");
                callback.remove();
            })
            .thenIdle(1)
            .thenExecute("assert removed callback stays removed", () -> {
                callback.enable();
                helper.assertEquals(3, observedTicks[0], "Removed callback should stay removed");
            })
            .thenSucceed();
    }
}
