package com.gtnewhorizons.horizonqa.api;

import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.gtnewhorizons.horizonqa.internal.SequenceRunner;

/**
 * Ordered steps of one test, spread over server ticks. Obtain it from {@link GameTestHelper#startSequence()}, chain the
 * steps, and finish with {@link #thenSucceed()}. Building the chain runs nothing.
 *
 * <p>
 * Steps run at END, after the world tick, unless the method name says {@code AtStart}. Consecutive steps in the same
 * phase run in the same tick. A START step cannot directly follow an END step: put {@code thenIdle(1)} between them.
 *
 * <p>
 * {@code thenExecute} methods run an action once and any exception fails the test. {@code thenWaitUntil} methods check
 * once per tick. A {@link Runnable} condition is met when it returns without an {@link AssertionError}, a
 * {@link BooleanSupplier} condition when it returns {@code true}. Any other exception fails the test immediately.
 * Conditions run repeatedly, so change state in a separate {@code thenExecute} step. A
 * wait without {@code maxTicks} is bounded only by the test timeout. Labels name the step in reports, which otherwise
 * show its source line.
 *
 * <p>
 * Horizon-QA provides the only implementation. Do not implement this interface: new steps may be added to it.
 */
public interface GameTestSequence {

    /** Waits a nonnegative number of ticks before the next step. */
    default GameTestSequence thenIdle(int ticks) {
        return thenIdle(null, ticks);
    }

    /** Like {@link #thenIdle(int)}. A positive interval appears in reports under the label. */
    GameTestSequence thenIdle(String label, int ticks);

    /** Runs the action once at END. */
    default GameTestSequence thenExecute(Runnable action) {
        return thenExecuteAtEnd(action);
    }

    default GameTestSequence thenExecute(String label, Runnable action) {
        return thenExecuteAtEnd(label, action);
    }

    /** Runs the action once at START, before the world ticks. */
    default GameTestSequence thenExecuteAtStart(Runnable action) {
        return thenExecuteAtStart(null, action);
    }

    GameTestSequence thenExecuteAtStart(String label, Runnable action);

    default GameTestSequence thenExecuteAtEnd(Runnable action) {
        return thenExecuteAtEnd(null, action);
    }

    GameTestSequence thenExecuteAtEnd(String label, Runnable action);

    /** Runs the action at END once per tick, for a nonnegative number of consecutive ticks. */
    default GameTestSequence thenExecuteFor(int ticks, Runnable action) {
        return thenExecuteForAtEnd(ticks, action);
    }

    GameTestSequence thenExecuteForAtStart(int ticks, Runnable action);

    GameTestSequence thenExecuteForAtEnd(int ticks, Runnable action);

    /**
     * Starts one asynchronous operation at END and waits for its result, which is consumed on the test thread. The
     * supplier is called exactly once.
     */
    GameTestSequence thenExecuteAsync(String label, int maxTicks, Supplier<? extends CompletionStage<?>> action);

    /** Waits at END until the condition is met. */
    default GameTestSequence thenWaitUntil(Runnable condition) {
        return thenWaitUntilAtEnd(condition);
    }

    default GameTestSequence thenWaitUntil(BooleanSupplier condition) {
        return thenWaitUntilAtEnd(condition);
    }

    default GameTestSequence thenWaitUntil(String label, Runnable condition) {
        return thenWaitUntilAtEnd(label, condition);
    }

    default GameTestSequence thenWaitUntil(String label, BooleanSupplier condition) {
        return thenWaitUntilAtEnd(label, condition);
    }

    default GameTestSequence thenWaitUntil(int maxTicks, Runnable condition) {
        return thenWaitUntilAtEnd(maxTicks, condition);
    }

    default GameTestSequence thenWaitUntil(int maxTicks, BooleanSupplier condition) {
        return thenWaitUntilAtEnd(maxTicks, condition);
    }

    default GameTestSequence thenWaitUntil(String label, int maxTicks, Runnable condition) {
        return thenWaitUntilAtEnd(label, maxTicks, condition);
    }

    default GameTestSequence thenWaitUntil(String label, int maxTicks, BooleanSupplier condition) {
        return thenWaitUntilAtEnd(label, maxTicks, condition);
    }

    /** Waits at START, before the world ticks, until the condition is met. */
    default GameTestSequence thenWaitUntilAtStart(Runnable condition) {
        return thenWaitUntilAtStart(null, condition);
    }

    default GameTestSequence thenWaitUntilAtStart(BooleanSupplier condition) {
        return thenWaitUntilAtStart(null, condition);
    }

    GameTestSequence thenWaitUntilAtStart(String label, Runnable condition);

    default GameTestSequence thenWaitUntilAtStart(String label, BooleanSupplier condition) {
        return thenWaitUntilAtStart(label, SequenceRunner.asAssertion(condition));
    }

    default GameTestSequence thenWaitUntilAtStart(int maxTicks, Runnable condition) {
        return thenWaitUntilAtStart(null, maxTicks, condition);
    }

    default GameTestSequence thenWaitUntilAtStart(int maxTicks, BooleanSupplier condition) {
        return thenWaitUntilAtStart(null, maxTicks, condition);
    }

    GameTestSequence thenWaitUntilAtStart(String label, int maxTicks, Runnable condition);

    default GameTestSequence thenWaitUntilAtStart(String label, int maxTicks, BooleanSupplier condition) {
        return thenWaitUntilAtStart(label, maxTicks, SequenceRunner.asAssertion(condition));
    }

    default GameTestSequence thenWaitUntilAtEnd(Runnable condition) {
        return thenWaitUntilAtEnd(null, condition);
    }

    default GameTestSequence thenWaitUntilAtEnd(BooleanSupplier condition) {
        return thenWaitUntilAtEnd(null, condition);
    }

    GameTestSequence thenWaitUntilAtEnd(String label, Runnable condition);

    default GameTestSequence thenWaitUntilAtEnd(String label, BooleanSupplier condition) {
        return thenWaitUntilAtEnd(label, SequenceRunner.asAssertion(condition));
    }

    default GameTestSequence thenWaitUntilAtEnd(int maxTicks, Runnable condition) {
        return thenWaitUntilAtEnd(null, maxTicks, condition);
    }

    default GameTestSequence thenWaitUntilAtEnd(int maxTicks, BooleanSupplier condition) {
        return thenWaitUntilAtEnd(null, maxTicks, condition);
    }

    GameTestSequence thenWaitUntilAtEnd(String label, int maxTicks, Runnable condition);

    default GameTestSequence thenWaitUntilAtEnd(String label, int maxTicks, BooleanSupplier condition) {
        return thenWaitUntilAtEnd(label, maxTicks, SequenceRunner.asAssertion(condition));
    }

    /**
     * Waits at END while requesting {@code multiplier} full server ticks per normal loop iteration. {@code maxTicks}
     * counts simulated server ticks. Only this running step requests acceleration. The condition must observe server
     * state without submitting client work.
     *
     * @throws IllegalArgumentException if the multiplier is not between 1 and 100
     */
    GameTestSequence thenWaitUntilAccelerated(String label, int maxTicks, int multiplier, Runnable condition);

    default GameTestSequence thenWaitUntilAccelerated(String label, int maxTicks, int multiplier,
        BooleanSupplier condition) {
        return thenWaitUntilAccelerated(label, maxTicks, multiplier, SequenceRunner.asAssertion(condition));
    }

    /**
     * Starts an asynchronous assertion at END. It starts again after each {@link AssertionError} or {@code false}
     * result, with at most one attempt in flight. The budget includes time in flight.
     */
    GameTestSequence thenWaitUntilAsync(String label, int maxTicks, Supplier<? extends CompletionStage<?>> assertion);

    /** Ends the chain. The test passes when this step is reached. */
    void thenSucceed();

    /** Ends the chain. The test fails with the message when this step is reached. */
    void thenFail(String message);
}
