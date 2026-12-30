package com.gtnewhorizons.horizonqa.client;

import java.awt.Point;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

import org.lwjgl.opengl.Display;

import com.gtnewhorizons.horizonqa.HorizonQAMod;
import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.GameTestInfrastructureException;
import com.gtnewhorizons.horizonqa.client.ClientTaskQueue.Phase;
import com.gtnewhorizons.horizonqa.internal.FatalErrors;

/** Owns the active client session, its work queue and teardown */
public final class ClientSession {

    // Publishes the session. Client state stays on the client thread, queued work is synchronized,
    // and cross-thread diagnostics and completion use concurrent collections and futures
    @SuppressWarnings("java:S3077")
    private static volatile ClientSession active;
    private final ClientTaskQueue operations = new ClientTaskQueue();
    private final List<Runnable> cleanup = new ArrayList<>();
    private final List<String> diagnostics = new CopyOnWriteArrayList<>();
    private final FrameCapture frames;
    private final CompletableFuture<Void> teardown = new CompletableFuture<>();
    private volatile boolean closed;
    // Publishes the original client failure for the server tick to rethrow, not mutable test state
    @SuppressWarnings("java:S3077")
    private volatile Throwable failure;
    private volatile boolean failureReported;
    private boolean captureFailureFrame;
    private Thread clientThread;
    private String waitingForInput = "";
    private long renderedFrames;
    private long screenDraws;
    private GuiScreen lastVanillaScreen;
    private final Consumer<List<String>> windowDiagnostics;
    private Point originalWindowSize;
    private WindowResize restoringWindow;
    private CompletableFuture<Void> captures;
    private Throwable cleanupError;
    private Error fatalCleanupError;

    public ClientSession(File artifacts, Consumer<List<String>> windowDiagnostics) {
        this.windowDiagnostics = windowDiagnostics;
        frames = new FrameCapture(artifacts, file -> diagnostics.add("artifact=" + file.getAbsolutePath()));
    }

    public static File artifacts(GameTestHelper helper) {
        return HorizonQAProperties.artifactDirectory(helper.getTestId());
    }

    public static synchronized void activate(ClientSession session) {
        if (active != null) throw new IllegalStateException("Another client test still owns the screen");
        session.clientThread = Thread.currentThread();
        active = session;
    }

    /**
     * Attaches the sole client session to this test. Teardown invalidates queued work, captures a completed
     * frame on failure, releases input, runs client cleanup, and closes the screen before server cleanup
     */
    public static synchronized void attach(GameTestHelper helper, ClientSession session) {
        if (!HorizonQAProperties.clientAutomationEnabled())
            throw new IllegalStateException("Automated client test mode is disabled");
        if (active != null) throw new IllegalStateException("Another client test still owns the screen");
        helper.afterTestAsync(100, () -> session.close(helper.hasFailed()));
        helper.afterTest(() -> session.diagnostics.forEach(helper::recordDiagnostic));
        helper.onEachTick("client lifecycle", () -> {
            Throwable error = session.failure;
            if (error != null) {
                session.failureReported = true;
                ClientSession.<RuntimeException>rethrow(error);
            }
        });
        active = session;
    }

    public ClientTaskQueue operations() {
        return operations;
    }

    public long renderedFrames() {
        return renderedFrames;
    }

    public long screenDraws() {
        return screenDraws;
    }

    /** A vanilla draw identifies screens where cancelling Pre can skip input polling in drawScreen. */
    public static void screenDrawn(GuiScreen screen) {
        ClientSession session = active;
        if (session != null && screen == Minecraft.getMinecraft().currentScreen) {
            session.lastVanillaScreen = screen;
            session.screenDraws++;
        }
    }

    // Some GUI libraries render entirely inside Pre and cancel the vanilla call. Post is their frame boundary.
    public static void screenDrawFinished(GuiScreen screen) {
        ClientSession session = active;
        if (session != null && screen != session.lastVanillaScreen
            && screen == Minecraft.getMinecraft().currentScreen) {
            session.screenDraws++;
        }
    }

    private synchronized CompletableFuture<Void> close(boolean captureFailureFrame) {
        if (closed) return teardown;
        operations.close();
        this.captureFailureFrame = captureFailureFrame;
        closed = true;
        return teardown;
    }

    /** Internal orderly shutdown entry. Completion means client teardown has actually finished */
    public static CompletableFuture<Void> closeActive() {
        ClientSession session = active;
        return session == null ? CompletableFuture.completedFuture(null) : session.close(false);
    }

    static CompletableFuture<Void> closeParticipant(boolean failed, List<String> diagnostics) {
        ClientSession session = active;
        if (session == null) return CompletableFuture.completedFuture(null);
        return session.close(failed)
            .whenComplete((unused, failure) -> diagnostics.addAll(session.diagnostics));
    }

    /** Internal shutdown entry, ending teardown on the client thread without awaiting frames or capture completion */
    public static void interruptCleanup() {
        ClientSession session = active;
        if (session == null) return;
        session.requireClientThread();
        session.close(false);
        GameTestInfrastructureException failure = new GameTestInfrastructureException(
            "CLIENT_SHUTDOWN",
            "Client teardown was interrupted after its shutdown deadline");
        try {
            if (session.captures == null) session.beginCleanup(false);
        } catch (Throwable error) {
            failure.addSuppressed(error);
            session.retainFatalCleanup(error);
        }
        if (session.failure != null && !session.failureReported) failure.addSuppressed(session.failure);
        if (session.cleanupError != null) failure.addSuppressed(session.cleanupError);
        if (session.captures != null && !session.captures.isDone())
            failure.addSuppressed(new IllegalStateException("PNG writes still pending at shutdown"));
        session.completeTeardown(failure);
    }

    public CompletableFuture<Void> resizeWindow(int width, int height) {
        LwjglWindow.validateSize(width, height);
        WindowResize resize = new WindowResize(width, height);
        return operations.submit(Phase.END, () -> {
            resize.request();
            return null;
        })
            .thenCompose(ignored -> operations.submitWhenReady(Phase.FRAME, resize::ready, () -> {
                waitingForInput = "";
                return null;
            }));
    }

    public void requestWindowResize(int width, int height) {
        LwjglWindow.validateSize(width, height);
        requireClientThread();
        if (closed) throw new IllegalStateException("Client test has ended");
        new WindowResize(width, height).request();
    }

    public CompletableFuture<Void> useHeldItem() {
        return operations.submit(Phase.START, () -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.theWorld == null || mc.thePlayer == null) {
                throw new IllegalStateException("Using a held item requires an active world and player");
            }
            if (mc.currentScreen != null) throw new IllegalStateException(
                "Using a held item requires no active screen, found " + mc.currentScreen.getClass()
                    .getName());
            if (mc.thePlayer.getHeldItem() == null) throw new IllegalStateException("No item is equipped");
            int key = mc.gameSettings.keyBindUseItem.getKeyCode();
            if (key == 0) throw new IllegalStateException("The use-item control is unbound");
            LwjglInput.end();
            LwjglInput.binding(key, true);
            return key;
        })
            .thenCompose(key -> operations.submit(Phase.START, () -> {
                LwjglInput.binding(key, false);
                return null;
            }))
            .thenCompose(ignored -> operations.submit(Phase.END, () -> {
                LwjglInput.release();
                return null;
            }));
    }

    public CompletableFuture<File> capture(String checkpoint) {
        FrameCapture.validateCheckpoint(checkpoint);
        return operations.submit(Phase.FRAME, () -> captureFrame(checkpoint))
            .thenCompose(future -> future);
    }

    public void afterTest(Runnable action) {
        requireClientThread();
        cleanup.add(action);
    }

    public void requireClientThread() {
        if (Thread.currentThread() != clientThread) throw new IllegalStateException("Use an awaited client operation");
    }

    /** Internal lifecycle entry, called by the client runtime only */
    public static void tick(Phase phase) {
        ClientSession session = active;
        if (session == null) return;
        session.clientThread = Thread.currentThread();
        if (phase == Phase.FRAME) session.renderedFrames++;
        if (session.closed) {
            if (phase == Phase.FRAME) session.finish();
            return;
        }
        session.operations.dispatch(phase);
    }

    /** Records a real update/render failure without replacing it with a secondary capture error */
    public static boolean failActive(Throwable error) {
        ClientSession session = active;
        if (session == null) return false;
        if (session.failure == null) {
            session.failure = error;
            GuiScreen screen = Minecraft.getMinecraft().currentScreen;
            session.diagnostics.add(
                "failedScreen=" + (screen == null ? "<none>"
                    : screen.getClass()
                        .getName()));
        }
        return true;
    }

    /** Internal lifecycle diagnostics, retained in the active case and in the log even before a case attaches */
    public static void recordLifecycleDiagnostic(String message) {
        HorizonQAMod.LOG.info("CLIENT_TEST {}", message);
        ClientSession session = active;
        if (session != null) session.diagnostics.add(message);
    }

    private void finish() {
        if (captures == null) beginCleanup(true);
        if (cleanupError == null && restoringWindow != null && !restoringWindow.ready()) return;
        if (!captures.isDone()) return;
        Throwable captureError = null;
        try {
            captures.join();
        } catch (CompletionException | CancellationException e) {
            captureError = e instanceof CompletionException ? e.getCause() : e;
        }
        retainFatalCleanup(captureError);
        if (captureError != null) diagnostics.add("captureFailure=" + captureError);
        Throwable error = failure != null && !failureReported ? failure : cleanupError;
        if (error != null && cleanupError != null && error != cleanupError) error.addSuppressed(cleanupError);
        if (error != null && captureError != null && error != captureError) error.addSuppressed(captureError);
        completeTeardown(error == null ? captureError : error);
    }

    private void completeTeardown(Throwable error) {
        retainFatalCleanup(error);
        active = null;
        if (error != null) teardown.completeExceptionally(error);
        else teardown.complete(null);
        FatalErrors.rethrow(fatalCleanupError);
    }

    private void beginCleanup(boolean completedFrame) {
        if (!waitingForInput.isEmpty()) diagnostics.add(waitingForInput);
        windowDiagnostics.accept(diagnostics);
        CompletableFuture<File> finalCapture = CompletableFuture.completedFuture(null);
        GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        diagnostics.add(
            "lastScreen=" + (screen == null ? "<none>"
                : screen.getClass()
                    .getName()));
        try {
            if (failure != null)
                diagnostics.add("captureSkipped=client update/render failed, no completed frame available");
            else if (captureFailureFrame && completedFrame) finalCapture = captureFrame("final");
        } catch (Throwable t) {
            retainFatalCleanup(t);
            finalCapture = new CompletableFuture<>();
            finalCapture.completeExceptionally(t);
        }
        captures = CompletableFuture.allOf(frames.pendingWrites(), finalCapture);
        List<Runnable> teardownActions = new ArrayList<>();
        teardownActions.add(LwjglInput::end);
        teardownActions.addAll(cleanup);
        teardownActions.add(() -> ClientTestRuntime.setSoundEnabled(HorizonQAProperties.clientSoundEnabled()));
        teardownActions.add(
            () -> Minecraft.getMinecraft()
                .displayGuiScreen(null));
        if (originalWindowSize != null) teardownActions.add(() -> {
            restoringWindow = new WindowResize(originalWindowSize.x, originalWindowSize.y);
            restoringWindow.request();
        });
        cleanupError = runCleanup(teardownActions);
    }

    private final class WindowResize {

        private final int width;
        private final int height;
        private long readyFrame = -1;

        private WindowResize(int width, int height) {
            this.width = width;
            this.height = height;
        }

        private void request() {
            Point previous = new Point(Display.getWidth(), Display.getHeight());
            // Abort drags now, before another move can run against the old dimensions.
            if (!LwjglInput.hasActiveClick()) LwjglInput.end();
            LwjglWindow.resize(width, height);
            if (originalWindowSize == null) originalWindowSize = previous;
        }

        private boolean ready() {
            Minecraft mc = Minecraft.getMinecraft();
            waitingForInput = "waitingForWindow=" + width
                + "x"
                + height
                + ", display="
                + Display.getWidth()
                + "x"
                + Display.getHeight()
                + ", minecraft="
                + mc.displayWidth
                + "x"
                + mc.displayHeight;
            if (Display.getWidth() != width || Display.getHeight() != height
                || mc.displayWidth != width
                || mc.displayHeight != height) {
                readyFrame = -1;
                return false;
            }
            if (readyFrame < 0) readyFrame = renderedFrames;
            return renderedFrames > readyFrame;
        }
    }

    private Throwable runCleanup(List<Runnable> actions) {
        Throwable error = null;
        for (Runnable action : actions) {
            try {
                action.run();
            } catch (Throwable t) {
                retainFatalCleanup(t);
                if (error == null) error = t;
                else if (error != t) error.addSuppressed(t);
            }
        }
        return error;
    }

    private void retainFatalCleanup(Throwable error) {
        if (FatalErrors.isFatal(error) && fatalCleanupError == null) fatalCleanupError = (Error) error;
    }

    private CompletableFuture<File> captureFrame(String checkpoint) {
        if (failure != null) ClientSession.<RuntimeException>rethrow(failure);
        return frames.capture(checkpoint);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void rethrow(Throwable error) throws T {
        throw (T) error;
    }

}
