package com.gtnewhorizons.horizonqa.internal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;

import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.api.MultiplayerScenario;
import com.gtnewhorizons.horizonqa.api.event.SequenceStepFinished;
import com.gtnewhorizons.horizonqa.api.event.SequenceStepStarted;
import com.gtnewhorizons.horizonqa.report.StepResult;

/**
 * Ordered steps for a single test, created by
 * {@link com.gtnewhorizons.horizonqa.api.GameTestHelper#startSequence() GameTestHelper.startSequence()}.
 * Actions run once and waits retry assertion failures. Keep state changes outside retryable assertions.
 *
 * <p>
 * Steps default to END, after the world tick. Use {@link #thenExecuteAtStart(Runnable)} to supply
 * input before the world ticks. Insert {@link #thenIdle(int) thenIdle(1)} between an END step and
 * the next START step. Finish a successful sequence with {@link #thenSucceed()}.
 */
public class GameTestSequence {

    private final GameTestInstance instance;
    private final Deque<SequenceStep> pendingSteps = new ArrayDeque<>();
    private final List<SequenceStep> steps = new ArrayList<>();
    private final List<Runnable> endActions = new ArrayList<>();
    private long currentScheduledTick = 0;
    private long lastScheduledTick = -1;
    private TestPhase lastPhase = null;
    private boolean hasEvents = false;

    public GameTestSequence(GameTestInstance instance) {
        this.instance = instance;
    }

    public GameTestSequence thenIdle(int ticks) {
        return thenIdle(null, ticks);
    }

    /**
     * Advances the schedule by a nonnegative tick count. A positive interval appears in reports under the supplied
     * label.
     */
    public GameTestSequence thenIdle(String label, int ticks) {
        if (ticks < 0) throw new IllegalArgumentException("ticks must not be negative");
        currentScheduledTick += ticks;
        if (ticks > 0) {
            SequenceStep idle = new SequenceStep(
                steps.size() + 1,
                currentScheduledTick,
                -1,
                TestPhase.END,
                StepKind.IDLE,
                label == null ? "idle " + ticks + " ticks" : normalizeLabel(label),
                captureSource(),
                () -> {},
                false,
                instance.newTimer(),
                StepOperation.GENERAL);
            pendingSteps.add(idle);
            steps.add(idle);
        }
        return this;
    }

    public GameTestSequence thenExecute(Runnable action) {
        return thenExecuteAtEnd(action);
    }

    public GameTestSequence thenExecute(String label, Runnable action) {
        return thenExecuteAtEnd(label, action);
    }

    /**
     * Starts one asynchronous operation at END and consumes its result on the test thread.
     * The next step waits for completion. The supplier is called exactly once
     */
    public GameTestSequence thenExecuteAsync(String label, int maxTicks,
        Supplier<? extends CompletionStage<?>> action) {
        return thenExecuteAsync(StepOperation.ASYNC_ACTION, label, maxTicks, action);
    }

    /**
     * Retries completed assertion failures at END, with at most one operation in flight.
     * Other exceptions fail immediately with their original cause. The budget includes time in flight
     */
    public GameTestSequence thenWaitUntilAsync(String label, int maxTicks,
        Supplier<? extends CompletionStage<?>> assertion) {
        return thenWaitUntilAsync(StepOperation.ASYNC_WAIT, label, maxTicks, assertion);
    }

    public GameTestSequence thenExecuteAsync(StepOperation operation, String label, int maxTicks,
        Supplier<? extends CompletionStage<?>> action) {
        return addAsyncStep(operation, label, maxTicks, action, StepKind.EXECUTE);
    }

    public GameTestSequence thenWaitUntilAsync(StepOperation operation, String label, int maxTicks,
        Supplier<? extends CompletionStage<?>> assertion) {
        return addAsyncStep(operation, label, maxTicks, assertion, StepKind.WAIT_UNTIL);
    }

    private GameTestSequence addAsyncStep(StepOperation operation, String label, int maxTicks,
        Supplier<? extends CompletionStage<?>> action, StepKind kind) {
        validateMaxTicks(maxTicks);
        if (action == null) throw new IllegalArgumentException("sequence action must not be null");
        register(TestPhase.END, kind, label, () -> {}, maxTicks, false, operation).asyncAction = action;
        return this;
    }

    public GameTestSequence thenServerAction(String label, Runnable action) {
        register(TestPhase.END, StepKind.EXECUTE, label, action, -1, false, StepOperation.SERVER_ACTION);
        return this;
    }

    public GameTestSequence thenServerWait(String label, int maxTicks, Runnable condition) {
        return thenWaitUntilAccelerated(label, maxTicks, 1, condition);
    }

    private enum ExecutionSide {
        CLIENT,
        SERVER
    }

    public enum StepOperation {

        GENERAL(ExecutionSide.SERVER),
        ASYNC_ACTION(ExecutionSide.SERVER),
        ASYNC_WAIT(ExecutionSide.SERVER),
        USE_ITEM(ExecutionSide.CLIENT),
        SCREEN_WAIT(ExecutionSide.CLIENT),
        HOVER(ExecutionSide.CLIENT),
        CLICK(ExecutionSide.CLIENT),
        RIGHT_CLICK(ExecutionSide.CLIENT),
        SHIFT_CLICK(ExecutionSide.CLIENT),
        SCROLL(ExecutionSide.CLIENT),
        KEY(ExecutionSide.CLIENT),
        ESCAPE(ExecutionSide.CLIENT),
        CAPTURE(ExecutionSide.CLIENT),
        WINDOW_RESIZE(ExecutionSide.CLIENT),
        CLIENT_ACTION(ExecutionSide.CLIENT),
        CLIENT_WAIT(ExecutionSide.CLIENT),
        SERVER_ACTION(ExecutionSide.SERVER),
        SERVER_WAIT(ExecutionSide.SERVER),
        DRAG(ExecutionSide.CLIENT);

        private final ExecutionSide side;

        StepOperation(ExecutionSide side) {
            this.side = side;
        }
    }

    public GameTestSequence thenExecuteAtStart(Runnable action) {
        return thenExecuteAtStart(null, action);
    }

    public GameTestSequence thenExecuteAtStart(String label, Runnable action) {
        return addStep(TestPhase.START, StepKind.EXECUTE, label, action, -1);
    }

    public GameTestSequence thenExecuteAtEnd(Runnable action) {
        return thenExecuteAtEnd(null, action);
    }

    public GameTestSequence thenExecuteAtEnd(String label, Runnable action) {
        return addStep(TestPhase.END, StepKind.EXECUTE, label, action, -1);
    }

    public GameTestSequence thenExecuteFor(int ticks, Runnable action) {
        return thenExecuteForAtEnd(ticks, action);
    }

    public GameTestSequence thenExecuteForAtStart(int ticks, Runnable action) {
        for (int i = 0; i < ticks; i++) {
            addStep(TestPhase.START, StepKind.EXECUTE, null, action, -1);
            if (i + 1 < ticks) thenIdle(1);
        }
        return this;
    }

    public GameTestSequence thenExecuteForAtEnd(int ticks, Runnable action) {
        for (int i = 0; i < ticks; i++) {
            addStep(TestPhase.END, StepKind.EXECUTE, null, action, -1);
            if (i + 1 < ticks) thenIdle(1);
        }
        return this;
    }

    public GameTestSequence thenWaitUntil(Runnable condition) {
        return thenWaitUntilAtEnd(condition);
    }

    public GameTestSequence thenWaitUntil(String label, Runnable condition) {
        return thenWaitUntilAtEnd(label, condition);
    }

    public GameTestSequence thenWaitUntil(int maxTicks, Runnable condition) {
        return thenWaitUntilAtEnd(maxTicks, condition);
    }

    public GameTestSequence thenWaitUntil(String label, int maxTicks, Runnable condition) {
        return thenWaitUntilAtEnd(label, maxTicks, condition);
    }

    /**
     * Waits on server assertions at END while requesting full server ticks at the given rate.
     * The budget counts simulated server ticks. Only this running step requests acceleration.
     * Callbacks must observe server state without submitting client work
     */
    public GameTestSequence thenWaitUntilAccelerated(String label, int maxTicks, int multiplier, Runnable condition) {
        if (multiplier < 1 || multiplier > HorizonQAProperties.MAX_TURBO_MULTIPLIER) {
            throw new IllegalArgumentException("Tick multiplier must be between 1 and 100");
        }
        validateMaxTicks(maxTicks);
        register(
            TestPhase.END,
            StepKind.WAIT_UNTIL,
            label,
            condition,
            maxTicks,
            false,
            StepOperation.SERVER_WAIT).tickMultiplier = multiplier;
        return this;
    }

    int tickMultiplier() {
        SequenceStep step = pendingSteps.peek();
        return step != null && step.state == StepState.RUNNING ? step.tickMultiplier : 1;
    }

    public GameTestSequence thenWaitUntilAtStart(Runnable condition) {
        return thenWaitUntilAtStart(null, condition);
    }

    public GameTestSequence thenWaitUntilAtStart(String label, Runnable condition) {
        return addStep(TestPhase.START, StepKind.WAIT_UNTIL, label, condition, -1);
    }

    public GameTestSequence thenWaitUntilAtEnd(Runnable condition) {
        return thenWaitUntilAtEnd(null, condition);
    }

    public GameTestSequence thenWaitUntilAtEnd(String label, Runnable condition) {
        return addStep(TestPhase.END, StepKind.WAIT_UNTIL, label, condition, -1);
    }

    public GameTestSequence thenWaitUntilAtStart(int maxTicks, Runnable condition) {
        return thenWaitUntilAtStart(null, maxTicks, condition);
    }

    public GameTestSequence thenWaitUntilAtStart(String label, int maxTicks, Runnable condition) {
        validateMaxTicks(maxTicks);
        return addStep(TestPhase.START, StepKind.WAIT_UNTIL, label, condition, maxTicks);
    }

    public GameTestSequence thenWaitUntilAtEnd(int maxTicks, Runnable condition) {
        return thenWaitUntilAtEnd(null, maxTicks, condition);
    }

    public GameTestSequence thenWaitUntilAtEnd(String label, int maxTicks, Runnable condition) {
        validateMaxTicks(maxTicks);
        return addStep(TestPhase.END, StepKind.WAIT_UNTIL, label, condition, maxTicks);
    }

    public void thenSucceed() {
        addStep(TestPhase.END, StepKind.EXECUTE, "succeed test", instance::succeed, -1, true);
    }

    public void thenFail(String message) {
        addStep(TestPhase.END, StepKind.EXECUTE, "fail test", () -> instance.fail(message), -1, true);
    }

    /** Immutable snapshots of all sequence steps in declaration order. */
    public List<SequenceStepSnapshot> getSteps() {
        List<SequenceStepSnapshot> snapshots = new ArrayList<>(steps.size());
        for (SequenceStep step : steps) {
            snapshots.add(step.snapshot(steps.size()));
        }
        return Collections.unmodifiableList(snapshots);
    }

    /** The blocking or next scheduled step, or {@code null} after the sequence has completed. */
    public SequenceStepSnapshot getActiveStep() {
        SequenceStep step = pendingSteps.peek();
        return step != null ? step.snapshot(steps.size()) : null;
    }

    String describeActiveStep(long currentTick) {
        SequenceStepSnapshot step = getActiveStep();
        if (step == null) return "Sequence has no remaining step";

        StringBuilder message = new StringBuilder("Sequence blocked at ");
        message.append(step.describe());
        if (step.state() == StepState.PENDING && currentTick < step.scheduledTick()) {
            message.append("; scheduled for tick ")
                .append(step.scheduledTick());
        } else if (step.startedTick() >= 0) {
            message.append("; active since tick ")
                .append(step.startedTick());
        }
        if (step.attempts() > 0) {
            message.append("; attempts: ")
                .append(step.attempts());
        }
        appendLastAssertion(message, step.lastAssertion());
        return message.toString();
    }

    private GameTestSequence addStep(TestPhase phase, StepKind kind, String label, Runnable action, int maxTicks) {
        return addStep(phase, kind, label, action, maxTicks, false);
    }

    private GameTestSequence addStep(TestPhase phase, StepKind kind, String label, Runnable action, int maxTicks,
        boolean endsTest) {
        register(phase, kind, label, action, maxTicks, endsTest, StepOperation.GENERAL);
        return this;
    }

    private SequenceStep register(TestPhase phase, StepKind kind, String label, Runnable action, int maxTicks,
        boolean endsTest, StepOperation operation) {
        if (action == null) throw new IllegalArgumentException("sequence action must not be null");
        long tick = resolveEventTick(phase);
        if (lastPhase == TestPhase.END && phase == TestPhase.START && tick == lastScheduledTick) {
            throw new IllegalStateException(
                "Cannot schedule a START-phase sequence event after an END-phase event at the same tick. "
                    + "Insert thenIdle(1) before the START-phase event.");
        }
        SequenceStep step = new SequenceStep(
            steps.size() + 1,
            tick,
            maxTicks,
            phase,
            kind,
            normalizeLabel(label),
            captureSource(),
            action,
            endsTest,
            instance.newTimer(),
            operation);
        pendingSteps.add(step);
        steps.add(step);
        currentScheduledTick = tick;
        lastScheduledTick = tick;
        lastPhase = phase;
        hasEvents = true;
        return step;
    }

    private long resolveEventTick(TestPhase phase) {
        if (hasEvents) return Math.max(1, currentScheduledTick);
        if (currentScheduledTick <= 0) return 1;
        return phase == TestPhase.START ? currentScheduledTick + 1 : currentScheduledTick;
    }

    private static void validateMaxTicks(int maxTicks) {
        if (maxTicks <= 0) throw new IllegalArgumentException("maxTicks must be greater than zero");
    }

    // Breaking on phase mismatch is safe because the ordering constraint (START before END at the
    // same tick, ticks always ascending) guarantees remaining steps are either same-tick later-phase
    // or a later tick — both will be processed by the matching phase call.
    void tick(long currentTick, TestPhase phase) {
        while (!pendingSteps.isEmpty() && !instance.getStatus()
            .isDone()) {
            SequenceStep head = pendingSteps.peek();
            if (head.kind == StepKind.IDLE) {
                if (head.start(currentTick)) recordStarted(head);
                if (currentTick < head.scheduledTick) break;
                head.complete(currentTick);
                recordFinished(head);
                pendingSteps.poll();
                continue;
            }
            if (currentTick < head.scheduledTick) break;
            if (head.phase != phase) break;

            if (head.start(currentTick)) recordStarted(head);
            if (head.asyncAction != null) {
                if (!tickAsync(head, currentTick)) break;
                continue;
            }
            if (head.kind == StepKind.WAIT_UNTIL) {
                head.attempts++;
                try {
                    head.action.run();
                    long schedulingDelay = currentTick - head.scheduledTick;
                    head.complete(currentTick);
                    recordFinished(head);
                    pendingSteps.poll();
                    shiftPendingSteps(schedulingDelay);
                } catch (AssertionError e) {
                    head.lastAssertion = e;
                    if (head.deadlineTick >= 0 && currentTick >= head.deadlineTick) {
                        head.fail(currentTick);
                        recordFinished(head);
                        throw new SequenceStepTimeoutException(head.snapshot(steps.size()), e);
                    }
                    break;
                } catch (RuntimeException | Error e) {
                    head.fail(currentTick);
                    recordFinished(head);
                    setFailureContext(head);
                    throw e;
                }
            } else {
                head.attempts++;
                if (head.endsTest) {
                    head.complete(currentTick);
                    recordFinished(head);
                    pendingSteps.poll();
                    head.action.run();
                    continue;
                }
                try {
                    head.action.run();
                    head.complete(currentTick);
                    recordFinished(head);
                    pendingSteps.poll();
                } catch (RuntimeException | Error e) {
                    head.fail(currentTick);
                    recordFinished(head);
                    setFailureContext(head);
                    throw e;
                }
            }
        }
    }

    private boolean tickAsync(SequenceStep step, long currentTick) {
        try {
            if (step.inFlight == null) {
                step.attempts++;
                step.inFlight = step.asyncAction.get()
                    .toCompletableFuture();
            }
            if (step.inFlight.isDone()) {
                try {
                    step.inFlight.join();
                } catch (CompletionException e) {
                    GameTestSequence.<RuntimeException>rethrow(unwrapCompletion(e));
                }
                long delay = currentTick - step.scheduledTick;
                step.complete(currentTick);
                recordFinished(step);
                pendingSteps.poll();
                shiftPendingSteps(delay);
                return true;
            }
        } catch (AssertionError e) {
            if (step.kind != StepKind.WAIT_UNTIL) {
                failAsync(step, currentTick);
                throw e;
            }
            step.lastAssertion = e;
            step.inFlight = null;
        } catch (Throwable e) {
            failAsync(step, currentTick);
            GameTestSequence.<RuntimeException>rethrow(e);
        }
        if (currentTick >= step.deadlineTick) {
            failAsync(step, currentTick);
            throw new SequenceStepTimeoutException(step.snapshot(steps.size()), step.lastAssertion);
        }
        return false;
    }

    private void failAsync(SequenceStep step, long currentTick) {
        cancelActiveOperation();
        step.fail(currentTick);
        recordFinished(step);
        setFailureContext(step);
    }

    static Throwable unwrapCompletion(Throwable error) {
        Throwable cause = error;
        while ((cause instanceof CompletionException || cause instanceof java.util.concurrent.ExecutionException)
            && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void rethrow(Throwable error) throws T {
        throw (T) error;
    }

    void requireExecuting() {
        if (instance.getStatus()
            .isDone()) throw new IllegalStateException("Test execution has ended");
    }

    /** Invalidate work owned by this sequence before any asynchronous teardown can delay cleanup */
    public void onExecutionEnd(Runnable action) {
        requireExecuting();
        endActions.add(java.util.Objects.requireNonNull(action, "action"));
    }

    void endExecution(long currentTick) {
        for (Runnable action : endActions) {
            try {
                action.run();
            } catch (Throwable failure) {
                instance.recordCleanupFailure(failure);
            }
        }
        endActions.clear();
        cancelActiveOperation();
        interruptActiveStep(currentTick);
    }

    private void cancelActiveOperation() {
        SequenceStep step = pendingSteps.peek();
        if (step != null && step.inFlight != null) step.inFlight.cancel(false);
    }

    void failActiveStep(long currentTick) {
        SequenceStep step = pendingSteps.peek();
        if (step == null || step.state == StepState.COMPLETED || step.state == StepState.FAILED) return;
        step.fail(currentTick);
        recordFinished(step);
    }

    private void interruptActiveStep(long currentTick) {
        SequenceStep step = pendingSteps.peek();
        if (step == null || step.state != StepState.RUNNING) return;
        step.state = StepState.INTERRUPTED;
        step.completedTick = currentTick;
        step.elapsed.finish(true);
        recordFinished(step);
    }

    public List<StepResult> stepResults() {
        List<StepResult> results = new ArrayList<>(steps.size());
        for (SequenceStep step : steps) {
            long end = step.completedTick < 0 ? instance.getTickCount() : step.completedTick;
            long ticks = step.startedTick < 0 ? 0 : Math.max(0, end - step.startedTick + 1);
            results.add(
                new StepResult(
                    step.index,
                    displayLabel(step),
                    step.kind.name(),
                    step.phase.name(),
                    step.state.name(),
                    step.attempts,
                    ticks,
                    step.tickMultiplier,
                    step.elapsed.snapshot(),
                    step.source.toString(),
                    step.operation.name(),
                    step.operation.side.name()));
        }
        return Collections.unmodifiableList(results);
    }

    private void recordStarted(SequenceStep step) {
        String displayLabel = displayLabel(step);
        instance.getRecorder()
            .record(
                () -> new SequenceStepStarted(
                    instance.getRecorder()
                        .clock()
                        .tick(),
                    step.index,
                    steps.size(),
                    displayLabel,
                    step.kind.name(),
                    step.phase.name(),
                    step.scheduledTick,
                    step.source.toString()));
    }

    private void recordFinished(SequenceStep step) {
        String displayLabel = displayLabel(step);
        long elapsedTicks = step.startedTick < 0 ? 0 : step.completedTick - step.startedTick + 1;
        String outcome = switch (step.state) {
            case COMPLETED -> "completed";
            case FAILED -> "failed";
            case INTERRUPTED -> "interrupted";
            default -> throw new IllegalStateException("Cannot record unfinished sequence step");
        };
        instance.getRecorder()
            .record(
                () -> new SequenceStepFinished(
                    instance.getRecorder()
                        .clock()
                        .tick(),
                    step.index,
                    steps.size(),
                    displayLabel,
                    outcome,
                    step.attempts,
                    elapsedTicks));
    }

    private void setFailureContext(SequenceStep step) {
        instance.setFailureContext(
            "Sequence " + step.snapshot(steps.size())
                .describe() + " failed");
    }

    private static String displayLabel(SequenceStep step) {
        return step.label.isEmpty() ? step.source.toString() : step.label;
    }

    private void shiftPendingSteps(long ticks) {
        if (ticks <= 0) return;
        // Steps are stored at declaration-time absolute ticks. Rebase them after a wait finishes late so
        // explicit thenIdle gaps remain relative to the wait's actual completion.
        for (SequenceStep step : pendingSteps) {
            step.scheduledTick += ticks;
        }
    }

    private static String normalizeLabel(String label) {
        if (label == null) return "";
        return label.trim();
    }

    private static SourceLocation captureSource() {
        StackTraceElement[] trace = new Throwable().getStackTrace();
        String sequenceClass = GameTestSequence.class.getName();
        String clientScenarioClass = "com.gtnewhorizons.horizonqa.api.client.ClientScenario";
        for (StackTraceElement frame : trace) {
            String owner = frame.getClassName();
            if (!owner.equals(sequenceClass) && !owner.equals(clientScenarioClass)
                && !owner.startsWith(clientScenarioClass + "$")
                && !owner.equals(MultiplayerScenario.class.getName())) {
                return new SourceLocation(owner, frame.getFileName(), frame.getLineNumber());
            }
        }
        return new SourceLocation("unknown", "Unknown Source", -1);
    }

    private static void appendLastAssertion(StringBuilder message, AssertionError assertion) {
        if (assertion == null) return;
        String assertionMessage = assertion.getMessage();
        message.append("; last assertion: ");
        message.append(
            assertionMessage == null || assertionMessage.isEmpty() ? assertion.getClass()
                .getName() : assertionMessage);
    }

    public enum StepKind {
        EXECUTE,
        WAIT_UNTIL,
        IDLE
    }

    public enum StepState {
        PENDING,
        RUNNING,
        COMPLETED,
        FAILED,
        INTERRUPTED
    }

    public static final class SourceLocation {

        private final String className;
        private final String fileName;
        private final int lineNumber;

        SourceLocation(String className, String fileName, int lineNumber) {
            this.className = className;
            this.fileName = fileName;
            this.lineNumber = lineNumber;
        }

        public String className() {
            return className;
        }

        public String fileName() {
            return fileName;
        }

        public int lineNumber() {
            return lineNumber;
        }

        @Override
        public String toString() {
            return lineNumber >= 0 ? fileName + ":" + lineNumber : fileName;
        }
    }

    public static final class SequenceStepSnapshot {

        private final int index;
        private final int totalSteps;
        private final long scheduledTick;
        private final int maxTicks;
        private final long deadlineTick;
        private final long startedTick;
        private final long completedTick;
        private final int attempts;
        private final TestPhase phase;
        private final StepKind kind;
        private final StepState state;
        private final String label;
        private final SourceLocation source;
        private final AssertionError lastAssertion;

        SequenceStepSnapshot(int index, int totalSteps, long scheduledTick, int maxTicks, long deadlineTick,
            long startedTick, long completedTick, int attempts, TestPhase phase, StepKind kind, StepState state,
            String label, SourceLocation source, AssertionError lastAssertion) {
            this.index = index;
            this.totalSteps = totalSteps;
            this.scheduledTick = scheduledTick;
            this.maxTicks = maxTicks;
            this.deadlineTick = deadlineTick;
            this.startedTick = startedTick;
            this.completedTick = completedTick;
            this.attempts = attempts;
            this.phase = phase;
            this.kind = kind;
            this.state = state;
            this.label = label;
            this.source = source;
            this.lastAssertion = lastAssertion;
        }

        public int index() {
            return index;
        }

        public int totalSteps() {
            return totalSteps;
        }

        public long scheduledTick() {
            return scheduledTick;
        }

        public int maxTicks() {
            return maxTicks;
        }

        public long deadlineTick() {
            return deadlineTick;
        }

        public long startedTick() {
            return startedTick;
        }

        public long completedTick() {
            return completedTick;
        }

        public int attempts() {
            return attempts;
        }

        public TestPhase phase() {
            return phase;
        }

        public StepKind kind() {
            return kind;
        }

        public StepState state() {
            return state;
        }

        public String label() {
            return label;
        }

        public SourceLocation source() {
            return source;
        }

        public AssertionError lastAssertion() {
            return lastAssertion;
        }

        public String describe() {
            StringBuilder description = new StringBuilder();
            description.append("step ")
                .append(index)
                .append('/')
                .append(totalSteps)
                .append(' ');
            if (!label.isEmpty()) description.append('"')
                .append(label)
                .append("\" ");
            description.append('(')
                .append(kind)
                .append(' ')
                .append(phase)
                .append(" at ")
                .append(source)
                .append(')');
            return description.toString();
        }
    }

    private static final class SequenceStep {

        final int index;
        long scheduledTick;
        final int maxTicks;
        final TestPhase phase;
        final StepKind kind;
        final String label;
        final SourceLocation source;
        final Runnable action;
        Supplier<? extends CompletionStage<?>> asyncAction;
        CompletableFuture<?> inFlight;
        final boolean endsTest;
        final ElapsedTimer elapsed;
        StepState state = StepState.PENDING;
        long deadlineTick = -1;
        long startedTick = -1;
        long completedTick = -1;
        int attempts;
        int tickMultiplier = 1;
        final StepOperation operation;
        AssertionError lastAssertion;

        SequenceStep(int index, long scheduledTick, int maxTicks, TestPhase phase, StepKind kind, String label,
            SourceLocation source, Runnable action, boolean endsTest, ElapsedTimer elapsed, StepOperation operation) {
            this.operation = java.util.Objects.requireNonNull(operation);
            this.elapsed = elapsed;
            this.index = index;
            this.scheduledTick = scheduledTick;
            this.maxTicks = maxTicks;
            this.phase = phase;
            this.kind = kind;
            this.label = label;
            this.source = source;
            this.action = action;
            this.endsTest = endsTest;
        }

        boolean start(long currentTick) {
            if (state != StepState.PENDING) return false;
            state = StepState.RUNNING;
            elapsed.start();
            startedTick = currentTick;
            if (maxTicks > 0) deadlineTick = currentTick + maxTicks - 1L;
            return true;
        }

        void complete(long currentTick) {
            elapsed.finish(false);
            state = StepState.COMPLETED;
            completedTick = currentTick;
        }

        void fail(long currentTick) {
            elapsed.finish(false);
            state = StepState.FAILED;
            completedTick = currentTick;
        }

        SequenceStepSnapshot snapshot(int totalSteps) {
            return new SequenceStepSnapshot(
                index,
                totalSteps,
                scheduledTick,
                maxTicks,
                deadlineTick,
                startedTick,
                completedTick,
                attempts,
                phase,
                kind,
                state,
                label,
                source,
                lastAssertion);
        }
    }
}
