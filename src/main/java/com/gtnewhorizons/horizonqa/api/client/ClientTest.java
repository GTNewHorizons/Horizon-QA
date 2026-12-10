package com.gtnewhorizons.horizonqa.api.client;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiScreen;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.client.ClientSession;
import com.gtnewhorizons.horizonqa.client.ClientTaskQueue.Phase;
import com.gtnewhorizons.horizonqa.client.MainWindowDriver;

/** The client operations available inside a scenario callback */
public final class ClientTest {

    private final ClientSession session;
    private final ClientWindow mainWindow;
    private final Map<Integer, ClientWindow> additionalWindows = new LinkedHashMap<>();

    ClientTest(GameTestHelper helper) {
        this(ClientSession.artifacts(helper));
    }

    static ClientTest activate(File artifacts) {
        ClientTest client = new ClientTest(artifacts);
        ClientSession.activate(client.session);
        return client;
    }

    private ClientTest(File artifacts) {
        session = new ClientSession(artifacts, this::collectWindowDiagnostics);
        mainWindow = new ClientWindow(this, session.operations(), new MainWindowDriver(session::renderedFrames));
    }

    private void collectWindowDiagnostics(List<String> output) {
        mainWindow.addDiagnostic(output::add);
        additionalWindows.values()
            .forEach(window -> window.addDiagnostic(output::add));
    }

    /** Starts fluent authoring on this test's existing sequence and attaches its sole client session */
    public static ClientScenario scenario(GameTestHelper helper) {
        var sequence = helper.startSequence();
        ClientTest client = new ClientTest(helper);
        ClientSession.attach(helper, client.session);
        sequence.onExecutionEnd(client.session.operations()::close);
        return new ClientScenario(sequence, client);
    }

    /** Queues an action on the next client END tick. The result completes after the action returns */
    public CompletableFuture<Void> run(Consumer<ClientTest> action) {
        return session.operations()
            .submit(Phase.END, () -> {
                action.accept(this);
                return null;
            });
    }

    /**
     * Resizes the existing resizable, windowed Display through its native OS event path.
     * Completes after both LWJGL and Minecraft observe the requested positive pixel dimensions and a normal frame.
     * The first call records the original dimensions. Client teardown restores them through the same path and
     * waits for observation before the next test. Await this operation before submitting other client input
     */
    public CompletableFuture<Void> resizeWindow(int width, int height) {
        return session.resizeWindow(width, height);
    }

    /**
     * Requests native resize immediately from an active client-thread callback, without queueing or awaiting it.
     * Use this for external window events during an in-flight operation. Observe actual dimensions separately.
     * Target resolvers must remain observation-only. The session retains its original dimensions for teardown.
     * Ordinary scenarios should use {@link #resizeWindow(int, int)} for queued, awaited resizing
     */
    public void requestWindowResize(int width, int height) {
        session.requestWindowResize(width, height);
    }

    /**
     * Presses the configured use-item control for one normal client tick, then releases it and completes at END.
     * Requires a world, a player with an equipped item and no active GUI. The ordinary input loop handles the
     * mouse or keyboard event, including mod input hooks. Normal aiming and block/entity interactions still apply.
     * Completion means input was processed and released, not that a mod accepted the use. Await a separate
     * observable assertion for the result. The enclosing sequence step bounds this operation
     */
    public CompletableFuture<Void> useHeldItem() {
        return session.useHeldItem();
    }

    /** Captures the completed display framebuffer before buffer swap and returns the PNG path */
    public CompletableFuture<File> capture(String checkpoint) {
        return session.capture(checkpoint);
    }

    /** Returns the real active screen. Call inside {@link #run} */
    public GuiScreen screen() {
        return mainWindow.screen();
    }

    /** Asserts and returns the current screen type. A mismatch is retryable in an asynchronous wait step */
    public <T extends GuiScreen> T screen(Class<T> type) {
        return mainWindow.screen(type);
    }

    /** Returns the main game window owned by this test */
    public ClientWindow mainWindow() {
        return mainWindow;
    }

    /** Binds an existing Offscreen window by SDL ID without taking ownership of it. Call on the client thread */
    public ClientWindow offscreenWindow(int windowId) {
        requireClientThread();
        return additionalWindows
            .computeIfAbsent(windowId, id -> new ClientWindow(this, session.operations(), session.bindOffscreen(id)));
    }

    /** Registers cleanup on the client thread, run even after failure or timeout. Call inside {@link #run} */
    public void afterTest(Runnable action) {
        session.afterTest(action);
    }

    void requireClientThread() {
        session.requireClientThread();
    }
}
