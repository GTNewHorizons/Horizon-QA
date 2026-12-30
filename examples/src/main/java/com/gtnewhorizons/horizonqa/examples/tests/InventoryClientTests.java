package com.gtnewhorizons.horizonqa.examples.tests;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainerCreative;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;

/** A minimal client scenario with a screenshot artifact and a separate assertion about the screen. */
@GameTestHolder(value = "horizonqaexamples", clientOnly = true)
public final class InventoryClientTests {

    /**
     * Captures the creative inventory and verifies that Escape closes it.
     *
     * @param helper server-side fixture that schedules the client scenario
     */
    @GameTest(timeoutTicks = 400)
    public static void opensAndClosesInventory(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client("open inventory", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                mc.displayGuiScreen(new GuiContainerCreative(mc.thePlayer));
            })
            .awaitScreen(GuiContainerCreative.class)
            .capture("inventory")
            .escape()
            .awaitClient(
                "inventory closed",
                c -> { if (c.screen() != null) throw new AssertionError("Screen is still open"); })
            .succeed();
    }
}
