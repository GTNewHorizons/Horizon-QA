package com.gtnewhorizons.horizonqa.examples.tests;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.MultiplayerScenario;
import com.gtnewhorizons.horizonqa.api.MultiplayerTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

/** Exercises player and inventory restoration after failed, timed-out and successful multiplayer actions. */
@GameTestHolder(ExamplesMod.MODID)
public final class MultiplayerCleanupTests {

    static final String WAIT_FOR_CLOSE = "horizonqaexamples:waitForClose";

    private MultiplayerCleanupTests() {}

    /**
     * Deliberately asks the reader to confirm an empty chest after the apple arrived.
     *
     * @param helper two-player chest fixture with restoration checks
     */
    @GameTest(template = "multiplayer_chest", timeoutTicks = 800, required = false)
    public static void failedAssertion(GameTestHelper helper) {
        MultiplayerScenario scenario = open(helper);
        scenario.act(scenario.client(1), MultiplayerChestTests.SEES_EMPTY_CHEST)
            .succeed();
    }

    /**
     * Lets a client action exceed its step budget to exercise cleanup with work still pending.
     *
     * @param helper two-player chest fixture with restoration checks
     */
    @GameTest(template = "multiplayer_chest", timeoutTicks = 800, required = false)
    public static void pendingAtTimeout(GameTestHelper helper) {
        MultiplayerScenario scenario = open(helper);
        scenario.act(scenario.client(1), WAIT_FOR_CLOSE, "", 20)
            .succeed();
    }

    /**
     * Repeats the transfer with the same players and checks their restored poses and the writer's slot.
     *
     * @param helper two-player chest fixture with restoration checks
     */
    @GameTest(template = "multiplayer_chest", timeoutTicks = 800)
    public static void reusePlayers(GameTestHelper helper) {
        open(helper).succeed();
    }

    private static MultiplayerScenario open(GameTestHelper helper) {
        helper.assumeTrue(MultiplayerTest.isEnabled(), "Requires the multiplayer launcher");
        MultiplayerScenario scenario = MultiplayerTest.scenario(helper);
        EntityPlayerMP writer = scenario.client(0);
        EntityPlayerMP reader = scenario.client(1);
        ItemStack original = ItemStack.copyItemStack(writer.inventory.getStackInSlot(0));
        Runnable checkWriter = checkPose(writer);
        Runnable checkReader = checkPose(reader);
        MultiplayerChestTests.depositApple(helper, scenario);
        return scenario.server("verify both players after restoration", () -> {
            helper.afterTest(
                () -> helper.assertTrue(ItemStack.areItemStacksEqual(original, writer.inventory.getStackInSlot(0))));
            helper.afterTest(checkWriter);
            helper.afterTest(checkReader);
        });
    }

    private static Runnable checkPose(EntityPlayerMP player) {
        double x = player.posX;
        double y = player.posY;
        double z = player.posZ;
        float yaw = player.rotationYaw;
        float pitch = player.rotationPitch;
        return () -> {
            if (player.posX != x || player.posY != y
                || player.posZ != z
                || player.rotationYaw != yaw
                || player.rotationPitch != pitch) {
                throw new AssertionError("Pose not restored for " + player.getCommandSenderName());
            }
        };
    }
}
