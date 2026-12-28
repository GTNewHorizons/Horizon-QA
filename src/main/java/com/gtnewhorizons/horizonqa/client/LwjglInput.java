package com.gtnewhorizons.horizonqa.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.gtnewhorizons.horizonqa.mixin.GuiScreenAccessor;

/** Real screen dispatch through LWJGL 2.9 buffers or lwjgl3ify SDL events, without native cursor movement */
public final class LwjglInput {

    private static final boolean USES_SDL = detectSdl();
    private static final Backend BACKEND = USES_SDL ? new SdlMainInput() : new Lwjgl2Input();

    private static int heldButton = -1;
    private static GuiScreen gestureScreen;
    private static boolean dragging;

    interface Backend {

        void isolate();

        void restore();

        void move(int x, int y, int heldButton, boolean drag);

        void applyPointer(int heldButton);

        default void resetPointer() {}

        void button(int button, boolean down);

        void scroll(int wheelDelta);

        void key(int key, char character, boolean down);

        default void withInputIsolation(Runnable action) {
            action.run();
        }

        void release();
    }

    private LwjglInput() {}

    /** Reports which input backend was selected for the main window */
    public static boolean usesSdl() {
        return USES_SDL;
    }

    private static boolean detectSdl() {
        try {
            Class.forName("org.lwjglx.Lwjgl3ifyEventLoop", false, LwjglInput.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** Discards system input at the native boundary, preserving injected events and polled state */
    public static void isolateInput() {
        BACKEND.isolate();
    }

    /** Restores native input after the automated session has drained its client work */
    public static void restoreInput() {
        BACKEND.restore();
    }

    public static void move(GuiScreen screen, int x, int y) {
        move(screen, x, y, false);
    }

    private static void move(GuiScreen screen, int x, int y, boolean drag) {
        Minecraft mc = Minecraft.getMinecraft();
        int rawX = guiPixel(x, screen.width, mc.displayWidth);
        int rawY = guiPixel(screen.height - y - 1, screen.height, mc.displayHeight);
        BACKEND.move(rawX, rawY, heldButton, drag);
    }

    static float logicalPixel(int pixel, float scale) {
        // lwjgl3ify truncates after scaling, so target the center of the framebuffer pixel
        return (pixel + 0.5f) / scale;
    }

    static int guiPixel(int coordinate, int guiSize, int rawSize) {
        // The game rounds down when mapping input back to GUI pixels
        return (int) -Math.floorDiv(-(long) coordinate * rawSize, guiSize);
    }

    public static void applyPointer() {
        BACKEND.applyPointer(heldButton);
    }

    public static void end() {
        release();
        BACKEND.resetPointer();
    }

    public static void mouse(GuiScreen screen, int x, int y, int button, boolean down) {
        move(screen, x, y);
        mouse(screen, button, down);
    }

    /** Dispatch at the current pointer without reinterpreting pre-resize GUI coordinates */
    private static void mouse(GuiScreen screen, int button, boolean down) {
        BACKEND.button(button, down);
        handleInput(screen);
    }

    /** A stationary press can survive a resize, while a drag's path is no longer valid. */
    public static void beginClick(GuiScreen screen, int x, int y, int button) {
        press(screen, x, y, button, false);
    }

    public static void beginDrag(GuiScreen screen, int x, int y, int button) {
        press(screen, x, y, button, true);
    }

    private static void press(GuiScreen screen, int x, int y, int button, boolean drag) {
        if (heldButton >= 0) throw new IllegalStateException("A mouse button is already held");
        if (button < 0 || button >= Mouse.getButtonCount()) throw new IllegalArgumentException("Invalid mouse button");
        heldButton = button;
        gestureScreen = screen;
        dragging = drag;
        mouse(screen, x, y, button, true);
    }

    /** Delivers native motion with the existing button still held */
    public static void dragMove(GuiScreen screen, int x, int y) {
        move(screen, x, y, true);
        handleInput(screen);
    }

    public static boolean isDragging() {
        return dragging;
    }

    /** Includes the positioning phase of a Shift-click before the mouse button goes down. */
    public static boolean hasActiveClick() {
        return !dragging && hasActiveGesture();
    }

    private static boolean hasActiveGesture() {
        return gestureScreen != null && gestureScreen == Minecraft.getMinecraft().currentScreen;
    }

    /** A rescale keeps the gesture on the same screen. A replacement invalidates it even if the screen reopens. */
    public static void finishGesture() {
        if (gestureScreen == null) return;
        try {
            if (heldButton >= 0 && hasActiveGesture()) {
                mouse(gestureScreen, heldButton, false);
                heldButton = -1;
            }
            if (hasActiveGesture() && Keyboard.isKeyDown(Keyboard.KEY_LSHIFT)) shift(gestureScreen, false);
        } finally {
            release();
        }
    }

    /** A replacement screen must never inherit the previous screen's held gesture */
    public static void screenChanging(GuiScreen next) {
        if (gestureScreen != null && next != gestureScreen) release();
    }

    /** Supplies a configured Minecraft binding for consumption by the normal input loop */
    public static void binding(int key, boolean down) {
        if (key < 0) BACKEND.button(key + 100, down);
        else BACKEND.key(key, '\0', down);
    }

    /** Delivers a single native wheel event and matching polled wheel delta to the real screen */
    public static void scroll(GuiScreen screen, int x, int y, int wheelDelta) {
        move(screen, x, y);
        BACKEND.scroll(wheelDelta);
        handleInput(screen);
    }

    public static void shift(GuiScreen screen, boolean down) {
        if (down) gestureScreen = screen;
        key(screen, Keyboard.KEY_LSHIFT, '\0', down);
    }

    public static void key(GuiScreen screen, int key, char character, boolean down) {
        BACKEND.key(key, character, down);
        handleInput(screen);
    }

    public static void validateKey(int key) {
        if (key <= 0 || key >= Keyboard.KEYBOARD_SIZE) throw new IllegalArgumentException("Invalid keyboard key");
    }

    public static void release() {
        if (heldButton >= 0) {
            // GuiScreen normally resets these on mouse-up. A closed screen must not receive that event.
            GuiScreenAccessor screen = (GuiScreenAccessor) gestureScreen;
            screen.horizonqa$setEventButton(-1);
            screen.horizonqa$setTouchValue(0);
            screen.horizonqa$setSelectedButton(null);
        }
        heldButton = -1;
        gestureScreen = null;
        dragging = false;
        KeyBinding.unPressAllKeys();
        BACKEND.release();
    }

    private static void handleInput(GuiScreen screen) {
        withInputIsolation(screen::handleInput);
    }

    public static void withInputIsolation(Runnable action) {
        BACKEND.withInputIsolation(action);
    }
}
