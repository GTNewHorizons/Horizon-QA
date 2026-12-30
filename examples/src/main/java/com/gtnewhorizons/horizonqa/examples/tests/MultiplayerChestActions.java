package com.gtnewhorizons.horizonqa.examples.tests;

import static com.gtnewhorizons.horizonqa.examples.tests.MultiplayerChestTests.CHEST_IN_REACH;
import static com.gtnewhorizons.horizonqa.examples.tests.MultiplayerChestTests.DEPOSIT_APPLE;
import static com.gtnewhorizons.horizonqa.examples.tests.MultiplayerChestTests.OPEN_CHEST;
import static com.gtnewhorizons.horizonqa.examples.tests.MultiplayerChestTests.SEES_APPLE;
import static com.gtnewhorizons.horizonqa.examples.tests.MultiplayerChestTests.SEES_EMPTY_CHEST;

import java.util.concurrent.CompletableFuture;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Vec3;

import com.gtnewhorizons.horizonqa.api.client.MultiplayerClient;

/** Client handlers for the two-player chest synchronization and cleanup scenarios. */
public final class MultiplayerChestActions {

    private MultiplayerChestActions() {}

    /** Registers chest interactions, observations and a deliberately pending action during client initialization. */
    public static void register() {
        MultiplayerClient.registerSync(CHEST_IN_REACH, (client, argument) -> {
            Minecraft mc = Minecraft.getMinecraft();
            int[] chest = chestPosition(argument);
            if (mc.theWorld.getBlock(chest[0], chest[1], chest[2]) != Blocks.chest)
                throw new AssertionError("Client does not see a chest at " + argument);
            if (mc.thePlayer.getDistanceSq(chest[0] + 0.5, chest[1] + 0.5, chest[2] + 0.5) > 9)
                throw new AssertionError(
                    "Client at " + mc.thePlayer.posX
                        + ","
                        + mc.thePlayer.posY
                        + ","
                        + mc.thePlayer.posZ
                        + " is not beside chest "
                        + argument);
        });
        MultiplayerClient.register(MultiplayerCleanupTests.WAIT_FOR_CLOSE, (client, argument) -> {
            CompletableFuture<Void> pending = new CompletableFuture<>();
            if (!Boolean.getBoolean("horizonqaexamples.stallAction")) client.afterTest(() -> pending.complete(null));
            return pending;
        });
        MultiplayerClient.registerSync(OPEN_CHEST, (client, argument) -> {
            Minecraft mc = Minecraft.getMinecraft();
            int[] chest = chestPosition(argument);
            int x = chest[0];
            int y = chest[1];
            int z = chest[2];
            mc.playerController.onPlayerRightClick(
                mc.thePlayer,
                mc.theWorld,
                mc.thePlayer.getHeldItem(),
                x,
                y,
                z,
                1,
                Vec3.createVectorHelper(x + 0.5, y + 1.0, z + 0.5));
        });
        MultiplayerClient.registerSync(SEES_EMPTY_CHEST, (client, argument) -> {
            client.screen(GuiChest.class);
            if (Minecraft.getMinecraft().thePlayer.openContainer.getSlot(0)
                .getStack() != null) {
                throw new AssertionError("Expected an empty chest on open");
            }
        });
        MultiplayerClient.registerSync(DEPOSIT_APPLE, (client, argument) -> {
            Minecraft mc = Minecraft.getMinecraft();
            ContainerChest chest = (ContainerChest) mc.thePlayer.openContainer;
            int hotbar = chest.inventorySlots.size() - 9;
            mc.playerController.windowClick(chest.windowId, hotbar, 0, 1, mc.thePlayer);
        });
        MultiplayerClient.registerSync(SEES_APPLE, (client, argument) -> {
            Minecraft mc = Minecraft.getMinecraft();
            client.screen(GuiChest.class);
            ItemStack stack = mc.thePlayer.openContainer.getSlot(0)
                .getStack();
            if (stack == null || stack.getItem() != Items.apple)
                throw new AssertionError("Reader has not received the apple");
        });
    }

    private static int[] chestPosition(String argument) {
        String[] coords = argument.split(",");
        return new int[] { Integer.parseInt(coords[0]), Integer.parseInt(coords[1]), Integer.parseInt(coords[2]) };
    }
}
