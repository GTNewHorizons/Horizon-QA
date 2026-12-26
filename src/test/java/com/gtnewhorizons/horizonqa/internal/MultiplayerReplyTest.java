package com.gtnewhorizons.horizonqa.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.gtnewhorizons.horizonqa.api.GameTestAssumptionException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.GameTestInfrastructureException;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles.Reply;
import com.gtnewhorizons.horizonqa.report.CaseResult;
import com.gtnewhorizons.horizonqa.report.RunResult;

public class MultiplayerReplyTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void optionalClientInfrastructureErrorFailsTheRunWithItsOriginalKind() throws Exception {
        RunResult run = optionalCase(new GameTestInfrastructureException("CLIENT_PROBE", "missing input"));
        CaseResult result = run.cases()
            .get(0);
        assertEquals(CaseResult.Status.ERROR, result.status());
        assertEquals("CLIENT_PROBE", result.failureType());
        assertTrue(
            result.failureMessage()
                .contains("Alice / mod:probe"));
        assertEquals(1, run.junitErrors());
        assertEquals(2, run.exitCode());
    }

    @Test
    public void failedClientPreconditionSkipsTheCase() throws Exception {
        RunResult run = optionalCase(new CompletionException(new GameTestAssumptionException("missing fixture")));
        CaseResult result = run.cases()
            .get(0);
        assertEquals(CaseResult.Status.SKIPPED, result.status());
        assertEquals("Alice / mod:probe: missing fixture", result.skipReason());
        assertEquals(1, run.junitSkipped());
        assertEquals(0, run.exitCode());
    }

    @Test
    public void successfulReplyCompletesTheStep() throws Exception {
        RunResult run = optionalCase(null);
        assertEquals(1, run.passed());
        assertEquals(0, run.exitCode());
    }

    @Test
    public void wrappedAssertionRetainsTheTypeUsedToRetryWaits() throws Exception {
        RunResult run = optionalCase(new CompletionException(new AssertionError("not ready")));
        CaseResult result = run.cases()
            .get(0);
        assertEquals(AssertionError.class.getName(), result.failureType());
        assertEquals(CaseResult.Status.FAILED, result.status());
        assertEquals(0, run.exitCode());
    }

    @Test
    public void ordinaryClientExceptionRemainsAnOptionalFailure() throws Exception {
        RunResult run = optionalCase(new IllegalArgumentException("bad value"));
        assertEquals(1, run.optionalFailures());
        assertEquals(0, run.exitCode());
    }

    private RunResult optionalCase(Throwable failure) throws Exception {
        Path file = folder.getRoot()
            .toPath()
            .resolve("1.reply.json");
        MultiplayerFiles.publish(file, new Reply("1", failure));
        Reply reply = MultiplayerFiles.read(file, Reply.class);
        var method = MultiplayerReplyTest.class.getMethod("clientAction", GameTestHelper.class, Reply.class);
        var definition = new GameTestDefinition("mod:Test.clientAction", method, "", 20, "", false, 0)
            .withArguments("remote", 0, new Object[] { reply });
        var instance = new GameTestInstance(definition, 0, 0, 0);
        instance.start(null);
        instance.tickStart();
        instance.tickEnd();
        return RunResult.completed("ci", Collections.singletonList(instance), Collections.emptyList(), "TEST.xml");
    }

    public static void clientAction(GameTestHelper helper, Reply reply) {
        helper.startSequence()
            .thenExecuteAsync("probe", 10, () -> {
                var result = new CompletableFuture<Void>();
                reply.complete(result, "Alice", "mod:probe");
                return result;
            })
            .thenSucceed();
    }
}
