package com.gtnewhorizons.horizonqa.examples.tests;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.MultiplayerScenario;
import com.gtnewhorizons.horizonqa.api.MultiplayerTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

/** Run these cases together so the same players are reused after an intentional failure and timeout. */
@GameTestHolder(ExamplesMod.MODID)
public final class MultiplayerCleanupTests {

    static final String WAIT_FOR_CLOSE = "horizonqaexamples:waitForClose";

    private MultiplayerCleanupTests() {}

    @GameTest(template = "multiplayer_chest", timeoutTicks = 800, required = false)
    public static void failedAssertion(GameTestHelper helper) {
        MultiplayerScenario scenario = open(helper);
        scenario.act(scenario.client(1), MultiplayerChestTests.SEES_EMPTY_CHEST)
            .succeed();
    }

    @GameTest(template = "multiplayer_chest", timeoutTicks = 800, required = false)
    public static void pendingAtTimeout(GameTestHelper helper) {
        MultiplayerScenario scenario = open(helper);
        scenario.act(scenario.client(1), WAIT_FOR_CLOSE, "", 20)
            .succeed();
    }

    @GameTest(template = "multiplayer_chest", timeoutTicks = 800)
    public static void reusePlayers(GameTestHelper helper) {
        open(helper).succeed();
    }

    private static MultiplayerScenario open(GameTestHelper helper) {
        helper.assumeTrue(MultiplayerTest.isEnabled(), "Requires the multiplayer launcher");
        // Cleanup runs in reverse order, so checks registered before the scenario see the restored players
        List<Runnable> restorationChecks = new ArrayList<>();
        helper.afterTest(() -> restorationChecks.forEach(Runnable::run));
        MultiplayerScenario scenario = MultiplayerTest.scenario(helper);
        EntityPlayerMP writer = scenario.client(0);
        EntityPlayerMP reader = scenario.client(1);
        ItemStack original = ItemStack.copyItemStack(writer.inventory.getStackInSlot(0));
        restorationChecks
            .add(() -> helper.assertTrue(ItemStack.areItemStacksEqual(original, writer.inventory.getStackInSlot(0))));
        restorationChecks.add(checkPose(writer));
        restorationChecks.add(checkPose(reader));
        MultiplayerChestTests.depositApple(helper, scenario);
        return scenario;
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
