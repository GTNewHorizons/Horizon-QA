package com.gtnewhorizons.horizonqa.examples.tests;

import java.awt.Point;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTarget;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Exercises live GUI targets and input release across resizes, skipped frames and screen changes. */
@GameTestHolder(value = ExamplesMod.MODID, clientOnly = true)
public final class ClientClickTests {

    /** A whole number of SDL logical units at 1.25x pixel scale */
    private static final int RESIZED_WIDTH = 780;

    private static final ClientTarget BUTTON = ClientTarget.point("button", w -> new Point(50, 20), w -> true);
    private static final ClientTarget SECOND_ROW = ClientTarget
        .point("second visible row", w -> w.screen(ListScreen.class).secondRow, w -> true);

    private ClientClickTests() {}

    /**
     * Clicks the second visible row before and after a window resize, checking each selection.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void selectsSecondRow(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .resizeWindow(800, 600)
            .client(
                "open list",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new ListScreen(0)))
            .click(SECOND_ROW)
            .client(
                "check selection",
                c -> c.screen(ListScreen.class)
                    .checkSelection(1))
            .resizeWindow(640, 480)
            .click(SECOND_ROW)
            .client(
                "check selection after resize",
                c -> c.screen(ListScreen.class)
                    .checkSelection(2))
            .succeed();
    }

    /**
     * Resolves the row after pressing Shift causes a native window resize.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void resizeOnShiftPress(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .resizeWindow(800, 600)
            .client(
                "request a native resize on Shift",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new ListScreen(0) {

                        @Override
                        protected void keyTyped(char character, int code) {
                            if (code == Keyboard.KEY_LSHIFT) c.requestWindowResize(640, 480);
                        }
                    }))
            .shiftClick(SECOND_ROW)
            .awaitClient("observe resize", c -> {
                ListScreen screen = c.screen(ListScreen.class);
                if (screen.width != 640 || screen.height != 480) throw new AssertionError("Waiting for 640x480");
            })
            .client(
                "check selection after Shift resize",
                c -> c.screen(ListScreen.class)
                    .checkSelection(1))
            .succeed();
    }

    /**
     * Checks that a held click selects the row and releases exactly once across a resize.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void resizeDuringHeldClick(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .resizeWindow(800, 600)
            .client("suppress drawing until the resize takes effect", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                boolean previous = mc.skipRenderWorld;
                c.afterTest(() -> mc.skipRenderWorld = previous);
                mc.displayGuiScreen(new ResizingList(c));
            })
            .shiftClick(SECOND_ROW)
            .awaitClient("observe resize", c -> {
                ListScreen screen = c.screen(ListScreen.class);
                if (screen.width != RESIZED_WIDTH || screen.height != 600)
                    throw new AssertionError("Waiting for " + RESIZED_WIDTH + "x600");
            })
            .client("check selection and release after resize", c -> {
                c.screen(ListScreen.class)
                    .checkSelection(1);
                int releases = c.screen(ResizingList.class).releases;
                if (releases != 1) throw new AssertionError("Expected one release, got " + releases);
            })
            .succeed();
    }

    /**
     * Expects a resize on mouse-down to abort the drag before any movement or release is dispatched.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void resizeOnDragPress(GameTestHelper helper) {
        resizeDuringDrag(helper, true);
    }

    /**
     * Expects a resize on the last drag movement to abort the gesture before mouse-up.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void resizeOnFinalDragMove(GameTestHelper helper) {
        resizeDuringDrag(helper, false);
    }

    private static void resizeDuringDrag(GameTestHelper helper, boolean onPress) {
        ClientTarget start = ClientTarget.point("above list", w -> new Point(w.screen().width / 2, 20), w -> true);
        ClientTest.scenario(helper)
            .resizeWindow(800, 600)
            .client(
                "open list that resizes during a drag",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new ListScreen(0) {

                        @Override
                        protected void mouseClicked(int x, int y, int button) {
                            if (onPress) c.requestWindowResize(RESIZED_WIDTH, 600);
                        }

                        @Override
                        protected void mouseClickMove(int x, int y, int button, long elapsed) {
                            if (onPress) throw new AssertionError("Drag advanced after resize");
                            c.requestWindowResize(RESIZED_WIDTH, 600);
                        }

                        @Override
                        protected void mouseMovedOrUp(int x, int y, int button) {
                            if (button == 0) throw new AssertionError("Aborted drag sent mouse-up");
                        }
                    }))
            .hover(SECOND_ROW)
            .async(
                "drag to second row in one frame",
                c -> c.mainWindow()
                    .drag(0, start, w -> w.screen(ListScreen.class).secondRow, 1)
                    .handle((ignored, error) -> {
                        if (!(error instanceof IllegalStateException))
                            throw new AssertionError("Expected resize to abort drag", error);
                        return null;
                    }))
            .awaitClient("observe resize", c -> {
                int width = c.screen().width;
                if (width != RESIZED_WIDTH) throw new AssertionError("Waiting for width " + RESIZED_WIDTH);
            })
            .client("check aborted drag", c -> {
                assertReleased();
                ListScreen screen = c.screen(ListScreen.class);
                if (onPress && screen.selections != 0) throw new AssertionError("Aborted drag selected a row");
                if (!onPress) screen.checkSelection(1);
            })
            .succeed();
    }

    /**
     * Checks that a click on a scrolled list survives drawing being suspended during the press.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void selectsScrolledRowAfterSkippedDraw(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client("skip drawing from press until the next update", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                boolean previous = mc.skipRenderWorld;
                c.afterTest(() -> mc.skipRenderWorld = previous);
                mc.displayGuiScreen(new ListScreen(2) {

                    @Override
                    protected void mouseClicked(int x, int y, int button) {
                        mc.skipRenderWorld = true;
                    }

                    @Override
                    public void updateScreen() {
                        mc.skipRenderWorld = false;
                    }
                });
            })
            .click(SECOND_ROW)
            .client(
                "check selection after drawing resumes",
                c -> c.screen(ListScreen.class)
                    .checkSelection(1))
            .succeed();
    }

    /**
     * Keeps the press active until the list can draw again after Forge cancels a frame.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void cancelledDrawDoesNotReleaseClick(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client("cancel held draws until the next update", c -> openWithListener(c, new PreDrawScreen(false)))
            .click(SECOND_ROW)
            .client("check selection after cancelled draw", c -> {
                if (!c.screen(PreDrawScreen.class).cancelled) throw new AssertionError("No draw cancelled");
                c.screen(ListScreen.class)
                    .checkSelection(1);
            })
            .succeed();
    }

    /**
     * Checks row selection when a Forge listener draws the list and cancels the normal draw.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void clicksListRenderedByForgeListener(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client("draw list in Forge Pre", c -> openWithListener(c, new PreDrawScreen(true)))
            .click(SECOND_ROW)
            .client("check custom rendering", c -> {
                if (!c.screen(PreDrawScreen.class).cancelled) throw new AssertionError("No custom draw");
                c.screen(ListScreen.class)
                    .checkSelection(1);
            })
            .succeed();
    }

    /**
     * Checks that Shift stays held through release when Forge vetoes both attempts to replace the screen.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void vetoedScreenChangeKeepsShiftClick(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client("veto screen changes during Shift and mouse press", c -> openWithListener(c, new VetoScreen()))
            .shiftClick(SECOND_ROW)
            .client("check click after vetoes", c -> {
                VetoScreen screen = c.screen(VetoScreen.class);
                if (screen.vetoes != 2 || !screen.shiftAtRelease) {
                    throw new AssertionError("vetoes=" + screen.vetoes + ", Shift at release=" + screen.shiftAtRelease);
                }
                c.screen(ListScreen.class)
                    .checkSelection(1);
            })
            .succeed();
    }

    private static void openWithListener(ClientTest client, GuiScreen screen) {
        client.afterTest(() -> MinecraftForge.EVENT_BUS.unregister(screen));
        MinecraftForge.EVENT_BUS.register(screen);
        Minecraft.getMinecraft()
            .displayGuiScreen(screen);
    }

    /**
     * Checks that a GUI scale change on Shift recomputes the target without pressing Shift twice.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void shiftRescaleResolvesRowAgain(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .resizeWindow(800, 600)
            .client("rescale on Shift press", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                int previous = mc.gameSettings.guiScale;
                c.afterTest(() -> mc.gameSettings.guiScale = previous);
                mc.displayGuiScreen(new ListScreen(0) {

                    @Override
                    protected void keyTyped(char character, int code) {
                        if (code != Keyboard.KEY_LSHIFT) return;
                        if (mc.gameSettings.guiScale == 2) throw new AssertionError("Repeated Shift press");
                        mc.gameSettings.guiScale = 2;
                        setWorldAndResolution(mc, width / 2, height / 2);
                    }
                });
            })
            .shiftClick(SECOND_ROW)
            .client("check selection in resized layout", c -> {
                ListScreen screen = c.screen(ListScreen.class);
                if (screen.width != 400) throw new AssertionError("Expected rescaled width, got " + screen.width);
                screen.checkSelection(1);
            })
            .succeed();
    }

    /**
     * Checks that one stationary click reaches the button without any drag events.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void clicksButtonWithoutDragging(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client(
                "open button",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new ButtonScreen()))
            .click(BUTTON)
            .client(
                "check single stationary click",
                c -> c.screen(ButtonScreen.class)
                    .checkClick())
            .succeed();
    }

    /**
     * Rescales the screen during a button action and checks that the next scroll cannot become a drag.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void rescaledButtonDoesNotDrag(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client(
                "open button that rescales its screen",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new ButtonScreen() {

                        @Override
                        protected void actionPerformed(GuiButton button) {
                            super.actionPerformed(button);
                            setWorldAndResolution(mc, width / 2, height / 2);
                        }
                    }))
            .click(BUTTON)
            .scroll(BUTTON, -120)
            .client(
                "check release before scroll",
                c -> c.screen(ButtonScreen.class)
                    .checkClick())
            .succeed();
    }

    /**
     * Checks on the server that Shift-click moves the named stack into the hotbar and leaves the cursor empty.
     *
     * @param helper test fixture that restores the player's inventory after the transfer
     */
    @GameTest(timeoutTicks = 400)
    public static void shiftClickTransfersStack(GameTestHelper helper) {
        EntityPlayerMP player = (EntityPlayerMP) helper.getWorld().playerEntities.get(0);
        helper.assertNull(player.inventory.getItemStack(), "Expected an empty cursor before opening the chest");
        InventoryPlayer saved = new InventoryPlayer(player);
        saved.copyInventory(player.inventory);
        InventoryBasic chest = new InventoryBasic("Click test", false, 27);
        ItemStack expected = new ItemStack(Items.apple, 7).setStackDisplayName("Click test");
        chest.setInventorySlotContents(0, expected.copy());
        helper.afterTest(() -> {
            player.inventory.setItemStack(null);
            if (player.openContainer != player.inventoryContainer) player.closeScreen();
            player.inventory.copyInventory(saved);
            player.sendContainerToPlayer(player.inventoryContainer);
        });
        ClientTest.scenario(helper)
            .server("open chest with a stack", () -> {
                player.inventory.setInventorySlotContents(8, null);
                player.displayGUIChest(chest);
            })
            .awaitScreen(GuiChest.class)
            .shiftClick(ClientTarget.point("first chest slot", w -> firstSlot(w.screen(GuiChest.class)), w -> true))
            .client("check input released", c -> assertReleased())
            .awaitServer("stack moved from chest to last hotbar slot", () -> {
                ItemStack actual = player.inventory.getStackInSlot(8);
                helper.assertTrue(
                    ItemStack.areItemStacksEqual(expected, actual),
                    "Expected " + expected + ", got " + actual);
                helper.assertNull(chest.getStackInSlot(0), "Chest still contains the stack");
                helper.assertNull(player.inventory.getItemStack(), "Stack on cursor after Shift-click");
            })
            .succeed();
    }

    private static Point firstSlot(GuiChest screen) {
        Slot slot = screen.inventorySlots.getSlot(0);
        if (!slot.getHasStack()) return null;
        // The three-row chest is centered with a 176 x 168 background.
        return new Point(
            (screen.width - 176) / 2 + slot.xDisplayPosition + 8,
            (screen.height - 168) / 2 + slot.yDisplayPosition + 8);
    }

    /**
     * Checks that a screen opened on Shift or mouse press receives no remaining input from that gesture.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void replacementDoesNotInheritClick(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client(
                "open screen that changes on press",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new GuiScreen() {

                        @Override
                        protected void mouseClicked(int x, int y, int button) {
                            if (!isShiftKeyDown() || !Mouse.isButtonDown(0))
                                throw new AssertionError("Missing Shift-click");
                            mc.displayGuiScreen(new ReplacementScreen());
                        }
                    }))
            .shiftClick(BUTTON)
            .client("check replacement after mouse press", ClientClickTests::checkReplacement)
            .client(
                "replace screen on Shift press",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new GuiScreen() {

                        @Override
                        protected void keyTyped(char character, int code) {
                            mc.displayGuiScreen(new ReplacementScreen());
                        }
                    }))
            .shiftClick(BUTTON)
            .client("check replacement after Shift press", ClientClickTests::checkReplacement)
            .succeed();
    }

    private static void checkReplacement(ClientTest client) {
        if (client.screen(ReplacementScreen.class).receivedInput)
            throw new AssertionError("Replacement received input");
        assertReleased();
    }

    /**
     * Checks that returning to the same parent screen cannot revive a click interrupted by navigation.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void returningToParentDoesNotResumeClick(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client(
                "open parent",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new ParentScreen()))
            .shiftClick(BUTTON)
            .client("return to parent", c -> {
                checkReplacement(c);
                Minecraft.getMinecraft()
                    .displayGuiScreen(c.screen(ReplacementScreen.class).parent);
            })
            .scroll(BUTTON, -120)
            .client("reopen parent during the next press", c -> c.screen(ParentScreen.class).reopen = true)
            .shiftClick(BUTTON)
            .scroll(BUTTON, -120)
            .client("check both transitions", c -> {
                ParentScreen parent = c.screen(ParentScreen.class);
                if (parent.transitions != 2 || parent.scrolls != 2)
                    throw new AssertionError("transitions=" + parent.transitions + ", scrolls=" + parent.scrolls);
                assertReleased();
            })
            .succeed();
    }

    /**
     * Cancels a drag before mouse-down and checks that only the subsequent click reaches the button.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void clicksAfterCancellingQueuedDrag(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client("cancel drag before it presses", c -> {
                Minecraft.getMinecraft()
                    .displayGuiScreen(new ButtonScreen());
                if (!c.mainWindow()
                    .drag(0, BUTTON, w -> new Point(60, 30), 2)
                    .cancel(false)) throw new AssertionError("Drag was not cancelled");
            })
            .click(BUTTON)
            .client(
                "check only the click reached the button",
                c -> c.screen(ButtonScreen.class)
                    .checkClick())
            .succeed();
    }

    /**
     * Cancels a held Shift-click and verifies that the keys and button are released before scrolling.
     *
     * @param helper server-side context for scheduling client input and assertions
     */
    @GameTest(timeoutTicks = 400)
    public static void cancelledClickReleasesInputBeforeNextAction(GameTestHelper helper) {
        AtomicReference<CompletableFuture<Void>> pending = new AtomicReference<>();
        ClientTarget target = ClientTarget.point("cancelled click", w -> new Point(50, 20), w -> pending.get() != null);
        ClientTest.scenario(helper)
            .client(
                "cancel during the held draw",
                c -> Minecraft.getMinecraft()
                    .displayGuiScreen(new GuiScreen() {

                        @Override
                        public void drawScreen(int x, int y, float partialTicks) {
                            if (Mouse.isButtonDown(0) && isShiftKeyDown()) pending.get()
                                .cancel(false);
                        }

                        @Override
                        protected void mouseClickMove(int x, int y, int button, long elapsed) {
                            throw new AssertionError("Scroll after cancellation became a drag");
                        }
                    }))
            .async("handle click cancellation", c -> {
                CompletableFuture<Void> click = c.mainWindow()
                    .shiftClick(0, target);
                pending.set(click);
                return click.handle((ignored, error) -> {
                    if (!click.isCancelled()) throw new AssertionError("Expected cancellation while held", error);
                    return null;
                });
            })
            .client("check input before teardown", c -> assertReleased())
            .scroll(BUTTON, -120)
            .succeed();
    }

    /**
     * Intentionally times out a held Shift-click and checks input release during teardown.
     * A failed cleanup assertion still counts as an infrastructure error.
     *
     * @param helper test fixture for the optional timeout case
     */
    @GameTest(timeoutTicks = 400, required = false)
    public static void releasesShiftClickOnTimeout(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client("suppress drawing while the click is held", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                boolean previous = mc.skipRenderWorld;
                var screen = new GuiScreen() {

                    boolean heldDuringUpdate;

                    @Override
                    protected void mouseClicked(int x, int y, int button) {
                        mc.skipRenderWorld = true;
                    }

                    @Override
                    public void updateScreen() {
                        if (mc.skipRenderWorld) heldDuringUpdate |= Mouse.isButtonDown(0) && isShiftKeyDown();
                    }
                };
                c.afterTest(() -> {
                    mc.skipRenderWorld = previous;
                    if (!screen.heldDuringUpdate)
                        throw new AssertionError("Expected a held Shift-click through timeout");
                    assertReleased();
                });
                mc.displayGuiScreen(screen);
            })
            .hover(BUTTON)
            .withinTicks(40)
            .shiftClick(BUTTON)
            .succeed();
        helper.afterTest(() -> helper.assertTrue(helper.hasFailed(), "Click completed without a rendered frame"));
    }

    private static void assertReleased() {
        if (Mouse.isButtonDown(0) || GuiScreen.isShiftKeyDown()) throw new AssertionError("Click input remained held");
    }

    private static final class ParentScreen extends GuiScreen {

        private boolean reopen;
        private int transitions;
        private int scrolls;

        @Override
        public void drawScreen(int x, int y, float ticks) {
            if (!Mouse.isButtonDown(0)) return;
            transitions++;
            ReplacementScreen child = new ReplacementScreen();
            child.parent = this;
            mc.displayGuiScreen(child);
            if (reopen) mc.displayGuiScreen(this);
        }

        @Override
        public void handleMouseInput() {
            if (Mouse.getEventDWheel() != 0) scrolls++;
            super.handleMouseInput();
        }

        @Override
        protected void mouseClickMove(int x, int y, int button, long elapsed) {
            throw new AssertionError("Scroll on a reopened parent became a drag");
        }

        @Override
        protected void mouseMovedOrUp(int x, int y, int button) {
            if (button == 0) throw new AssertionError("Reopened parent received stale release");
        }
    }

    private static final class ReplacementScreen extends GuiScreen {

        private ParentScreen parent;

        private boolean receivedInput;

        @Override
        public void initGui() {
            assertReleased();
        }

        @Override
        public void handleMouseInput() {
            receivedInput = true;
        }

        @Override
        public void handleKeyboardInput() {
            receivedInput = true;
        }
    }

    private static class ButtonScreen extends GuiScreen {

        private int actions;
        private int releases;
        private int drags;

        @Override
        public void initGui() {
            buttonList.add(new GuiButton(0, 10, 10, 80, 20, "Click"));
        }

        @Override
        protected void actionPerformed(GuiButton button) {
            actions++;
        }

        @Override
        protected void mouseMovedOrUp(int x, int y, int button) {
            super.mouseMovedOrUp(x, y, button);
            if (button == 0) releases++;
        }

        @Override
        protected void mouseClickMove(int x, int y, int button, long elapsed) {
            drags++;
        }

        private void checkClick() {
            assertReleased();
            if (actions != 1 || releases != 1 || drags != 0) {
                throw new AssertionError("actions=" + actions + ", releases=" + releases + ", drags=" + drags);
            }
        }
    }

    private static final class ResizingList extends ListScreen {

        private final ClientTest client;
        private int releases;

        private ResizingList(ClientTest client) {
            super(0);
            this.client = client;
        }

        @Override
        public void initGui() {
            // Keep the same list and row under the pointer across the width change.
            if (super.list == null) super.initGui();
        }

        @Override
        protected void mouseClicked(int x, int y, int button) {
            mc.skipRenderWorld = true;
            client.requestWindowResize(RESIZED_WIDTH, 600);
        }

        @Override
        public void updateScreen() {
            if (width == RESIZED_WIDTH) mc.skipRenderWorld = false;
        }

        @Override
        protected void mouseMovedOrUp(int x, int y, int button) {
            if (button != 0) return;
            if (!isShiftKeyDown()) throw new AssertionError("Shift released before mouse-up");
            releases++;
        }
    }

    /** List screen that can skip a held frame or render the list from a Forge pre-draw listener. */
    public static final class PreDrawScreen extends ListScreen {

        private final boolean customRenderer;
        private boolean cancelled;
        private boolean resumed;

        private PreDrawScreen(boolean customRenderer) {
            super(0);
            this.customRenderer = customRenderer;
        }

        /**
         * Cancels this screen's normal draw after optionally rendering the list in the listener.
         *
         * @param event Forge draw request for the current screen
         */
        @SubscribeEvent
        public void cancelDraw(GuiScreenEvent.DrawScreenEvent.Pre event) {
            if (event.gui != this) return;
            if (customRenderer) drawScreen(event.mouseX, event.mouseY, event.renderPartialTicks);
            else if (resumed || !Mouse.isButtonDown(0)) return;
            cancelled = true;
            event.setCanceled(true);
        }

        @Override
        public void updateScreen() {
            if (cancelled) resumed = true;
        }
    }

    /** List screen that attempts a screen change on both Shift and mouse press. */
    public static final class VetoScreen extends ListScreen {

        private final GuiScreen blocked = new ReplacementScreen();
        private int vetoes;
        private boolean shiftAtRelease;

        private VetoScreen() {
            super(0);
        }

        /**
         * Cancels the designated replacement so the original screen retains the gesture.
         *
         * @param event proposed GUI transition
         */
        @SubscribeEvent
        public void veto(GuiOpenEvent event) {
            if (event.gui == blocked) {
                vetoes++;
                event.setCanceled(true);
            }
        }

        @Override
        protected void keyTyped(char character, int code) {
            if (code == Keyboard.KEY_LSHIFT) mc.displayGuiScreen(blocked);
        }

        @Override
        protected void mouseClicked(int x, int y, int button) {
            mc.displayGuiScreen(blocked);
        }

        @Override
        protected void mouseMovedOrUp(int x, int y, int button) {
            if (button == 0) shiftAtRelease = isShiftKeyDown();
        }
    }

    private static class ListScreen extends GuiScreen {

        private final int firstRow;
        private GuiSlot list;
        private Point secondRow;
        private int selected = -1;
        private int selections;

        private ListScreen(int firstRow) {
            this.firstRow = firstRow;
        }

        @Override
        public void initGui() {
            secondRow = null;
            list = new GuiSlot(mc, width, height, height / 2 - 32, height / 2 + 32, 20) {

                @Override
                protected int getSize() {
                    return 6;
                }

                @Override
                protected void elementClicked(int index, boolean doubleClick, int x, int y) {
                    selected = index;
                    selections++;
                }

                @Override
                protected boolean isSelected(int index) {
                    return index == selected;
                }

                @Override
                protected void drawBackground() {}

                @Override
                protected void drawSlot(int index, int x, int y, int height, Tessellator tessellator, int mouseX,
                    int mouseY) {
                    drawCenteredString(fontRendererObj, "Row " + index, width / 2, y, 0xFFFFFF);
                    if (index == firstRow + 1) secondRow = new Point(width / 2, y + height / 2);
                }
            };
            list.scrollBy(firstRow * list.getSlotHeight());
        }

        @Override
        public void drawScreen(int x, int y, float partialTicks) {
            list.drawScreen(x, y, partialTicks);
        }

        private void checkSelection(int expected) {
            assertReleased();
            if (selected != firstRow + 1 || selections != expected) {
                throw new AssertionError(
                    String.format(
                        "Expected row %d and %d selections, got row %d and %d selections",
                        firstRow + 1,
                        expected,
                        selected,
                        selections));
            }
        }
    }
}
