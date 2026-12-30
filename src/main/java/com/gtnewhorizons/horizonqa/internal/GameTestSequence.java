package com.gtnewhorizons.horizonqa.internal;

import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;

/**
 * Binary adapter for tests compiled when the fluent sequence API returned this concrete class.
 * Keep the old return types on every step, including overloads now provided by interface defaults.
 *
 * @deprecated New tests should use {@link com.gtnewhorizons.horizonqa.api.GameTestSequence}.
 */
@Deprecated
public final class GameTestSequence {

    private final SequenceRunner runner;

    public GameTestSequence(SequenceRunner runner) {
        this.runner = runner;
    }

    public GameTestSequence thenIdle(int ticks) {
        runner.thenIdle(ticks);
        return this;
    }

    public GameTestSequence thenIdle(String label, int ticks) {
        runner.thenIdle(label, ticks);
        return this;
    }

    public GameTestSequence thenExecute(Runnable action) {
        runner.thenExecute(action);
        return this;
    }

    public GameTestSequence thenExecute(String label, Runnable action) {
        runner.thenExecute(label, action);
        return this;
    }

    public GameTestSequence thenExecuteAsync(String label, int maxTicks,
        Supplier<? extends CompletionStage<?>> action) {
        runner.thenExecuteAsync(label, maxTicks, action);
        return this;
    }

    public GameTestSequence thenWaitUntilAsync(String label, int maxTicks,
        Supplier<? extends CompletionStage<?>> assertion) {
        runner.thenWaitUntilAsync(label, maxTicks, assertion);
        return this;
    }

    public GameTestSequence thenServerAction(String label, Runnable action) {
        runner.thenServerAction(label, action);
        return this;
    }

    public GameTestSequence thenServerWait(String label, int maxTicks, Runnable condition) {
        runner.thenServerWait(label, maxTicks, condition);
        return this;
    }

    public GameTestSequence thenExecuteAtStart(Runnable action) {
        runner.thenExecuteAtStart(action);
        return this;
    }

    public GameTestSequence thenExecuteAtStart(String label, Runnable action) {
        runner.thenExecuteAtStart(label, action);
        return this;
    }

    public GameTestSequence thenExecuteAtEnd(Runnable action) {
        runner.thenExecuteAtEnd(action);
        return this;
    }

    public GameTestSequence thenExecuteAtEnd(String label, Runnable action) {
        runner.thenExecuteAtEnd(label, action);
        return this;
    }

    public GameTestSequence thenExecuteFor(int ticks, Runnable action) {
        runner.thenExecuteFor(ticks, action);
        return this;
    }

    public GameTestSequence thenExecuteForAtStart(int ticks, Runnable action) {
        runner.thenExecuteForAtStart(ticks, action);
        return this;
    }

    public GameTestSequence thenExecuteForAtEnd(int ticks, Runnable action) {
        runner.thenExecuteForAtEnd(ticks, action);
        return this;
    }

    public GameTestSequence thenWaitUntil(Runnable condition) {
        runner.thenWaitUntil(condition);
        return this;
    }

    public GameTestSequence thenWaitUntil(String label, Runnable condition) {
        runner.thenWaitUntil(label, condition);
        return this;
    }

    public GameTestSequence thenWaitUntil(int maxTicks, Runnable condition) {
        runner.thenWaitUntil(maxTicks, condition);
        return this;
    }

    public GameTestSequence thenWaitUntil(String label, int maxTicks, Runnable condition) {
        runner.thenWaitUntil(label, maxTicks, condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAccelerated(String label, int maxTicks, int multiplier, Runnable condition) {
        runner.thenWaitUntilAccelerated(label, maxTicks, multiplier, condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAtStart(Runnable condition) {
        runner.thenWaitUntilAtStart(condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAtStart(String label, Runnable condition) {
        runner.thenWaitUntilAtStart(label, condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAtEnd(Runnable condition) {
        runner.thenWaitUntilAtEnd(condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAtEnd(String label, Runnable condition) {
        runner.thenWaitUntilAtEnd(label, condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAtStart(int maxTicks, Runnable condition) {
        runner.thenWaitUntilAtStart(maxTicks, condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAtStart(String label, int maxTicks, Runnable condition) {
        runner.thenWaitUntilAtStart(label, maxTicks, condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAtEnd(int maxTicks, Runnable condition) {
        runner.thenWaitUntilAtEnd(maxTicks, condition);
        return this;
    }

    public GameTestSequence thenWaitUntilAtEnd(String label, int maxTicks, Runnable condition) {
        runner.thenWaitUntilAtEnd(label, maxTicks, condition);
        return this;
    }

    public void thenSucceed() {
        runner.thenSucceed();
    }

    public void thenFail(String message) {
        runner.thenFail(message);
    }

    public void onExecutionEnd(Runnable action) {
        runner.onExecutionEnd(action);
    }
}
