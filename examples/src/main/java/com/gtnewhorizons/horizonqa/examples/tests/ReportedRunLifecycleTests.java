package com.gtnewhorizons.horizonqa.examples.tests;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.AfterBatch;
import com.gtnewhorizons.horizonqa.api.annotation.BeforeBatch;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;
import com.gtnewhorizons.horizonqa.internal.GameTestRunner;

/**
 * Setup fails deliberately after mutating shared state. The next batch checks that cleanup
 * still ran even though the first batch never entered a test body.
 */
@GameTestHolder(ExamplesMod.MODID)
public class ReportedRunLifecycleTests {

    private static boolean batchMutation;

    private ReportedRunLifecycleTests() {}

    @BeforeBatch("lifecycle_cleanup")
    public static void applyGlobalMutation() {
        batchMutation = true;
    }

    @BeforeBatch("lifecycle_cleanup")
    public static void failSetupAfterMutation() {
        throw new AssertionError("Intentional before-hook failure verifies owed cleanup");
    }

    @AfterBatch("lifecycle_cleanup")
    public static void restoreGlobalMutation() {
        batchMutation = false;
    }

    @GameTest(batch = "lifecycle_cleanup")
    public static void blockedByBeforeFailure(GameTestHelper helper) {
        helper.assumeTrue(GameTestRunner.isBatchActive(), "Requires a reported run with batch hooks");
        helper.fail("A failed before-hook must block this test");
    }

    @GameTest(batch = "lifecycle_verify")
    public static void cleanupWasRestored(GameTestHelper helper) {
        helper.assumeTrue(GameTestRunner.isBatchActive(), "Requires a reported run with batch hooks");
        helper.assertFalse(batchMutation, "The prior batch's after-hook must restore its global mutation");
        helper.succeed();
    }

    /** CI runs this alone and expects the server process to exit with 2. */
    @GameTest(batch = "server_crash")
    public static void crashServer(GameTestHelper helper) {
        helper.assumeTrue(Boolean.getBoolean("horizonqaexamples.crashServer"), "Crashes the server on purpose");
        TestPos pos = helper.absolute(new TestPos(0, 1, 0));
        helper.getWorld()
            .spawnEntityInWorld(
                new EntityItem(helper.getWorld(), pos.x(), pos.y(), pos.z(), new ItemStack(Items.apple)) {

                    @Override
                    public void onUpdate() {
                        throw new IllegalStateException("Intentional server crash");
                    }
                });
        helper.startSequence()
            .thenIdle(20)
            .thenSucceed();
    }
}
