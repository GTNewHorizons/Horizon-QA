package com.gtnewhorizons.horizonqa.client;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.reflect.FieldUtils;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDLVideo;
import org.lwjglx.input.KeyCodes;
import org.lwjglx.input.Keyboard;
import org.lwjglx.input.Mouse;
import org.lwjglx.opengl.Display;

import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import me.eigenraven.lwjgl3ify.client.MainThreadExec;

/** lwjgl3ify 3.1 SDL adapter. Keep optional library references out of the LWJGL 2 load path. */
@Lwjgl3Aware
final class SdlInput implements LwjglInput.Backend {

    private static final int[] INPUT_EVENTS = { SDLEvents.SDL_EVENT_KEY_DOWN, SDLEvents.SDL_EVENT_KEY_UP,
        SDLEvents.SDL_EVENT_TEXT_INPUT, SDLEvents.SDL_EVENT_TEXT_EDITING, SDLEvents.SDL_EVENT_MOUSE_MOTION,
        SDLEvents.SDL_EVENT_MOUSE_BUTTON_DOWN, SDLEvents.SDL_EVENT_MOUSE_BUTTON_UP, SDLEvents.SDL_EVENT_MOUSE_WHEEL };

    private final List<Integer> disabled = new ArrayList<>();
    private final ByteBuffer nativeKeys = Keyboard.sdlKeyPressedArray;
    private final ByteBuffer keys = ByteBuffer.allocate(nativeKeys.capacity());
    private int buttons;

    @Override
    public void isolate() {
        for (int type : INPUT_EVENTS) {
            if (SDLEvents.SDL_EventEnabled(type)) {
                SDLEvents.SDL_SetEventEnabled(type, false);
                disabled.add(type);
            }
        }
        // SDL owns the live keyboard buffer. Never write synthetic presses into native memory.
        Keyboard.sdlKeyPressedArray = keys;
        release();
        Mouse.getDX();
        Mouse.getDY();
    }

    @Override
    public void restore() {
        Keyboard.sdlKeyPressedArray = nativeKeys;
        for (int type : disabled) SDLEvents.SDL_SetEventEnabled(type, true);
    }

    @Override
    public void applyButtons() {
        // The SDL pump refreshes this mask even when mouse events are disabled.
        Mouse.sdlMouseButtonFlags = buttons;
    }

    @Override
    public void pointer(int x, int y) {
        set("latestX", x);
        set("latestY", y);
        Mouse.poll();
    }

    @Override
    public void mouse(int x, int y, int button, boolean down, int wheelDelta) {
        pointer(x, y);
        if (button >= 0) {
            int mask = 1 << (Mouse.lwjglToSdlMouseButton(button) - 1);
            buttons = down ? buttons | mask : buttons & ~mask;
            applyButtons();
        }
        Mouse.addButtonEvent(button, down);
        if (wheelDelta != 0) {
            // addWheelEvent applies user scroll speed and rounding. Supply exact raw units instead.
            try {
                Object queue = FieldUtils.readDeclaredStaticField(Mouse.class, "queue", true);
                Method last = queue.getClass()
                    .getDeclaredMethod("getLastWrittenPos");
                last.setAccessible(true);
                int[] wheel = (int[]) FieldUtils.readDeclaredStaticField(Mouse.class, "wheelEvents", true);
                wheel[(int) last.invoke(queue)] = wheelDelta;
                set("dwheel", wheelDelta);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Unsupported lwjgl3ify mouse queue", e);
            }
        }
    }

    @Override
    public void key(int key, char character, boolean down) {
        int scan = KeyCodes.lwjglToSdlScancode(key);
        if (scan <= 0 || scan >= keys.capacity()) throw new IllegalArgumentException("Unmapped SDL key " + key);
        keys.put(scan, (byte) (down ? 1 : 0));
        Keyboard.addRawKeyEvent(
            new Keyboard.KeyEvent(
                key,
                key,
                down ? character : 0,
                down ? Keyboard.KeyState.PRESS : Keyboard.KeyState.RELEASE,
                System.nanoTime()));
    }

    @Override
    public void release() {
        buttons = 0;
        applyButtons();
        for (int i = 0; i < keys.capacity(); i++) keys.put(i, (byte) 0);
        Mouse.getDWheel();
        while (Mouse.next()) {
            // Drain pending events.
        }
        while (Keyboard.next()) {
            // Keyboard keeps the current event at the head of its queue.
        }
    }

    private static void set(String name, int value) {
        try {
            FieldUtils.writeDeclaredStaticField(Mouse.class, name, value, true);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Unsupported lwjgl3ify mouse field " + name, e);
        }
    }

    static void resize(int width, int height) {
        MainThreadExec.runOnMainThread(() -> {
            if (!SDLVideo.SDL_SetWindowSize(Display.getWindow(), width, height)) {
                throw new IllegalStateException("SDL window resize failed");
            }
        });
    }
}
