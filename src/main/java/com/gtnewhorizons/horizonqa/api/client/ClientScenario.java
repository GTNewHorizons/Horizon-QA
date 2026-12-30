package com.gtnewhorizons.horizonqa.api.client;

import java.awt.Point;
import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

import net.minecraft.client.gui.GuiScreen;

import com.gtnewhorizons.horizonqa.client.ClientTestRuntime;
import com.gtnewhorizons.horizonqa.client.FrameCapture;
import com.gtnewhorizons.horizonqa.client.LwjglInput;
import com.gtnewhorizons.horizonqa.client.LwjglWindow;
import com.gtnewhorizons.horizonqa.internal.ScratchWorldMobs;
import com.gtnewhorizons.horizonqa.internal.SequenceRunner;
import com.gtnewhorizons.horizonqa.internal.SequenceRunner.StepOperation;

/**
 * Fluent authoring for one client test, backed by its existing server-owned sequence.
 * Methods register deferred steps. They do not execute input while the scenario is being built.
 * Build the chain on the server test thread before its execution begins.
 * Obtain a scenario through {@link ClientTest#scenario} and finish it with {@link #succeed()}.
 * Custom callbacks retain access to the same client session and sequence, without a second execution engine
 */
public final class ClientScenario {

    private static final int DEFAULT_TIMEOUT_TICKS = 100;

    private final SequenceRunner sequence;
    private final ClientTest session;
    private int defaultTimeout = DEFAULT_TIMEOUT_TICKS;
    private Integer nextTimeout;
    private String nextLabel;
    private boolean finished;
    private DragStep pendingDrag;

    ClientScenario(SequenceRunner sequence, ClientTest session) {
        this.sequence = Objects.requireNonNull(sequence, "sequence");
        this.session = Objects.requireNonNull(session, "session");
    }

    /** Changes the default budget for subsequent client operations and assertion waits. Initially 100 ticks */
    public ClientScenario defaultTimeoutTicks(int ticks) {
        checkOpen();
        validateTicks(ticks);
        defaultTimeout = ticks;
        return this;
    }

    /** Overrides the next bounded step's budget. Synchronous server actions and fixed intervals have no step budget */
    public ClientScenario withinTicks(int ticks) {
        checkOpen();
        validateTicks(ticks);
        nextTimeout = ticks;
        return this;
    }

    /** Overrides the next step's generated or explicit diagnostic label */
    public ClientScenario step(String label) {
        checkOpen();
        nextLabel = Objects.requireNonNull(label, "label");
        return this;
    }

    /**
     * Enables configured audio levels or silences playback without changing saved options.
     * Teardown restores the run's default, silent unless horizonqa.client.sound=true was explicitly supplied
     */
    public ClientScenario sound(boolean enabled) {
        return client("sound " + enabled, c -> ClientTestRuntime.setSoundEnabled(enabled));
    }

    /**
     * Allows or blocks animals and monsters, except template and helper spawns, in the scratch world.
     * Initially disabled. Disabling also removes existing mobs in loaded dimensions, leaving players and other
     * entity types untouched. Teardown disables mobs again, including after failure or cancellation
     */
    public ClientScenario mobs(boolean enabled) {
        return server("mobs " + enabled, () -> ScratchWorldMobs.INSTANCE.setEnabled(enabled));
    }

    /** Uses the equipped item through its configured world-input binding */
    public ClientScenario useHeldItem() {
        return async(StepOperation.USE_ITEM, "use held item", ClientTest::useHeldItem);
    }

    /** Waits for the current client screen to have the requested type */
    public ClientScenario awaitScreen(Class<? extends GuiScreen> type) {
        Objects.requireNonNull(type, "type");
        return awaitAsync(
            StepOperation.SCREEN_WAIT,
            "await screen " + type.getSimpleName(),
            c -> c.run(client -> client.screen(type)));
    }

    /** Positions the pointer and waits for a rendered, ready target without clicking it */
    public ClientScenario hover(ClientTarget target) {
        return async(
            StepOperation.HOVER,
            "hover " + target.description,
            c -> c.mainWindow()
                .hover(target));
    }

    /** Left-clicks the live target after a rendered frame and its actual hit-test readiness */
    public ClientScenario click(ClientTarget target) {
        return async(
            StepOperation.CLICK,
            "click " + target.description,
            c -> c.mainWindow()
                .click(0, target));
    }

    /** Right-clicks the live target */
    public ClientScenario rightClick(ClientTarget target) {
        return async(
            StepOperation.RIGHT_CLICK,
            "right click " + target.description,
            c -> c.mainWindow()
                .click(1, target));
    }

    /** Left-clicks the live target while Shift is held */
    public ClientScenario shiftClick(ClientTarget target) {
        return async(
            StepOperation.SHIFT_CLICK,
            "shift click " + target.description,
            c -> c.mainWindow()
                .shiftClick(0, target));
    }

    /** Delivers one wheel event in raw LWJGL units, normally 120 or -120 per notch */
    public ClientScenario scroll(ClientTarget target, int wheelDelta) {
        if (wheelDelta == 0) throw new IllegalArgumentException("Wheel delta must be nonzero");
        return async(
            StepOperation.SCROLL,
            "scroll " + target.description,
            c -> c.mainWindow()
                .scroll(wheelDelta, target));
    }

    /** Sends one native key press with its character and releases it. The consumer owns GUI focus */
    public ClientScenario key(int keyCode, char character) {
        LwjglInput.validateKey(keyCode);
        return async(
            StepOperation.KEY,
            "key " + keyCode,
            c -> c.mainWindow()
                .key(keyCode, character));
    }

    /** Closes the active screen through its normal Escape handling */
    public ClientScenario escape() {
        return async(
            StepOperation.ESCAPE,
            "Escape",
            c -> c.mainWindow()
                .escape());
    }

    /** Captures a rendered framebuffer checkpoint. The existing artifact report retains its path */
    public ClientScenario capture(String checkpoint) {
        FrameCapture.validateCheckpoint(checkpoint);
        return async(StepOperation.CAPTURE, "capture " + checkpoint, c -> c.capture(checkpoint));
    }

    /**
     * Resizes the existing OS window and awaits normal game resize handling and rendering. Teardown restores its size
     */
    public ClientScenario resizeWindow(int width, int height) {
        LwjglWindow.validateSize(width, height);
        return async(
            StepOperation.WINDOW_RESIZE,
            "resize window to " + width + "x" + height,
            c -> c.resizeWindow(width, height));
    }

    /** Begins describing a left-button drag. Complete it with to(...).overFrames(...) */
    public DragStep drag(ClientTarget start) {
        checkOpen();
        pendingDrag = new DragStep(Objects.requireNonNull(start, "start"));
        return pendingDrag;
    }

    /** Runs custom code once on the client thread at END */
    public ClientScenario client(String label, Consumer<ClientTest> action) {
        Objects.requireNonNull(action, "action");
        return async(StepOperation.CLIENT_ACTION, label, c -> c.run(action));
    }

    /**
     * Retries client-thread assertions until they pass, with at most one attempt in flight.
     * The callback must assert. A true/false result is ignored, so {@code c -> c.mainWindow().isOpen()} would pass at
     * once
     */
    public ClientScenario awaitClient(String label, Consumer<ClientTest> assertion) {
        Objects.requireNonNull(assertion, "assertion");
        return awaitAsync(StepOperation.CLIENT_WAIT, label, c -> c.run(assertion));
    }

    /** Runs custom server code once at END. Runs in sequence with the scenario's client steps */
    public ClientScenario server(String label, Runnable action) {
        checkOpen();
        Objects.requireNonNull(action, "action");
        if (nextTimeout != null) throw new IllegalStateException("A synchronous server action has no tick budget");
        sequence.thenServerAction(takeLabel(label), action);
        return this;
    }

    /**
     * Delays the next step by the given number of integrated-server ticks from the preceding step's completion.
     * Both game threads keep running. Use {@link #awaitClient} or {@link #awaitServer} for a readiness condition.
     * The whole-test timeout still applies.
     *
     * @throws IllegalArgumentException if the interval is not positive
     * @throws IllegalStateException    if a {@link #withinTicks} override is pending
     */
    public ClientScenario waitTicks(int ticks) {
        checkOpen();
        if (ticks <= 0) throw new IllegalArgumentException("Wait duration must be positive");
        if (nextTimeout != null) throw new IllegalStateException("A fixed wait has no tick budget");
        sequence.thenIdle(nextLabel, ticks);
        nextLabel = null;
        return this;
    }

    /** Retries assertions on the server at END using the next or default bounded-step budget */
    public ClientScenario awaitServer(String label, Runnable assertion) {
        checkOpen();
        Objects.requireNonNull(assertion, "assertion");
        sequence.thenServerWait(takeLabel(label), takeTimeout(), assertion);
        return this;
    }

    /** Waits at END until the server condition returns true, using the next or default bounded-step budget */
    public ClientScenario awaitServer(String label, BooleanSupplier condition) {
        return awaitServer(label, SequenceRunner.asAssertion(condition));
    }

    /**
     * Waits on server state while requesting 1 to 100 full server ticks per normal loop iteration in CI.
     * The next/default budget still counts simulated server ticks. Other steps retain their normal rate.
     * The assertion must not submit client work. Rendering and client synchronization are not accelerated.
     * Completion, failure and test teardown end this step's request without a separate reset operation
     */
    public ClientScenario awaitServerAccelerated(String label, int multiplier, Runnable assertion) {
        checkOpen();
        Objects.requireNonNull(assertion, "assertion");
        sequence.thenWaitUntilAccelerated(takeLabel(label), takeTimeout(), multiplier, assertion);
        return this;
    }

    /** Like the assertion form, but waits until the server condition returns true */
    public ClientScenario awaitServerAccelerated(String label, int multiplier, BooleanSupplier condition) {
        return awaitServerAccelerated(label, multiplier, SequenceRunner.asAssertion(condition));
    }

    /**
     * Schedules a custom asynchronous operation once from the server thread and awaits completion.
     * Use the supplied session's queued methods for client work. Do not access Minecraft client state directly
     * in this callback. Composed futures remain available for specialized multi-action steps
     */
    public ClientScenario async(String label, Function<ClientTest, ? extends CompletionStage<?>> action) {
        return async(StepOperation.ASYNC_ACTION, label, action);
    }

    private ClientScenario async(StepOperation operation, String label,
        Function<ClientTest, ? extends CompletionStage<?>> action) {
        checkOpen();
        Objects.requireNonNull(action, "action");
        sequence.thenExecuteAsync(operation, takeLabel(label), takeTimeout(), () -> action.apply(session));
        return this;
    }

    /** Like async, but retries completed assertion failures using the existing asynchronous wait semantics */
    public ClientScenario awaitAsync(String label, Function<ClientTest, ? extends CompletionStage<?>> assertion) {
        return awaitAsync(StepOperation.ASYNC_WAIT, label, assertion);
    }

    private ClientScenario awaitAsync(StepOperation operation, String label,
        Function<ClientTest, ? extends CompletionStage<?>> assertion) {
        checkOpen();
        Objects.requireNonNull(assertion, "assertion");
        sequence.thenWaitUntilAsync(operation, takeLabel(label), takeTimeout(), () -> assertion.apply(session));
        return this;
    }

    /** Registers client-thread cleanup when this step executes. Server cleanup remains on GameTestHelper */
    public ClientScenario afterTest(Consumer<ClientTest> cleanup) {
        Objects.requireNonNull(cleanup, "cleanup");
        return client("register client cleanup", c -> c.afterTest(() -> cleanup.accept(c)));
    }

    /** Appends the existing success step and closes this authoring chain */
    public void succeed() {
        checkOpen();
        checkNoPendingOptions();
        sequence.thenSucceed();
        finished = true;
    }

    private String takeLabel(String fallback) {
        String label = nextLabel == null ? Objects.requireNonNull(fallback, "label") : nextLabel;
        nextLabel = null;
        return label;
    }

    private int takeTimeout() {
        int ticks = nextTimeout == null ? defaultTimeout : nextTimeout;
        nextTimeout = null;
        return ticks;
    }

    private void checkOpen() {
        if (finished) throw new IllegalStateException("Scenario is already complete");
        if (pendingDrag != null)
            throw new IllegalStateException("Finish the drag with overFrames before adding another step");
    }

    private void checkNoPendingOptions() {
        if (nextLabel != null || nextTimeout != null) throw new IllegalStateException("Step options have no operation");
    }

    private static void validateTicks(int ticks) {
        if (ticks <= 0) throw new IllegalArgumentException("Tick budget must be positive");
    }

    /** A single drag configuration. Its terminal overFrames call registers the gesture in the scenario */
    public final class DragStep {

        private final ClientTarget start;
        private Function<ClientWindow, Point> endpoint;
        private int button;

        private DragStep(ClientTarget start) {
            this.start = start;
        }

        /** Overrides the default left button with an LWJGL mouse button index */
        public DragStep button(int button) {
            checkMutable();
            if (button < 0) throw new IllegalArgumentException("Mouse button must be nonnegative");
            this.button = button;
            return this;
        }

        /** Resolves an ordinary screen-coordinate endpoint once, immediately before the press */
        public DragStep to(Function<ClientWindow, Point> endpoint) {
            checkMutable();
            this.endpoint = Objects.requireNonNull(endpoint, "endpoint");
            return this;
        }

        /** Sets a fixed endpoint in the active screen's GUI coordinates */
        public DragStep to(int x, int y) {
            return to(c -> new Point(x, y));
        }

        /** Registers the drag across a positive number of rendered movement frames and returns the scenario */
        public ClientScenario overFrames(int frames) {
            checkMutable();
            if (frames <= 0) throw new IllegalArgumentException("Drag frames must be positive");
            if (endpoint == null) throw new IllegalStateException("Drag endpoint is missing");
            pendingDrag = null;
            return async(
                StepOperation.DRAG,
                "drag " + start.description,
                c -> c.mainWindow()
                    .drag(button, start, endpoint, frames));
        }

        private void checkMutable() {
            if (pendingDrag != this) throw new IllegalStateException("Drag step is already registered");
        }
    }
}
