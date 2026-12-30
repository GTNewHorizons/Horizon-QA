package com.gtnewhorizons.horizonqa.examples.tests;

import java.awt.Point;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTarget;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

/** Exercises the relationship between server ticks, client screens and LWJGL input state. */
@GameTestHolder(value = ExamplesMod.MODID, clientOnly = true)
public final class ClientInputTests {

    private ClientInputTests() {}

    /**
     * Checks that a five-tick wait advances server time by exactly five ticks while the screen stays open.
     *
     * @param helper server-side context for the client scenario
     */
    @GameTest(timeoutTicks = 200)
    public static void probeStaysOpenAcrossServerTicks(GameTestHelper helper) {
        long[] openedAt = new long[1];
        ClientTest.scenario(helper)
            .client(
                "open input probe",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new Probe()))
            .awaitScreen(Probe.class)
            .server(
                "record the server tick",
                () -> openedAt[0] = helper.getWorld()
                    .getTotalWorldTime())
            .step("keep the probe open for five server ticks")
            .waitTicks(5)
            .server(
                "check elapsed ticks",
                () -> helper.assertEquals(
                    5L,
                    helper.getWorld()
                        .getTotalWorldTime() - openedAt[0]))
            .client("check the probe", c -> c.screen(Probe.class))
            .succeed();
    }

    /**
     * Compares key, wheel and drag events with polled input state and checks release after dispatch.
     *
     * @param helper server-side context for the client scenario
     */
    @GameTest(timeoutTicks = 400)
    public static void eventsMatchPolledState(GameTestHelper helper) {
        ClientTarget handle = ClientTarget
            .point("drag handle", w -> new Point(20, 20), w -> w.screen() instanceof Probe);
        ClientTest.scenario(helper)
            .resizeWindow(800, 600)
            .client(
                "open input probe",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new Probe()))
            .key(Keyboard.KEY_A, 'a')
            .scroll(handle, -37)
            .drag(handle)
            .to(60, 40)
            .overFrames(3)
            .client("check dispatch and release", c -> {
                Probe probe = c.screen(Probe.class);
                if (!probe.typed || !probe.scrolled || !probe.dragged) {
                    throw new AssertionError(
                        "typed=" + probe.typed + ", scrolled=" + probe.scrolled + ", dragged=" + probe.dragged);
                }
                if (Keyboard.isKeyDown(Keyboard.KEY_A) || Mouse.isButtonDown(0) || Mouse.getDWheel() != 0) {
                    throw new AssertionError("Input remained held after dispatch");
                }
            })
            .succeed();
    }

    private static final class Probe extends GuiScreen {

        private boolean typed;
        private boolean scrolled;
        private boolean dragged;

        @Override
        protected void keyTyped(char character, int key) {
            typed = key == Keyboard.KEY_A && character == 'a' && Keyboard.isKeyDown(key);
        }

        @Override
        public void handleMouseInput() {
            if (Mouse.getEventDWheel() == -37) scrolled = Mouse.getDWheel() == -37;
            super.handleMouseInput();
        }

        @Override
        protected void mouseClickMove(int x, int y, int button, long elapsed) {
            dragged |= x == 60 && y == 40
                && button == 0
                && Mouse.isButtonDown(button)
                && Mouse.getX() == Mouse.getEventX()
                && Mouse.getY() == Mouse.getEventY();
        }
    }
}
