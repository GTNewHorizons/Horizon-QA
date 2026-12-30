package com.gtnewhorizons.horizonqa.examples.tests;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.AfterBatch;
import com.gtnewhorizons.horizonqa.api.annotation.BeforeBatch;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

/** Demonstrates immediate and scheduled completion, runtime skips and deliberate optional failures. */
@GameTestHolder(ExamplesMod.MODID)
public class BasicTests {

    private BasicTests() {}

    /** Shows how to register a setup hook for the unnamed batch in a reported run. */
    @BeforeBatch("")
    public static void setupBatch() {}

    /** Pairs the unnamed batch's setup hook with its cleanup hook. */
    @AfterBatch("")
    public static void teardownBatch() {}

    /**
     * Completes a sequence after ten server ticks so the report includes an idle step.
     *
     * @param helper test fixture that schedules the sequence
     */
    @GameTest(timeoutTicks = 40)
    public static void simplePass(GameTestHelper helper) {
        helper.startSequence()
            .thenIdle(10)
            .thenSucceed();
    }

    /**
     * Deliberately fails a named step so the optional failure report identifies the action.
     *
     * @param helper test fixture that records the failed step
     */
    @GameTest(timeoutTicks = 20, required = false)
    public static void simpleFail(GameTestHelper helper) {
        helper.startSequence()
            .thenExecute("demonstrate sequence failure context", () -> helper.fail("Intentional failure"))
            .thenSucceed();
    }

    /**
     * Completes in the test body before the first counted server tick.
     *
     * @param helper test context for this case
     */
    @GameTest(timeoutTicks = 20)
    public static void immediatePass(GameTestHelper helper) {
        helper.succeed();
    }

    /**
     * Demonstrates that an unmet assumption skips the case and stops the method immediately.
     *
     * @param helper test context for this case
     */
    @GameTest(timeoutTicks = 20)
    public static void runtimeAssumptionSkip(GameTestHelper helper) {
        helper.assumeTrue(false, "Example-only runtime capability is unavailable");
        throw new AssertionError("A failed assumption must abort the test method");
    }

    /**
     * Intentionally leaves the case unfinished to demonstrate an optional timeout.
     *
     * @param helper test fixture left pending until the deadline
     */
    @GameTest(timeoutTicks = 10, required = false)
    public static void timeoutTest(GameTestHelper helper) {}
}
