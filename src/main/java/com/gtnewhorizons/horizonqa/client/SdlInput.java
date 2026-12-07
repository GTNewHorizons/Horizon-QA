package com.gtnewhorizons.horizonqa.client;

import static org.lwjgl.input.Keyboard.*;
import static org.lwjgl.sdl.SDLEvents.*;
import static org.lwjgl.sdl.SDLKeycode.*;
import static org.lwjgl.sdl.SDLVideo.*;

import java.lang.reflect.InvocationTargetException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

import org.lwjgl.PointerBuffer;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_EventFilter;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;

import me.eigenraven.lwjgl3ify.api.InputEvents;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;

/** SDL queue injection for lwjgl3ify 3.0.33. Coordinates are top-left logical window units */
@Lwjgl3Aware
public final class SdlInput {

    private static final State main = new State();
    private static final Map<Integer, State> hosted = new HashMap<>();
    private static ByteBuffer testKeys;
    private static SDL_EventFilter inputFilter;
    private static long previousFilter;
    private static long previousUserData;
    private static final ThreadLocal<Boolean> injecting = ThreadLocal.withInitial(() -> false);

    private SdlInput() {}

    private static int currentWindowId() {
        return (Integer) field("org.lwjglx.opengl.Display", "sdlWindowId", null, false);
    }

    public static int mainWindowId() {
        int id = currentWindowId();
        if (id == 0) throw new IllegalStateException("The SDL game window is not open");
        return id;
    }

    public static void begin() {
        if (testKeys != null) return;
        ByteBuffer nativeKeys = (ByteBuffer) field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", null, false);
        if (nativeKeys == null) throw new IllegalStateException("SDL keyboard has not been initialized");
        ByteBuffer keys = ByteBuffer.allocateDirect(nativeKeys.capacity());
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer filter = stack.callocPointer(1);
            PointerBuffer userdata = stack.callocPointer(1);
            SDL_GetEventFilter(filter, userdata);
            previousFilter = filter.get(0);
            previousUserData = userdata.get(0);
        }
        // The previous filter can be a native function, not an LWJGL callback
        final long prior = previousFilter;
        final long priorData = previousUserData;
        inputFilter = SDL_EventFilter.create((userdata, address) -> {
            SDL_Event event = SDL_Event.create(address);
            int type = event.type();
            if (!injecting.get() && (type == SDL_EVENT_MOUSE_MOTION || type == SDL_EVENT_MOUSE_BUTTON_DOWN
                || type == SDL_EVENT_MOUSE_BUTTON_UP
                || type == SDL_EVENT_MOUSE_WHEEL
                || type == SDL_EVENT_KEY_DOWN
                || type == SDL_EVENT_KEY_UP
                || type == SDL_EVENT_TEXT_INPUT
                || type == SDL_EVENT_TEXT_EDITING)) return false;
            return prior == 0 || JNI.invokePPZ(priorData, address, prior);
        });
        SDL_SetEventFilter(inputFilter, 0);
        testKeys = keys;
    }

    public static void end() {
        try {
            release();
        } finally {
            hosted.clear();
            testKeys = null;
            restoreFilter();
        }
    }

    private static void restoreFilter() {
        if (inputFilter != null) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filter = stack.callocPointer(1);
                PointerBuffer userdata = stack.callocPointer(1);
                SDL_GetEventFilter(filter, userdata);
                if (filter.get(0) != inputFilter.address()) {
                    throw new IllegalStateException("SDL input filter changed during the test session");
                }
                nSDL_SetEventFilter(previousFilter, previousUserData);
            }
            inputFilter.free();
            inputFilter = null;
        }
    }

    private static State state(int windowId) {
        return windowId == mainWindowId() ? main : hosted.computeIfAbsent(windowId, ignored -> new State());
    }

    public static void move(int windowId, float x, float y, boolean dispatchMotion) {
        State state = state(windowId);
        try (SDL_Event event = SDL_Event.calloc()) {
            event.motion()
                .type(SDL_EVENT_MOUSE_MOTION)
                .windowID(windowId)
                .timestamp(System.nanoTime())
                .x(x)
                .y(y)
                .xrel(x - state.x)
                .yrel(y - state.y)
                .state(state.buttons);
            state.x = x;
            state.y = y;
            push(event);
        }
        if (state == main && !dispatchMotion) {
            // Positioning must render before the gesture dispatches its next motion event
            while ((Boolean) call("org.lwjglx.input.Mouse", "next", new Class<?>[0])) {}
        }
        applyMainState();
    }

    private static int sdlButton(int button) {
        if (button < 0 || button > 4) throw new IllegalArgumentException("SDL supports mouse buttons 0 through 4");
        return button == 0 ? 1 : button == 1 ? 3 : button == 2 ? 2 : button + 1;
    }

    public static void mouse(int windowId, int x, int y, int button, boolean down) {
        move(windowId, x, y, false);
        button(windowId, button, down);
    }

    public static void button(int windowId, int button, boolean down) {
        State state = state(windowId);
        int sdlButton = sdlButton(button);
        if (down) state.buttons |= 1 << (sdlButton - 1);
        else state.buttons &= ~(1 << (sdlButton - 1));
        try (SDL_Event event = SDL_Event.calloc()) {
            event.button()
                .type(down ? SDL_EVENT_MOUSE_BUTTON_DOWN : SDL_EVENT_MOUSE_BUTTON_UP)
                .windowID(windowId)
                .timestamp(System.nanoTime())
                .button((byte) sdlButton)
                .down(down)
                .clicks((byte) 1)
                .x(state.x)
                .y(state.y);
            push(event);
        }
        applyMainState();
    }

    public static void scroll(int windowId, int wheelDelta) {
        State state = state(windowId);
        try (SDL_Event event = SDL_Event.calloc()) {
            event.wheel()
                .type(SDL_EVENT_MOUSE_WHEEL)
                .windowID(windowId)
                .timestamp(System.nanoTime())
                .y(wheelDelta)
                .mouse_x(state.x)
                .mouse_y(state.y);
            if (state != main) {
                // Offscreen converts notches to LWJGL units when it consumes the event
                event.wheel()
                    .y(wheelDelta / 120.0f);
                push(event);
                return;
            }
            // HQA accepts post-mapping LWJGL units. Neutralize device preferences for this dispatch only
            String config = "me.eigenraven.lwjgl3ify.core.Config";
            Object invert = field(config, "INPUT_INVERT_WHEEL", null, false);
            Object speed = field(config, "INPUT_SCROLL_SPEED", null, false);
            Object discrete = field(config, "FORCE_DISCRETE_SCROLLING", null, false);
            try {
                field(config, "INPUT_INVERT_WHEEL", false, true);
                field(config, "INPUT_SCROLL_SPEED", 1.0, true);
                field(config, "FORCE_DISCRETE_SCROLLING", false, true);
                push(event);
            } finally {
                field(config, "INPUT_INVERT_WHEEL", invert, true);
                field(config, "INPUT_SCROLL_SPEED", speed, true);
                field(config, "FORCE_DISCRETE_SCROLLING", discrete, true);
            }
        }
    }

    public static void key(int windowId, int lwjglKey, char character, boolean down) {
        State state = state(windowId);
        int scan = (Integer) call(
            "org.lwjglx.input.KeyCodes",
            "lwjglToSdlScancode",
            new Class<?>[] { int.class },
            lwjglKey);
        int key = (Integer) call(
            "org.lwjglx.input.KeyCodes",
            "lwjglToSdlKeycode",
            new Class<?>[] { int.class },
            lwjglKey);
        if (scan <= 0 || key == 0) throw new IllegalArgumentException("Unsupported LWJGL key: " + lwjglKey);
        if (state != main && down) {
            short mods = modifiers(state);
            int raw = SDLKeyboard.SDL_GetKeyFromScancode(scan, mods, false);
            int printable = key >= 32 && key <= 126 ? key : raw >= 32 && raw <= 126 ? raw : -1;
            char nativeCharacter = printable < 0 ? '\0'
                : (mods & SDL_KMOD_CTRL) != 0 ? (char) (key & 0x1f) : (char) printable;
            if (character != nativeCharacter) {
                throw new IllegalArgumentException(
                    "Offscreen cannot override the native character for LWJGL key " + lwjglKey
                        + ": requested U+"
                        + Integer.toHexString(character)
                        + ", native U+"
                        + Integer.toHexString(nativeCharacter)
                        + ". Supply the matching native key and character");
            }
        }
        if (down) state.keys.add(lwjglKey);
        else state.keys.remove(lwjglKey);
        begin();
        ByteBuffer keys = state == main ? testKeys : keyboard(state);
        keys.put(scan, (byte) (down ? 1 : 0));
        long timestamp = System.nanoTime();
        try (SDL_Event event = SDL_Event.calloc()) {
            event.key()
                .type(down ? SDL_EVENT_KEY_DOWN : SDL_EVENT_KEY_UP)
                .windowID(windowId)
                .timestamp(timestamp)
                .scancode(scan)
                .key(key)
                .down(down)
                .mod(modifiers(state));
            push(event);
            if (state == main) {
                setMainEventCharacter(timestamp, down ? character : '\0');
                if (down && !Character.isISOControl(character)) {
                    // lwjgl3ify text fields consume this channel instead of the legacy key character
                    InputEvents.injectTextEvent(new InputEvents.TextEvent(String.valueOf(character)));
                }
            }
        }
    }

    /** Preserve the supplied-character contract after SDL routing, before legacy screen dispatch */
    private static void setMainEventCharacter(long timestamp, char character) {
        Iterable<?> queue = (Iterable<?>) field("org.lwjglx.input.Keyboard", "eventQueue", null, false);
        try {
            for (Object event : queue) {
                if (event.getClass()
                    .getField("nano")
                    .getLong(event) == timestamp) {
                    event.getClass()
                        .getField("codepoint")
                        .setInt(event, character);
                    return;
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unsupported lwjgl3ify key event layout", e);
        }
        throw new IllegalStateException("SDL did not queue the synthetic main-window key event");
    }

    /** Isolate GUI keyboard polling without modifying native key state */
    public static void withMainKeyboard(Runnable action) {
        begin();
        ByteBuffer isolated = testKeys;
        Object previous = field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", null, false);
        field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", isolated, true);
        try {
            action.run();
        } finally {
            if (field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", null, false) == isolated) {
                field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", previous, true);
            }
        }
    }

    public static void release(int windowId) {
        State state = hosted.get(windowId);
        if (state == null) return;
        try {
            if (onVideoThread(() -> SDL_GetWindowFromID(windowId)) != 0L) releaseHeld(windowId, state);
        } finally {
            hosted.remove(windowId);
        }
    }

    public static void release() {
        if (testKeys == null) return;
        try {
            int windowId = currentWindowId();
            if (windowId == 0) return;
            drainEvents();
            releaseHeld(windowId, main);
        } finally {
            main.keys.clear();
            main.buttons = 0;
            org.lwjgl.system.MemoryUtil.memSet(testKeys, 0);
            applyMainState();
            drainEvents();
        }
    }

    private static void releaseHeld(int windowId, State state) {
        for (Integer key : new HashSet<>(state.keys)) key(windowId, key, '\0', false);
        for (int button = 0; button < 5; button++) {
            if ((state.buttons & (1 << (sdlButton(button) - 1))) != 0) button(windowId, button, false);
        }
    }

    private static void drainEvents() {
        while ((Boolean) call("org.lwjglx.input.Mouse", "next", new Class<?>[0])) {}
        while ((Boolean) call("org.lwjglx.input.Keyboard", "next", new Class<?>[0])) {}
        call("org.lwjglx.input.Mouse", "getDWheel", new Class<?>[0]);
    }

    /** Publishes only this window's synthetic input while its GUI context is active */
    public static <T> T withInputState(int windowId, Supplier<T> action) {
        Object previous = field("org.lwjglx.input.Mouse", "sdlMouseButtonFlags", null, false);
        Object previousKeys = field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", null, false);
        State state = state(windowId);
        ByteBuffer keys = keyboard(state);
        field("org.lwjglx.input.Mouse", "sdlMouseButtonFlags", state.buttons, true);
        field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", keys, true);
        try {
            return action.get();
        } finally {
            field("org.lwjglx.input.Mouse", "sdlMouseButtonFlags", previous, true);
            if (field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", null, false) == keys) {
                field("org.lwjglx.input.Keyboard", "sdlKeyPressedArray", previousKeys, true);
            }
        }
    }

    private static ByteBuffer keyboard(State state) {
        begin();
        if (state.keyboard == null) state.keyboard = ByteBuffer.allocate(testKeys.capacity());
        return state.keyboard;
    }

    public static void applyMainState() {
        if (testKeys == null) return;
        field("org.lwjglx.input.Mouse", "sdlMouseButtonFlags", main.buttons, true);
        call("org.lwjglx.input.Mouse", "poll", new Class<?>[0]);
    }

    @SuppressWarnings("unchecked")
    private static <T> T onVideoThread(Callable<T> action) {
        return (T) call(
            "me.eigenraven.lwjgl3ify.client.MainThreadExec",
            "runOnMainThread",
            new Class<?>[] { Callable.class },
            action);
    }

    public static long windowHandle(int windowId) {
        return onVideoThread(() -> requireWindow(windowId));
    }

    private static long requireWindow(int windowId) {
        long window = SDL_GetWindowFromID(windowId);
        if (window == 0) throw new IllegalStateException("SDL window is not open: " + windowId);
        return window;
    }

    public static java.awt.Point logicalSize(int windowId) {
        return onVideoThread(() -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                java.nio.IntBuffer w = stack.mallocInt(1);
                java.nio.IntBuffer h = stack.mallocInt(1);
                if (!SDL_GetWindowSize(requireWindow(windowId), w, h)) {
                    throw new IllegalStateException("Cannot read SDL window size: " + SDLError.SDL_GetError());
                }
                return new java.awt.Point(w.get(0), h.get(0));
            }
        });
    }

    /** SDL window queries and resizing belong to the same main-thread operation */
    public static void resizeMainFramebuffer(int width, int height) {
        Runnable resize = () -> {
            long window = (Long) call("org.lwjglx.opengl.Display", "getWindow", new Class<?>[0]);
            if (window == 0) throw new IllegalStateException("The SDL game window is not open");
            try (MemoryStack stack = MemoryStack.stackPush()) {
                java.nio.IntBuffer w = stack.mallocInt(1);
                java.nio.IntBuffer h = stack.mallocInt(1);
                java.nio.IntBuffer pixelWidth = stack.mallocInt(1);
                java.nio.IntBuffer pixelHeight = stack.mallocInt(1);
                if (!SDL_GetWindowSize(window, w, h) || !SDL_GetWindowSizeInPixels(window, pixelWidth, pixelHeight)) {
                    throw new IllegalStateException("Cannot read SDL window size: " + SDLError.SDL_GetError());
                }
                int logicalWidth = LwjglWindow.logicalSizeForPixels(width, w.get(0), pixelWidth.get(0));
                int logicalHeight = LwjglWindow.logicalSizeForPixels(height, h.get(0), pixelHeight.get(0));
                if (!SDL_SetWindowSize(window, logicalWidth, logicalHeight)) {
                    throw new IllegalStateException("SDL window resize failed: " + SDLError.SDL_GetError());
                }
            }
        };
        call(
            "me.eigenraven.lwjgl3ify.client.MainThreadExec",
            "runOnMainThread",
            new Class<?>[] { Runnable.class },
            resize);
    }

    private static short modifiers(State state) {
        int result = 0;
        int[] keys = { KEY_LSHIFT, KEY_RSHIFT, KEY_LCONTROL, KEY_RCONTROL, KEY_LMENU, KEY_RMENU, KEY_LMETA, KEY_RMETA };
        int[] masks = { SDL_KMOD_LSHIFT, SDL_KMOD_RSHIFT, SDL_KMOD_LCTRL, SDL_KMOD_RCTRL, SDL_KMOD_LALT, SDL_KMOD_RALT,
            SDL_KMOD_LGUI, SDL_KMOD_RGUI };
        for (int i = 0; i < keys.length; i++) if (state.keys.contains(keys[i])) result |= masks[i];
        return (short) result;
    }

    private static void push(SDL_Event event) {
        SDLError.SDL_ClearError();
        boolean queued;
        injecting.set(true);
        try {
            queued = SDL_PushEvent(event);
        } finally {
            injecting.remove();
        }
        String error = SDLError.SDL_GetError();
        // Offscreen consumes hosted events inside the filter and deliberately returns false
        if (!queued && !error.isEmpty()) throw new IllegalStateException("SDL rejected test input: " + error);
        call("org.lwjglx.Lwjgl3ifyEventLoop", "pumpEvents", new Class<?>[0]);
        applyMainState();
    }

    private static Object call(String owner, String method, Class<?>[] parameters, Object... arguments) {
        try {
            return Class.forName(owner)
                .getMethod(method, parameters)
                .invoke(null, arguments);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("SDL operation failed: " + owner + "." + method, cause);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unsupported lwjgl3ify runtime: " + owner + "." + method, e);
        }
    }

    private static Object field(String owner, String name, Object value, boolean write) {
        try {
            java.lang.reflect.Field field = Class.forName(owner)
                .getField(name);
            if (write) field.set(null, value);
            return write ? null : field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unsupported lwjgl3ify runtime: " + owner + "." + name, e);
        }
    }

    private static final class State {

        private float x;
        private float y;
        private int buttons;
        private final Set<Integer> keys = new HashSet<>();
        private ByteBuffer keyboard;
    }
}
