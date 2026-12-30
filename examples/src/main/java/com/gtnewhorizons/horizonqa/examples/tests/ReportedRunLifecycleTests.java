package com.gtnewhorizons.horizonqa.examples.tests;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.AfterBatch;
import com.gtnewhorizons.horizonqa.api.annotation.BeforeBatch;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

/** Deliberately produces a reported-run infrastructure error to verify cleanup after partial batch setup. */
@GameTestHolder(ExamplesMod.MODID)
public class ReportedRunLifecycleTests {

    private static boolean batchMutation;

    private ReportedRunLifecycleTests() {}

    /** Sets shared state before the next setup hook fails. */
    @BeforeBatch("lifecycle_cleanup")
    public static void applyGlobalMutation() {
        batchMutation = true;
    }

    /** Intentionally aborts batch setup after the mutation so the runner must still perform cleanup. */
    @BeforeBatch("lifecycle_cleanup")
    public static void failSetupAfterMutation() {
        throw new AssertionError("Intentional before-hook failure verifies owed cleanup");
    }

    /** Clears the shared flag even when setup prevented every test in the batch from starting. */
    @AfterBatch("lifecycle_cleanup")
    public static void restoreGlobalMutation() {
        batchMutation = false;
    }

    /**
     * Fails if the runner enters the test body after the failed setup hook.
     *
     * @param helper unused unless the runner starts the blocked case
     */
    @GameTest(batch = "lifecycle_cleanup")
    public static void blockedByBeforeFailure(GameTestHelper helper) {
        helper.fail("A failed before-hook must block this test");
    }

    /**
     * Checks from the following batch that the failed batch's cleanup restored the shared flag.
     *
     * @param helper test context for the verification batch
     */
    @GameTest(batch = "lifecycle_verify")
    public static void cleanupWasRestored(GameTestHelper helper) {
        helper.assertFalse(batchMutation, "The prior batch's after-hook must restore its global mutation");
        helper.succeed();
    }
}
