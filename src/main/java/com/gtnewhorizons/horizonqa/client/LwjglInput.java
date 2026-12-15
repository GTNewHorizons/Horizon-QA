package com.gtnewhorizons.horizonqa.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Event and polled-state injection for real screen dispatch, without native cursor movement */
public final class LwjglInput {

    private static boolean hasPointer;
    private static int pointerX;
    private static int pointerY;
    private static int heldButton = -1;
    private static GuiScreen dragScreen;
    private static Backend backend;

    interface Backend {

        void isolate();

        void restore();

        default void applyButtons() {}

        void pointer(int x, int y);

        void mouse(int x, int y, int button, boolean down, int wheelDelta);

        void key(int key, char character, boolean down);

        void release();
    }

    private LwjglInput() {}

    static boolean usesLwjgl3ify() {
        return Mouse.class.getName()
            .startsWith("org.lwjglx.");
    }

    /** Discards system input at the native boundary, preserving injected events and polled state */
    public static void isolateInput() {
        if (backend != null) return;
        backend = usesLwjgl3ify() ? new SdlInput() : new Lwjgl2Input();
        try {
            backend.isolate();
            KeyBinding.unPressAllKeys();
        } catch (RuntimeException | Error failure) {
            restoreInput();
            throw failure;
        }
    }

    /** Restores native input after the automated session has drained its client work */
    public static void restoreInput() {
        if (backend == null) return;
        try {
            end();
        } finally {
            Backend isolated = backend;
            backend = null;
            isolated.restore();
        }
    }

    public static void move(GuiScreen screen, int x, int y) {
        Minecraft mc = Minecraft.getMinecraft();
        pointerX = guiPixel(x, screen.width, mc.displayWidth);
        pointerY = guiPixel(screen.height - y - 1, screen.height, mc.displayHeight);
        hasPointer = true;
        applyPointer();
    }

    static int guiPixel(int coordinate, int guiSize, int rawSize) {
        // The game rounds down when mapping input back to GUI pixels
        return (int) -Math.floorDiv(-(long) coordinate * rawSize, guiSize);
    }

    public static void applyPointer() {
        if (backend == null) return;
        backend.applyButtons();
        if (hasPointer) backend.pointer(pointerX, pointerY);
    }

    public static void end() {
        release();
        hasPointer = false;
    }

    public static void mouse(GuiScreen screen, int x, int y, int button, boolean down) {
        Minecraft mc = Minecraft.getMinecraft();
        int rawX = guiPixel(x, screen.width, mc.displayWidth);
        int rawY = guiPixel(screen.height - y - 1, screen.height, mc.displayHeight);
        mouseEvent(rawX, rawY, button, down);
        screen.handleInput();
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
        move(screen, x, y);
        backend.mouse(pointerX, pointerY, -1, false, 0);
        screen.handleInput();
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
        if (key < 0) mouseEvent(Mouse.getX(), Mouse.getY(), key + 100, down);
        else keyEvent(key, '\0', down);
    }

    /** Delivers a single native wheel event and matching polled wheel delta to the real screen */
    public static void scroll(GuiScreen screen, int x, int y, int wheelDelta) {
        move(screen, x, y);
        backend.mouse(pointerX, pointerY, -1, false, wheelDelta);
        screen.handleInput();
    }

    private static void mouseEvent(int rawX, int rawY, int button, boolean down) {
        if (button < 0 || button >= Mouse.getButtonCount()) throw new IllegalArgumentException("Invalid mouse button");
        backend.mouse(rawX, rawY, button, down, 0);
    }

    public static void shift(GuiScreen screen, boolean down) {
        key(screen, Keyboard.KEY_LSHIFT, '\0', down);
    }

    public static void key(GuiScreen screen, int key, char character, boolean down) {
        keyEvent(key, character, down);
        screen.handleInput();
    }

    public static void validateKey(int key) {
        if (key <= 0 || key >= Keyboard.KEYBOARD_SIZE) throw new IllegalArgumentException("Invalid keyboard key");
    }

    private static void keyEvent(int key, char character, boolean down) {
        validateKey(key);
        backend.key(key, character, down);
    }

    public static void release() {
        heldButton = -1;
        dragScreen = null;
        KeyBinding.unPressAllKeys();
        if (backend != null) backend.release();
    }
}
