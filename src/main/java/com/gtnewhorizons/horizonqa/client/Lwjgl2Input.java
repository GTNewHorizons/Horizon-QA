package com.gtnewhorizons.horizonqa.client;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import org.apache.commons.lang3.reflect.FieldUtils;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.InputImplementation;

final class Lwjgl2Input implements LwjglInput.Backend {

    private InputImplementation nativeMouse;
    private InputImplementation nativeKeyboard;

    /** Discards system input at the native boundary, preserving injected events and polled state */
    @Override
    public void isolate() {
        if (nativeMouse == null) {
            nativeMouse = isolateDevice(Mouse.class, "buttons");
            set(Mouse.class, "dx", 0);
            set(Mouse.class, "dy", 0);
            set(Mouse.class, "dwheel", 0);
        }
        if (nativeKeyboard == null) {
            nativeKeyboard = isolateDevice(Keyboard.class, "keyDownBuffer");
        }
    }

    private static InputImplementation isolateDevice(Class<?> device, String stateField) {
        InputImplementation original = (InputImplementation) get(device, "implementation");
        IntBuffer coordinates = BufferUtils.createIntBuffer(3);
        ByteBuffer state = BufferUtils.createByteBuffer(buffer(device, stateField).capacity());
        ByteBuffer events = BufferUtils.createByteBuffer(buffer(device, "readBuffer").capacity());
        Object isolated = Proxy.newProxyInstance(
            InputImplementation.class.getClassLoader(),
            new Class<?>[] { InputImplementation.class },
            (proxy, method, arguments) -> {
                switch (method.getName()) {
                    case "pollMouse":
                        coordinates.clear();
                        state.clear();
                        original.pollMouse(coordinates, state);
                        IntBuffer target = (IntBuffer) arguments[0];
                        target.put(0, Mouse.isGrabbed() ? 0 : Mouse.getX());
                        target.put(1, Mouse.isGrabbed() ? 0 : Mouse.getY());
                        target.put(2, 0);
                        return null;
                    case "readMouse":
                        events.clear();
                        original.readMouse(events);
                        return null;
                    case "pollKeyboard":
                        state.clear();
                        original.pollKeyboard(state);
                        return null;
                    case "readKeyboard":
                        events.clear();
                        original.readKeyboard(events);
                        return null;
                    default:
                        try {
                            return method.invoke(original, arguments);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                }
            });
        set(device, "implementation", isolated);
        clear(buffer(device, stateField));
        buffer(device, "readBuffer").limit(0);
        return original;
    }

    /** Restores native input after the automated session has drained its client work */
    @Override
    public void restore() {
        if (nativeMouse != null) {
            set(Mouse.class, "implementation", nativeMouse);
            nativeMouse = null;
        }
        if (nativeKeyboard != null) {
            set(Keyboard.class, "implementation", nativeKeyboard);
            nativeKeyboard = null;
        }
    }

    @Override
    public void pointer(int x, int y) {
        set(Mouse.class, "x", x);
        set(Mouse.class, "y", y);
    }

    @Override
    public void mouse(int rawX, int rawY, int button, boolean down, int wheelDelta) {
        if (button >= 0) buffer(Mouse.class, "buttons").put(button, (byte) (down ? 1 : 0));
        if (wheelDelta != 0) set(Mouse.class, "dwheel", wheelDelta);
        ByteBuffer event = buffer(Mouse.class, "readBuffer");
        event.clear();
        event.put((byte) button)
            .put((byte) (down ? 1 : 0))
            .putInt(rawX)
            .putInt(rawY)
            .putInt(wheelDelta)
            .putLong(System.nanoTime())
            .flip();
        pointer(rawX, rawY);
    }

    @Override
    public void key(int key, char character, boolean down) {
        ByteBuffer event = buffer(Keyboard.class, "readBuffer");
        event.clear();
        event.putInt(key)
            .put((byte) (down ? 1 : 0))
            .putInt(down ? character : 0)
            .putLong(System.nanoTime())
            .put((byte) 0)
            .flip();
        buffer(Keyboard.class, "keyDownBuffer").put(key, (byte) (down ? 1 : 0));
    }

    @Override
    public void release() {
        set(Mouse.class, "dwheel", 0);
        clear(buffer(Mouse.class, "buttons"));
        clear(buffer(Keyboard.class, "keyDownBuffer"));
        buffer(Mouse.class, "readBuffer").limit(0);
        buffer(Keyboard.class, "readBuffer").limit(0);
    }

    private static void clear(ByteBuffer buffer) {
        for (int index = 0; index < buffer.capacity(); index++) buffer.put(index, (byte) 0);
    }

    private static ByteBuffer buffer(Class<?> owner, String name) {
        return (ByteBuffer) get(owner, name);
    }

    private static Object get(Class<?> owner, String name) {
        try {
            return FieldUtils.readDeclaredStaticField(owner, name, true);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw new IllegalStateException("Unsupported LWJGL 2 input layout: " + owner.getName() + "." + name, e);
        }
    }

    private static void set(Class<?> owner, String name, Object value) {
        try {
            FieldUtils.writeDeclaredStaticField(owner, name, value, true);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw new IllegalStateException("Unsupported LWJGL 2 input layout: " + owner.getName() + "." + name, e);
        }
    }

}
