package com.gtnewhorizons.horizonqa.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import org.junit.Test;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;

@SuppressWarnings("deprecation")
public class LegacySequenceBridgeTest {

    @Test
    public void oldFluentCallsResolveWithTheirExactReturnTypes() throws ReflectiveOperationException {
        fluent("thenIdle", int.class);
        fluent("thenIdle", String.class, int.class);
        for (String phase : new String[] { "", "AtStart", "AtEnd" }) {
            fluent("thenExecute" + phase, Runnable.class);
            fluent("thenExecute" + phase, String.class, Runnable.class);
            fluent("thenExecuteFor" + phase, int.class, Runnable.class);
            fluent("thenWaitUntil" + phase, Runnable.class);
            fluent("thenWaitUntil" + phase, String.class, Runnable.class);
            fluent("thenWaitUntil" + phase, int.class, Runnable.class);
            fluent("thenWaitUntil" + phase, String.class, int.class, Runnable.class);
        }
        fluent("thenWaitUntilAccelerated", String.class, int.class, int.class, Runnable.class);
        fluent("thenExecuteAsync", String.class, int.class, Supplier.class);
        fluent("thenWaitUntilAsync", String.class, int.class, Supplier.class);
        fluent("thenServerAction", String.class, Runnable.class);
        fluent("thenServerWait", String.class, int.class, Runnable.class);
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        lookup.findVirtual(GameTestSequence.class, "thenSucceed", MethodType.methodType(void.class));
        lookup.findVirtual(GameTestSequence.class, "thenFail", MethodType.methodType(void.class, String.class));
    }

    private static void fluent(String name, Class<?>... parameters) throws ReflectiveOperationException {
        MethodHandles.publicLookup()
            .findVirtual(GameTestSequence.class, name, MethodType.methodType(GameTestSequence.class, parameters));
    }

    @Test
    public void legacyStepsUseTheCurrentRunnerAndReportTheCallersSource() {
        GameTestInstance instance = new GameTestInstance(null, 0, 0, 0);
        GameTestHelper helper = new GameTestHelper(instance, null, 0, 0, 0);
        SequenceRunner runner = (SequenceRunner) helper.startSequence();
        GameTestSequence legacy = new GameTestSequence(runner);
        assertSame(legacy, legacy.thenExecuteAsync("work", 2, () -> CompletableFuture.completedFuture(null)));
        assertSame(legacy, legacy.thenWaitUntil("ready", 2, () -> {}));
        assertEquals(
            2,
            runner.getSteps()
                .size());
        for (SequenceRunner.SequenceStepSnapshot step : runner.getSteps()) {
            assertEquals(
                getClass().getName(),
                step.source()
                    .className());
        }
        assertThrows(IllegalStateException.class, helper::startSequence);
    }
}
