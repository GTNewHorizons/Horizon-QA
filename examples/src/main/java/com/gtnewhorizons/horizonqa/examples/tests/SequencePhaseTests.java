package com.gtnewhorizons.horizonqa.examples.tests;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TickCallbackHandle;
import com.gtnewhorizons.horizonqa.api.annotation.BeforeBatch;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

/** Exercises the ordering of sequence steps, per-tick callbacks and timeout evaluation. */
@GameTestHolder(ExamplesMod.MODID)
public class SequencePhaseTests {

    private SequencePhaseTests() {}

    /** Registers an empty setup hook alongside other holders in the default batch. */
    @BeforeBatch("")
    public static void setup() {}

    /**
     * Checks that START precedes END on each of two successive server ticks.
     *
     * @param helper test context that schedules and observes server ticks
     */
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

    /**
     * Checks that an unqualified execution step follows the START action in the same tick.
     *
     * @param helper test context that schedules and observes server ticks
     */
    @GameTest(timeoutTicks = 20)
    public static void defaultExecuteRunsAtEnd(GameTestHelper helper) {
        List<String> events = new ArrayList<>();
        helper.startSequence()
            .thenExecuteAtStart(() -> events.add("start"))
            .thenExecute(() -> {
                events.add("end");
                helper.assertIterableEquals(Arrays.asList("start", "end"), events);
            })
            .thenSucceed();
    }

    /**
     * Expects sequence construction to reject a START step scheduled after END on the same tick.
     *
     * @param helper test context that schedules and observes server ticks
     */
    @GameTest(timeoutTicks = 20, required = false)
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

    /**
     * Uses a one-tick idle interval to schedule START actions on successive ticks.
     *
     * @param helper test context that schedules and observes server ticks
     */
    @GameTest(timeoutTicks = 20)
    public static void idleCreatesRealBoundary(GameTestHelper helper) {
        List<String> events = new ArrayList<>();
        helper.startSequence()
            .thenExecuteAtStart(() -> events.add("a"))
            .thenIdle(1)
            .thenExecuteAtStart(() -> events.add("b"))
            .thenExecute(() -> { helper.assertIterableEquals(Arrays.asList("a", "b"), events); })
            .thenSucceed();
    }

    /**
     * Schedules success at the final allowed END phase, before the runner checks the deadline.
     *
     * @param helper test context that schedules and observes server ticks
     */
    @GameTest(timeoutTicks = 5)
    public static void boundarySequenceRunsBeforeTimeout(GameTestHelper helper) {
        helper.startSequence()
            .thenIdle(5)
            .thenSucceed();
    }

    /**
     * Checks that the per-tick observer sees all five ticks before success at the deadline.
     *
     * @param helper test context that schedules and observes server ticks
     */
    @GameTest(timeoutTicks = 5)
    public static void succeedAtTimeoutObservesFinalTick(GameTestHelper helper) {
        final int[] observedTicks = { 0 };
        helper.onEachTick("observe every allowed tick", () -> observedTicks[0]++);
        helper.startSequence()
            .thenIdle(5)
            .thenExecute(() -> helper.assertEquals(5, observedTicks[0], "Expected final tick to be observed"));
        helper.succeedAtTimeout();
    }

    /**
     * Checks when enabling and disabling take effect and verifies that removal is permanent.
     *
     * @param helper test context that schedules and observes server ticks
     */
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
