package com.gtnewhorizons.horizonqa.api.client;

import java.awt.Point;
import java.awt.Rectangle;
import java.io.File;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

import com.gtnewhorizons.horizonqa.client.ClientSession;
import com.gtnewhorizons.horizonqa.client.ClientTaskQueue;
import com.gtnewhorizons.horizonqa.client.ClientTaskQueue.Phase;
import com.gtnewhorizons.horizonqa.client.LwjglInput;

/** The Minecraft window and its queued GUI operations during a client test */
public final class ClientWindow {

    private final ClientTest owner;
    private final ClientTaskQueue operations;
    private final LongSupplier frames;
    private String waitingForInput = "";

    ClientWindow(ClientTest owner, ClientTaskQueue operations, LongSupplier frames) {
        this.owner = owner;
        this.operations = operations;
        this.frames = frames;
    }

    /** Runs an observation in this window's GUI context on the client thread */
    public CompletableFuture<Void> run(Consumer<ClientWindow> action) {
        Objects.requireNonNull(action, "action");
        return operations.submit(Phase.END, () -> {
            action.accept(this);
            return null;
        });
    }

    /** Returns this window's screen. Use inside an awaited client operation */
    public GuiScreen screen() {
        owner.requireClientThread();
        return Minecraft.getMinecraft().currentScreen;
    }

    /** Asserts this window's current screen type */
    public <T extends GuiScreen> T screen(Class<T> type) {
        GuiScreen screen = screen();
        if (!type.isInstance(screen)) throw new AssertionError(
            "Expected " + type.getName()
                + " in main window, last screen: "
                + (screen == null ? "<none>"
                    : screen.getClass()
                        .getName()));
        return type.cast(screen);
    }

    /** Returns whether the game display exists */
    public boolean isOpen() {
        owner.requireClientThread();
        return Display.isCreated();
    }

    /** Resizes this window through its native event path and waits for its own completed frame */
    public CompletableFuture<Void> resize(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Window dimensions must be positive");
        return owner.resizeWindow(width, height);
    }

    /** Captures a completed frame of this window */
    public CompletableFuture<File> capture(String checkpoint) {
        return owner.capture(checkpoint);
    }

    void addDiagnostic(Consumer<String> output) {
        if (!waitingForInput.isEmpty()) output.accept("main window: " + waitingForInput);
    }

    private GuiScreen requireScreen() {
        GuiScreen screen = screen();
        if (screen == null) throw new AssertionError("Expected a screen in main window");
        return screen;
    }

    /** Waits for the pointer to render over the live target and pass its hit test without pressing a button */
    public CompletableFuture<Void> hover(ClientTarget target) {
        return atTarget(target, point -> {});
    }

    /**
     * Positions the pointer and awaits a rendered, ready target. Holds the button through a subsequent frame
     * so controls can poll it while drawing. Only the original screen receives the release, even if resized.
     * Cancelling the future clears held input on the client thread before the next queued operation
     */
    public CompletableFuture<Void> click(int button, ClientTarget target) {
        return click(button, target, false);
    }

    /**
     * Like {@link #click(int, ClientTarget)}, with Shift held through mouse release. The target is resolved
     * and checked again with Shift held before mouse-down, since Shift can change the layout. If Shift opens a
     * different screen, the gesture ends without sending the mouse press to that screen
     */
    public CompletableFuture<Void> shiftClick(int button, ClientTarget target) {
        return click(button, target, true);
    }

    /**
     * Sends one wheel event after the same target positioning and readiness checks as
     * {@link #click(int, ClientTarget)}.
     * The nonzero delta uses raw LWJGL wheel units, normally +120 for one upward notch and -120 for one downward notch.
     * The main window receives the exact signed value once, without splitting it into repeated events.
     * Completion confirms dispatch and input cleanup
     */
    public CompletableFuture<Void> scroll(int wheelDelta, ClientTarget target) {
        if (wheelDelta == 0) throw new IllegalArgumentException("Wheel delta must be nonzero");
        return atTarget(target, point -> {
            try {
                LwjglInput.scroll(requireScreen(), point.x, point.y, wheelDelta);
            } finally {
                LwjglInput.release();
            }
        });
    }

    private CompletableFuture<Void> click(int button, ClientTarget target, boolean shift) {
        if (button < 0) throw new IllegalArgumentException("Mouse button must be nonnegative");
        Click click = new Click(button, target, shift);
        // Even a cancelled press needs a matching mouse-up to clear GuiScreen's drag state.
        return operations.submitWhenReady(Phase.END, click::readyToRelease, this::releaseGesture, this::cancelGesture);
    }

    /**
     * Drags from a live target to a screen-coordinate endpoint along a straight path.
     * Resolves the endpoint once immediately before pressing, without requiring a clickable endpoint.
     * Each of the positive number of movement frames is rendered with the button held before its motion event.
     * Releases at the endpoint. A screen change, resize or handler failure aborts the gesture and clears input.
     * Cancellation releases a held drag before the next queued operation. Test teardown also releases held input.
     * Await completion before submitting another input operation.
     */
    public CompletableFuture<Void> drag(int button, ClientTarget start, Function<ClientWindow, Point> end, int frames) {
        if (button < 0) throw new IllegalArgumentException("Mouse button must be nonnegative");
        if (frames <= 0) throw new IllegalArgumentException("Drag frames must be positive");
        Drag drag = new Drag(button, start, Objects.requireNonNull(end, "end"), frames);
        return operations.submitWhenReady(Phase.END, drag::advance, this::releaseGesture, this::cancelGesture);
    }

    private CompletableFuture<Void> atTarget(ClientTarget liveTarget, Consumer<Point> action) {
        DynamicTarget target = new DynamicTarget(liveTarget);
        return operations.submitWhenReady(Phase.END, target::ready, () -> {
            action.accept(target.positioned.point);
            return null;
        });
    }

    private PositionedTarget position(GuiScreen screen, Point point) {
        validatePoint(screen, point.x, point.y);
        LwjglInput.move(screen, point.x, point.y);
        return new PositionedTarget(screen, point);
    }

    private static void validatePoint(GuiScreen screen, int x, int y) {
        if (x < 0 || y < 0 || x >= screen.width || y >= screen.height) {
            throw new IllegalArgumentException("Click lies outside the active screen: " + x + "," + y);
        }
    }

    /** Dispatches Escape press/release through the real screen keyboard lifecycle */
    public CompletableFuture<Void> escape() {
        return key(Keyboard.KEY_ESCAPE, '\0');
    }

    /**
     * Queues a single key press and release through the active screen's normal input handling.
     * Uses a nonzero LWJGL keycode and the supplied typed character, or '\0' for a non-text key.
     * The consumer owns GUI focus. Completion confirms dispatch and input cleanup, not text acceptance.
     * Requires an active screen and preserves the original handler failure while releasing held input
     */
    public CompletableFuture<Void> key(int keyCode, char character) {
        LwjglInput.validateKey(keyCode);
        return operations.submit(Phase.END, () -> {
            dispatchKey(keyCode, character);
            return null;
        });
    }

    private void dispatchKey(int keyCode, char character) {
        GuiScreen screen = requireScreen();
        try {
            LwjglInput.key(screen, keyCode, character, true);
            GuiScreen next = screen();
            if (next != null) LwjglInput.key(next, keyCode, '\0', false);
        } finally {
            LwjglInput.release();
        }
    }

    private void cancelGesture() {
        // A step timeout can cancel the future before teardown collects the pending input diagnostic.
        String reason = waitingForInput;
        releaseGesture();
        if (!reason.isEmpty()) ClientSession.recordLifecycleDiagnostic("main window: cancelled " + reason);
    }

    private Void releaseGesture() {
        waitingForInput = "";
        LwjglInput.finishGesture();
        return null;
    }

    private final class Click {

        private final int button;
        private final DynamicTarget target;
        private final boolean shift;
        private PositionedTarget pressed;
        private boolean shiftPressed;

        private Click(int button, ClientTarget target, boolean shift) {
            this.button = button;
            this.target = new DynamicTarget(target);
            this.shift = shift;
        }

        private boolean readyToRelease() {
            try {
                if (pressed == null) {
                    if (shiftPressed && !LwjglInput.hasActiveClick()) return true;
                    if (!target.ready()) return false;
                    if (shift && !shiftPressed) {
                        shiftPressed = true;
                        LwjglInput.shift(target.positioned.screen, true);
                        if (!LwjglInput.hasActiveClick()) return true;
                        // Shift can request a native resize before Minecraft observes the new dimensions.
                        target.positioned = null;
                        return target.waiting("resolving target with Shift held");
                    }
                    if (shift && !GuiScreen.isShiftKeyDown())
                        throw new IllegalStateException("Shift released before click");
                    Point point = target.positioned.point;
                    pressed = new PositionedTarget(target.positioned.screen, point);
                    LwjglInput.beginClick(pressed.screen, point.x, point.y, button);
                }
                return !LwjglInput.hasActiveClick() || pressed.hasRendered()
                    || target.waiting("awaiting rendered frame with button down at " + pressed.point);
            } catch (RuntimeException | Error error) {
                LwjglInput.release();
                throw error;
            }
        }
    }

    private final class Drag {

        private final int button;
        private final DynamicTarget target;
        private final Function<ClientWindow, Point> endpoint;
        private final int frames;
        private PositionedTarget origin;
        private Point end;
        private Point point;
        private int step;
        private long positionedFrame;

        private Drag(int button, ClientTarget start, Function<ClientWindow, Point> endpoint, int frames) {
            this.button = button;
            this.target = new DynamicTarget(start);
            this.endpoint = endpoint;
            this.frames = frames;
        }

        private void begin() {
            origin = target.positioned;
            end = new Point(Objects.requireNonNull(endpoint.apply(ClientWindow.this), "Drag endpoint"));
            validatePoint(origin.screen, end.x, end.y);
            LwjglInput.beginDrag(origin.screen, origin.point.x, origin.point.y, button);
            checkScreen();
            positionNextFrame();
        }

        private boolean advance() {
            try {
                if (origin == null) {
                    if (target.ready()) begin();
                    return false;
                }
                checkScreen();
                if (ClientWindow.this.frames.getAsLong() <= positionedFrame) return false;
                LwjglInput.dragMove(origin.screen, point.x, point.y);
                checkScreen();
                if (step == frames) return true;
                positionNextFrame();
                return false;
            } catch (RuntimeException | Error error) {
                LwjglInput.release();
                throw error;
            }
        }

        private void checkScreen() {
            if (!origin.matches(screen()) || !LwjglInput.isDragging()) {
                throw new IllegalStateException("Screen changed during drag");
            }
        }

        private void positionNextFrame() {
            step++;
            double progress = (double) step / frames;
            point = new Point(
                origin.point.x + (int) Math.round((end.x - origin.point.x) * progress),
                origin.point.y + (int) Math.round((end.y - origin.point.y) * progress));
            LwjglInput.move(origin.screen, point.x, point.y);
            positionedFrame = ClientWindow.this.frames.getAsLong();
            target.waiting("drag frame " + step + "/" + frames + " at " + point);
        }
    }

    private final class DynamicTarget {

        private final ClientTarget liveTarget;
        private PositionedTarget positioned;
        private Object identity;

        private DynamicTarget(ClientTarget liveTarget) {
            this.liveTarget = Objects.requireNonNull(liveTarget, "target");
        }

        private boolean ready() {
            waiting("resolving target");
            GuiScreen screen = screen();
            ClickTarget target = screen == null ? null : liveTarget.resolver.apply(ClientWindow.this);
            if (target == null) {
                positioned = null;
                return waiting("target unavailable");
            }
            Rectangle visible = target.bounds.intersection(new Rectangle(0, 0, screen.width, screen.height));
            if (visible.isEmpty()) {
                positioned = null;
                return waiting("target outside screen or empty, bounds=" + target.bounds);
            }
            if (positioned == null || !positioned.matches(screen)
                || !Objects.equals(identity, target.identity)
                || !visible.contains(positioned.point)) {
                Point point = new Point(visible.x + visible.width / 2, visible.y + visible.height / 2);
                positioned = position(screen, point);
                identity = target.identity;
            }
            if (!positioned.hasRendered()) return waiting("awaiting rendered frame at " + positioned.point);
            if (target.isReady()) {
                waitingForInput = "";
                return true;
            }
            return waiting(
                "hit-test not ready at " + positioned.point
                    + ", bounds="
                    + visible
                    + ", displayActive="
                    + Display.isActive());
        }

        private boolean waiting(String reason) {
            waitingForInput = "waitingForInput=" + liveTarget.description + ", " + reason;
            return false;
        }
    }

    private final class PositionedTarget {

        final long frame = frames.getAsLong();
        final GuiScreen screen;
        final Point point;
        final int width;
        final int height;

        PositionedTarget(GuiScreen screen, Point point) {
            this.screen = screen;
            this.point = new Point(point);
            this.width = screen.width;
            this.height = screen.height;
        }

        private boolean hasRendered() {
            return frames.getAsLong() > frame;
        }

        private boolean matches(GuiScreen current) {
            return screen == current && width == current.width && height == current.height;
        }
    }

}
