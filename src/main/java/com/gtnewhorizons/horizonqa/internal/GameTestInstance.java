package com.gtnewhorizons.horizonqa.internal;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.world.WorldServer;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.github.bsideup.jabel.Desugar;
import com.google.common.base.Ticker;
import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestAssumptionException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.GameTestInfrastructureException;
import com.gtnewhorizons.horizonqa.api.LabelResolutionException;
import com.gtnewhorizons.horizonqa.api.TestIsolationViolation;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.TickCallbackHandle;
import com.gtnewhorizons.horizonqa.api.event.AssertionFailed;
import com.gtnewhorizons.horizonqa.api.event.IsolationViolation;
import com.gtnewhorizons.horizonqa.api.event.TestFinished;
import com.gtnewhorizons.horizonqa.api.event.TestStarted;
import com.gtnewhorizons.horizonqa.api.event.TickCallbackStateChanged;
import com.gtnewhorizons.horizonqa.report.CaseTiming;
import com.gtnewhorizons.horizonqa.report.StepResult;
import com.gtnewhorizons.horizonqa.structure.HybridStructureTemplate;
import com.gtnewhorizons.horizonqa.structure.StructureAnnotations;
import com.gtnewhorizons.horizonqa.structure.StructurePlacer;

public class GameTestInstance {

    private static final Logger LOG = LogManager.getLogger("GameTest");

    private final GameTestDefinition definition;
    private final Ticker ticker;
    private final ElapsedTimer totalTime;
    private final ElapsedTimer executionTime;
    private final ElapsedTimer cleanupTime;
    private final int originX;
    private final int originY;
    private final int originZ;
    private final StructureAnnotations annotations;
    private final int templateSizeX;
    private final int templateSizeZ;
    private final int rotation;

    private GameTestStatus status = GameTestStatus.NOT_STARTED;
    private int tickCount = 0;
    private Throwable failureCause;
    private Throwable cleanupFailureCause;
    private String failureContext = "";
    private GameTestSequence sequence;
    private BooleanSupplier succeedWhen;
    private boolean succeedAtTimeout;
    private final List<EachTickCallback> eachTickCallbacks = new ArrayList<>();
    private final List<DelayedAction> delayedActions = new ArrayList<>();
    private final List<Runnable> cleanupCallbacks = new ArrayList<>();
    private final Deque<AsyncCleanup> asynchronousCleanup = new ArrayDeque<>();
    private CompletableFuture<?> cleanupInFlight;
    private int cleanupTicks;
    private Error fatalCleanupFailure;
    private boolean cleaningUp;
    private final List<String> warnings = new ArrayList<>();
    private final List<String> diagnostics = new ArrayList<>();
    private final TestEventRecorder recorder = new TestEventRecorder();

    private int failX, failY, failZ;
    private boolean hasFailPosition;

    public GameTestInstance(GameTestDefinition definition, int originX, int originY, int originZ) {
        this(definition, originX, originY, originZ, null);
    }

    public GameTestInstance(GameTestDefinition definition, int originX, int originY, int originZ,
        HybridStructureTemplate template) {
        this(definition, originX, originY, originZ, template, Ticker.systemTicker());
    }

    GameTestInstance(GameTestDefinition definition, int originX, int originY, int originZ,
        HybridStructureTemplate template, Ticker ticker) {
        this.ticker = ticker;
        totalTime = new ElapsedTimer(ticker);
        executionTime = new ElapsedTimer(ticker);
        cleanupTime = new ElapsedTimer(ticker);
        this.definition = definition;
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.annotations = template != null ? template.getAnnotations() : StructureAnnotations.EMPTY;
        this.templateSizeX = template != null ? template.getSizeX() : 0;
        this.templateSizeZ = template != null ? template.getSizeZ() : 0;
        this.rotation = definition != null ? definition.getRotation() : 0;
    }

    public void start(WorldServer world) {
        totalTime.start();
        executionTime.start();
        status = GameTestStatus.RUNNING;
        GameTestHelper helper = new GameTestHelper(this, world, originX, originY, originZ);
        recorder.record(
            () -> new TestStarted(
                recorder.clock()
                    .tick(),
                definition.getTestId(),
                new TestPos(originX, originY, originZ)));
        try {
            Object[] suppliedArguments = definition.getArguments();
            Object[] invocationArguments = new Object[suppliedArguments.length + 1];
            invocationArguments[0] = helper;
            System.arraycopy(suppliedArguments, 0, invocationArguments, 1, suppliedArguments.length);
            definition.getMethod()
                .invoke(null, invocationArguments);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            FatalErrors.rethrow(cause);
            fail(cause != null ? cause : e);
        } catch (Exception e) {
            fail(e);
        }
    }

    void failSetup(GameTestInfrastructureException cause) {
        if (status != GameTestStatus.NOT_STARTED) return;
        status = GameTestStatus.RUNNING;
        fail(cause);
    }

    void abortExecution(String message, Throwable cause) {
        if (status != GameTestStatus.RUNNING) return;
        GameTestInfrastructureException failure = new GameTestInfrastructureException("EXECUTION_ABORTED", message);
        if (cause != null) failure.initCause(cause);
        fail(failure);
    }

    public void tickStart() {
        if (status != GameTestStatus.RUNNING) return;
        tickCount++;
        recorder.clock()
            .advance();

        Iterator<DelayedAction> it = delayedActions.iterator();
        while (it.hasNext()) {
            DelayedAction action = it.next();
            if (tickCount >= action.triggerTick) {
                try {
                    action.action.run();
                } catch (Throwable t) {
                    FatalErrors.rethrow(t);
                    fail(t);
                    return;
                }
                it.remove();
            }
        }

        if (sequence != null) {
            try {
                sequence.tick(tickCount, TestPhase.START);
            } catch (Throwable t) {
                FatalErrors.rethrow(t);
                fail(t);
            }
        }
    }

    public void tickEnd() {
        if (cleaningUp) {
            pollCleanup();
            return;
        }
        if (status != GameTestStatus.RUNNING) return;

        if (!eachTickCallbacks.isEmpty()) {
            EachTickCallback[] callbacks = eachTickCallbacks.toArray(new EachTickCallback[0]);
            for (EachTickCallback callback : callbacks) {
                if (!callback.isEnabled()) continue;
                try {
                    callback.runCallback();
                    if (status != GameTestStatus.RUNNING) return;
                } catch (Throwable t) {
                    FatalErrors.rethrow(t);
                    setFailureContext("Per-tick callback '" + callback.name + "' failed");
                    fail(t);
                    return;
                }
            }
        }

        if (succeedWhen != null) {
            try {
                if (succeedWhen.getAsBoolean()) {
                    succeed();
                    return;
                }
            } catch (Throwable t) {
                FatalErrors.rethrow(t);
                fail(t);
                return;
            }
        }

        if (sequence != null) {
            try {
                sequence.tick(tickCount, TestPhase.END);
            } catch (Throwable t) {
                FatalErrors.rethrow(t);
                fail(t);
                return;
            }
        }
        if (status != GameTestStatus.RUNNING) return;

        if (tickCount >= definition.getTimeoutTicks()) {
            if (succeedAtTimeout) {
                succeed();
            } else if (succeedWhen != null) {
                fail("succeedWhen predicate did not return true within " + definition.getTimeoutTicks() + " ticks");
            } else {
                timeout();
            }
        }
    }

    public void scheduleDelayed(int delayTicks, Runnable action) {
        delayedActions.add(new DelayedAction(tickCount + delayTicks, action));
    }

    public void succeed() {
        if (status != GameTestStatus.RUNNING) return;
        status = GameTestStatus.PASSED;
        runCleanup();
    }

    public void fail(String message) {
        fail(new GameTestAssertException(message, originX, originY, originZ));
    }

    public void fail(Throwable cause) {
        if (status != GameTestStatus.RUNNING) return;
        if (cause instanceof GameTestAssumptionException assumption) {
            skip(assumption);
            return;
        }
        status = cause instanceof GameTestInfrastructureException ? GameTestStatus.ERROR : GameTestStatus.FAILED;
        failureCause = cause;
        if (cause instanceof GameTestAssertException gae && gae.hasPosition()) {
            failX = gae.getX();
            failY = gae.getY();
            failZ = gae.getZ();
            hasFailPosition = true;
        }
        final Throwable c = cause;
        recorder.record(() -> {
            String msg = failureMessage(c);
            String type = c != null ? c.getClass()
                .getName() : "java.lang.AssertionError";
            TestPos pos = hasFailPosition ? new TestPos(failX, failY, failZ) : null;
            return new AssertionFailed(
                recorder.clock()
                    .tick(),
                msg,
                type,
                pos);
        });
        String detail = failureMessage(cause);
        LOG.error("{}   {} - {}", status == GameTestStatus.ERROR ? "ERROR " : "FAILED", definition.getTestId(), detail);
        if (cause != null && !(cause instanceof GameTestAssertException)) {
            // Log4j's extended stack formatter can load mod classes through the wrong classloader
            LOG.error("Caused by:\n{}", ExceptionUtils.getStackTrace(cause));
        }
        runCleanup();
    }

    private void skip(GameTestAssumptionException assumption) {
        if (status != GameTestStatus.RUNNING) return;
        status = GameTestStatus.SKIPPED;
        failureCause = assumption;
        LOG.info("SKIPPED  {} - {}", definition.getTestId(), assumption.getMessage());
        runCleanup();
    }

    private void timeout() {
        if (status != GameTestStatus.RUNNING) return;
        String message = "Timed out after " + tickCount + " ticks";
        AssertionError lastAssertion = null;
        if (sequence != null) {
            message += ". " + sequence.describeActiveStep(tickCount);
            GameTestSequence.SequenceStepSnapshot activeStep = sequence.getActiveStep();
            if (activeStep != null) lastAssertion = activeStep.lastAssertion();
            sequence.failActiveStep(tickCount);
        }
        failureCause = new GameTestTimeoutException(message, lastAssertion);
        status = GameTestStatus.TIMED_OUT;
        LOG.warn("TIMEOUT  {} - {}", definition.getTestId(), message);
        runCleanup();
    }

    public void addCleanup(Runnable callback) {
        if (callback == null) throw new IllegalArgumentException("cleanup callback must not be null");
        cleanupCallbacks.add(callback);
    }

    /** Registers bounded teardown to run before synchronous restoration. */
    public void addAsyncCleanup(int maxTicks, Supplier<? extends CompletionStage<?>> callback) {
        if (maxTicks <= 0 || callback == null) throw new IllegalArgumentException("Invalid asynchronous cleanup");
        if (status.isDone()) throw new IllegalStateException("Cannot register asynchronous cleanup after execution");
        asynchronousCleanup.push(new AsyncCleanup(maxTicks, callback));
    }

    @Desugar
    private record AsyncCleanup(int maxTicks, Supplier<? extends CompletionStage<?>> action) {}

    public void addWarning(String message) {
        if (message != null) warnings.add(message);
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void addDiagnostic(String message) {
        diagnostics.add(message);
    }

    public List<String> getDiagnostics() {
        return diagnostics;
    }

    private void runCleanup() {
        executionTime.finish(isExecutionAborted());
        if (sequence != null) {
            sequence.cancelActiveOperation();
            sequence.interruptActiveStep(tickCount);
        }
        cleanupTime.start();
        cleaningUp = true;
        pollCleanup();
    }

    private void pollCleanup() {
        drainCleanup(null);
    }

    private void drainCleanup(String interruption) {
        while (!asynchronousCleanup.isEmpty()) {
            AsyncCleanup callback = asynchronousCleanup.element();
            try {
                if (cleanupInFlight == null) {
                    cleanupInFlight = callback.action()
                        .get()
                        .toCompletableFuture();
                    cleanupTicks = 0;
                }
                if (!cleanupInFlight.isDone()) {
                    if (interruption != null)
                        throw new GameTestInfrastructureException("CLEANUP_INTERRUPTED", interruption);
                    if (cleanupTicks++ < callback.maxTicks()) return;
                    throw new GameTestInfrastructureException(
                        "CLEANUP_TIMEOUT",
                        "Asynchronous teardown did not finish within " + callback.maxTicks() + " ticks");
                }
                cleanupInFlight.join();
            } catch (Throwable t) {
                Throwable cause = t instanceof CompletionException && t.getCause() != null ? t.getCause() : t;
                cleanupFailureCause = appendCleanupFailure(cleanupFailureCause, cause);
                if (fatalCleanupFailure == null && FatalErrors.isFatal(cause)) fatalCleanupFailure = (Error) cause;
                status = GameTestStatus.ERROR;
            }
            asynchronousCleanup.pop();
            cleanupInFlight = null;
        }
        try {
            runSynchronousCleanup();
        } finally {
            cleaningUp = false;
            cleanupTime.finish(cleanupFailureCause != null);
            totalTime.finish(isExecutionAborted() || cleanupFailureCause != null);
            recordFinished();
        }
        if (fatalCleanupFailure != null) throw fatalCleanupFailure;
        if (status == GameTestStatus.PASSED) LOG.info("PASSED   {}", definition.getTestId());
    }

    /** Finishes available cleanup when shutdown has removed the ticks needed to await client teardown */
    void interruptCleanup(String message) {
        if (cleaningUp) drainCleanup(message);
    }

    private void runSynchronousCleanup() {
        Throwable cleanupFailure = null;
        Error fatalFailure = null;
        List<Runnable> callbacks = new ArrayList<>(cleanupCallbacks);
        cleanupCallbacks.clear();
        for (Runnable cb : callbacks) {
            try {
                cb.run();
            } catch (TestIsolationViolation e) {
                cleanupFailure = appendCleanupFailure(cleanupFailure, e);
                recordIsolationViolation(e);
                LOG.error("Exception in cleanup callback for {}: {}", definition.getTestId(), e.getMessage(), e);
            } catch (Throwable t) {
                cleanupFailure = appendCleanupFailure(cleanupFailure, t);
                LOG.error("Exception in cleanup callback for {}: {}", definition.getTestId(), t.getMessage(), t);
                if (fatalFailure == null && FatalErrors.isFatal(t)) fatalFailure = (Error) t;
            }
        }
        if (cleanupFailure != null) {
            cleanupFailureCause = appendCleanupFailure(cleanupFailureCause, cleanupFailure);
            if (isExecutionAborted() && cleanupFailure != failureCause) failureCause.addSuppressed(cleanupFailure);
            status = GameTestStatus.ERROR;
        }
        if (fatalFailure != null) throw fatalFailure;
    }

    private static Throwable appendCleanupFailure(Throwable first, Throwable next) {
        if (first == null) {
            return next;
        }
        if (next != null && next != first) {
            first.addSuppressed(next);
        }
        return first;
    }

    private void recordIsolationViolation(TestIsolationViolation violation) {
        final TestIsolationViolation iv = violation;
        recorder.record(
            () -> new IsolationViolation(
                recorder.clock()
                    .tick(),
                iv.getClass()
                    .getSimpleName(),
                null,
                iv.getMessage()));
        LOG.error("ISOLATION {} - {}", definition.getTestId(), violation.getMessage());
    }

    private void recordFinished() {
        recorder.record(
            () -> new TestFinished(
                recorder.clock()
                    .tick(),
                definition.getTestId(),
                finishedStatusName(),
                recorder.clock()
                    .tick()));
    }

    private String finishedStatusName() {
        return switch (status) {
            case SKIPPED -> "skipped";
            case PASSED -> "passed";
            case FAILED -> "failed";
            case TIMED_OUT -> "timed out";
            case ERROR -> "error";
            default -> status.name()
                .toLowerCase();
        };
    }

    public void setSequence(GameTestSequence seq) {
        if (sequence != null) throw new IllegalStateException("A test can own only one sequence");
        this.sequence = java.util.Objects.requireNonNull(seq, "sequence");
    }

    ElapsedTimer newTimer() {
        return new ElapsedTimer(ticker);
    }

    /** Immutable wall-time observations, including asynchronous cleanup while it is in flight */
    public CaseTiming timing() {
        boolean interrupted = isExecutionAborted();
        return new CaseTiming(
            totalTime.snapshot(interrupted),
            executionTime.snapshot(interrupted),
            cleanupTime.snapshot(interrupted));
    }

    /** Structured step observations independent of whether diagnostic event recording is enabled */
    public List<StepResult> stepResults() {
        return sequence == null ? java.util.Collections.emptyList() : sequence.stepResults();
    }

    String describeProgress() {
        String phase = status.isDone() ? "cleanup" : "execution";
        double seconds = status.isDone() ? cleanupTime.snapshot()
            .seconds()
            : executionTime.snapshot()
                .seconds();
        if (!status.isDone() && sequence != null) {
            for (StepResult step : stepResults()) {
                if (!step.status()
                    .equals("RUNNING")
                    && !step.status()
                        .equals("PENDING"))
                    continue;
                phase = step.kind() + " " + step.label() + " [" + step.status() + "]";
                seconds = step.elapsed()
                    .seconds();
                break;
            }
        }
        return String.format(java.util.Locale.ROOT, "%s | %s | %.1f s elapsed", definition.getTestId(), phase, seconds);
    }

    int tickMultiplier() {
        return status == GameTestStatus.RUNNING && sequence != null ? sequence.tickMultiplier() : 1;
    }

    public void setSucceedWhen(BooleanSupplier predicate) {
        if (predicate == null) {
            throw new IllegalArgumentException("succeedWhen predicate must not be null");
        }
        if (this.succeedWhen != null) {
            throw new IllegalStateException("succeedWhen has already been set on this test");
        }
        this.succeedWhen = predicate;
    }

    public void setSucceedAtTimeout() {
        succeedAtTimeout = true;
    }

    public TickCallbackHandle addEachTickCallback(String name, Runnable callback, boolean enabled) {
        String normalizedName = normalizeCallbackName(name);
        if (callback == null) {
            throw new IllegalArgumentException("onEachTick callback must not be null");
        }
        EachTickCallback registration = new EachTickCallback(normalizedName, callback, enabled);
        eachTickCallbacks.add(registration);
        registration.recordState(enabled ? "registered-enabled" : "registered-disabled");
        return registration;
    }

    void setFailureContext(String context) {
        failureContext = context == null ? "" : context.trim();
    }

    private static String normalizeCallbackName(String name) {
        if (name == null || name.trim()
            .isEmpty()) {
            throw new IllegalArgumentException("onEachTick name must not be blank");
        }
        return name.trim();
    }

    private String failureMessage(Throwable cause) {
        String detail = cause != null && cause.getMessage() != null ? cause.getMessage() : "unknown";
        return failureContext.isEmpty() ? detail : failureContext + ": " + detail;
    }

    private final class EachTickCallback implements TickCallbackHandle {

        private final String name;
        private final Runnable callback;
        private boolean enabled;
        private boolean removed;

        private EachTickCallback(String name, Runnable callback, boolean enabled) {
            this.name = name;
            this.callback = callback;
            this.enabled = enabled;
        }

        private void runCallback() {
            callback.run();
        }

        @Override
        public void enable() {
            if (removed || enabled) return;
            enabled = true;
            recordState("enabled");
        }

        @Override
        public void disable() {
            if (removed || !enabled) return;
            enabled = false;
            recordState("disabled");
        }

        @Override
        public void remove() {
            if (removed) return;
            removed = true;
            enabled = false;
            eachTickCallbacks.remove(this);
            recordState("removed");
        }

        @Override
        public boolean isEnabled() {
            return enabled && !removed;
        }

        @Override
        public boolean isRemoved() {
            return removed;
        }

        private void recordState(String state) {
            recorder.record(
                () -> new TickCallbackStateChanged(
                    recorder.clock()
                        .tick(),
                    name,
                    state));
        }
    }

    public boolean isDone() {
        return status.isDone() && !cleaningUp;
    }

    public GameTestStatus getStatus() {
        return status;
    }

    public GameTestDefinition getDefinition() {
        return definition;
    }

    public Throwable getFailureCause() {
        return failureCause;
    }

    public Throwable getCleanupFailureCause() {
        return cleanupFailureCause;
    }

    public boolean isExecutionAborted() {
        return failureCause instanceof GameTestInfrastructureException infrastructure
            && "EXECUTION_ABORTED".equals(infrastructure.kind());
    }

    public String getFailureContext() {
        return failureContext;
    }

    public int getOriginX() {
        return originX;
    }

    public int getOriginY() {
        return originY;
    }

    public int getOriginZ() {
        return originZ;
    }

    public int getTickCount() {
        return tickCount;
    }

    public boolean hasFailPosition() {
        return hasFailPosition;
    }

    public int getFailX() {
        return failX;
    }

    public int getFailY() {
        return failY;
    }

    public int getFailZ() {
        return failZ;
    }

    public TestEventRecorder getRecorder() {
        return recorder;
    }

    public TestPos resolveLabel(String label) {
        TestPos pos = annotations.get(label);
        if (pos == null) {
            String templateName = definition != null ? definition.getTemplateName() : "<unknown>";
            String testId = definition != null ? definition.getTestId() : "<unknown>";
            throw new LabelResolutionException(
                "Unknown label '" + label
                    + "' in template '"
                    + templateName
                    + "' for test '"
                    + testId
                    + "'; available: "
                    + annotations.availableLabels());
        }
        int rx = StructurePlacer.rotatedLocalX(pos.x(), pos.z(), templateSizeX, templateSizeZ, rotation);
        int rz = StructurePlacer.rotatedLocalZ(pos.x(), pos.z(), templateSizeX, templateSizeZ, rotation);
        return new TestPos(rx, pos.y(), rz);
    }

    @Desugar
    private record DelayedAction(int triggerTick, Runnable action) {

    }
}
