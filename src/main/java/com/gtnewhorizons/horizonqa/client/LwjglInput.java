package com.gtnewhorizons.horizonqa.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Real screen dispatch through LWJGL 2.9 buffers or lwjgl3ify SDL events, without native cursor movement */
public final class LwjglInput {

    private static final boolean USES_SDL = detectSdl();
    private static final Backend BACKEND = USES_SDL ? new SdlMainInput() : new Lwjgl2Input();

    private static int heldButton = -1;
    private static GuiScreen dragScreen;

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
        BACKEND.button(button, down);
        handleInput(screen);
    }

    /** Starts a held gesture whose polled state survives native input polling between frames */
    public static void beginDrag(GuiScreen screen, int x, int y, int button) {
        if (isDragging()) throw new IllegalStateException("A drag is already active");
        if (button < 0 || button >= Mouse.getButtonCount()) throw new IllegalArgumentException("Invalid mouse button");
        heldButton = button;
        dragScreen = screen;
        mouse(screen, x, y, button, true);
    }

    /** Delivers native motion with the existing button still held */
    public static void dragMove(GuiScreen screen, int x, int y) {
        move(screen, x, y, true);
        handleInput(screen);
    }

    public static boolean isDragging() {
        return heldButton >= 0;
    }

    /** A replacement screen must never inherit the previous screen's held gesture */
    public static void screenChanging(GuiScreen next) {
        if (isDragging() && next != dragScreen) release();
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
        heldButton = -1;
        dragScreen = null;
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
