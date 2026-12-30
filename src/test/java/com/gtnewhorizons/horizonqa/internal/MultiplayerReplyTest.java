package com.gtnewhorizons.horizonqa.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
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

    @Test
    public void timeoutWithdrawsUnreadClickBeforeLaterCleanupFinishes() throws Exception {
        Path directory = folder.getRoot()
            .toPath();
        var stalled = new CompletableFuture<Void>();
        var method = MultiplayerReplyTest.class
            .getMethod("delayedCleanup", GameTestHelper.class, Path.class, CompletableFuture.class);
        var definition = new GameTestDefinition("mod:Test.delayedCleanup", method, "", 40, "", true, 0)
            .withArguments("remote", 0, new Object[] { directory, stalled });
        var instance = new GameTestInstance(definition, 0, 0, 0);
        instance.start(null);
        for (int tick = 0; tick < 10 && !instance.getStatus()
            .isDone(); tick++) {
            instance.tickStart();
            instance.tickEnd();
        }
        assertTrue(instance.getFailureCause() instanceof SequenceStepTimeoutException);
        assertFalse(instance.isDone());
        assertNull(new MultiplayerFiles.Inbox(directory).poll());
        stalled.complete(null);
        instance.tickEnd();
        assertTrue(instance.isDone());
        assertNull(instance.getCleanupFailureCause());
        assertTrue(
            instance.getDiagnostics()
                .contains("Alice pendingAction=mod:click"));
    }

    public static void delayedCleanup(GameTestHelper helper, Path directory, CompletableFuture<Void> stalled) {
        var participant = new MultiplayerRun.Participant("Alice", directory);
        var sequence = (SequenceRunner) helper.startSequence();
        helper.afterTestAsync(200, () -> {
            participant.finishCase(helper);
            return CompletableFuture.completedFuture(null);
        });
        helper.afterTestAsync(30, () -> {
            assertTrue(MultiplayerFiles.expired(directory, 1));
            return stalled;
        });
        sequence.thenExecuteAsync("click", 2, () -> participant.action(sequence, "mod:click", ""))
            .thenSucceed();
    }

    @Test
    public void wholeTestTimeoutRejectsFallbackToPreviousParticipant() throws Exception {
        assertFallbackRejected(3, GameTestTimeoutException.class);
    }

    @Test
    public void stepTimeoutRejectsFallbackToPreviousParticipant() throws Exception {
        assertFallbackRejected(40, SequenceStepTimeoutException.class);
    }

    private void assertFallbackRejected(int timeoutTicks, Class<? extends Throwable> expectedFailure) throws Exception {
        var recovery = new Recovery(
            folder.newFolder("Alice")
                .toPath(),
            folder.newFolder("Bob")
                .toPath());
        var method = MultiplayerReplyTest.class.getMethod("recoverOnTimeout", GameTestHelper.class, Recovery.class);
        var definition = new GameTestDefinition("mod:Test.recoverOnTimeout", method, "", timeoutTicks, "", true, 0)
            .withArguments("remote", 0, new Object[] { recovery });
        var instance = new GameTestInstance(definition, 0, 0, 0);
        instance.start(null);
        for (int tick = 0; tick < timeoutTicks && !instance.getStatus()
            .isDone(); tick++) {
            instance.tickStart();
            instance.tickEnd();
        }
        assertTrue(expectedFailure.isInstance(instance.getFailureCause()));
        assertFalse(instance.isDone());
        assertNull(recovery.bobInbox.poll());
        assertTrue(recovery.fallback.isCompletedExceptionally());
        var failure = assertThrows(CompletionException.class, recovery.fallback::join);
        assertTrue(failure.getCause() instanceof IllegalStateException);
        recovery.stalled.complete(null);
        instance.tickEnd();
        assertTrue(instance.isDone());
        assertNull(instance.getCleanupFailureCause());
    }

    private static final class Recovery {

        final MultiplayerRun.Participant alice;
        final MultiplayerRun.Participant bob;
        final MultiplayerFiles.Inbox bobInbox;
        final CompletableFuture<Void> stalled = new CompletableFuture<>();
        CompletableFuture<Void> fallback;

        Recovery(Path aliceDirectory, Path bobDirectory) {
            alice = new MultiplayerRun.Participant("Alice", aliceDirectory);
            bob = new MultiplayerRun.Participant("Bob", bobDirectory);
            bobInbox = new MultiplayerFiles.Inbox(bobDirectory);
        }
    }

    public static void recoverOnTimeout(GameTestHelper helper, Recovery recovery) {
        var sequence = (SequenceRunner) helper.startSequence();
        helper.afterTestAsync(30, () -> recovery.stalled);
        // Bob's withdrawal runs first, while he is idle. Cancelling Alice's click then triggers the fallback.
        sequence.thenExecuteAsync("Bob acts first", 5, () -> {
            var first = recovery.bob.action(sequence, "mod:first", "");
            recovery.bobInbox.reply(recovery.bobInbox.poll(), null, Collections.emptyList());
            recovery.bob.poll("Bob"::equals);
            return first;
        })
            .thenExecuteAsync("Alice times out", 5, () -> {
                recovery.fallback = recovery.alice.action(sequence, "mod:click", "")
                    .handle((value, error) -> null)
                    .thenCompose(value -> recovery.bob.action(sequence, "mod:fallback", ""));
                // Cancelling the step's outer stage must still allow the recovery callback to run.
                return recovery.fallback.thenRun(() -> {});
            })
            .thenSucceed();
    }

    @Test
    public void delayedReadSkipsExpiredClickAndCanClaimCleanup() {
        Path dir = folder.getRoot()
            .toPath();
        MultiplayerFiles
            .publish(MultiplayerFiles.requestFile(dir, 1), new MultiplayerFiles.Request("1", "mod:click", "", false));
        MultiplayerFiles.expire(dir, 1);
        MultiplayerFiles.publish(MultiplayerFiles.requestFile(dir, 2), new MultiplayerFiles.Request("2", "", "", true));
        MultiplayerFiles.Inbox inbox = new MultiplayerFiles.Inbox(dir);
        assertNull(inbox.poll());
        MultiplayerFiles.Request cleanup = inbox.poll();
        assertTrue(cleanup.captureFailure);
        assertEquals("", cleanup.action);
        assertEquals("2", cleanup.id);
    }

    @Test
    public void cleanupCannotAcknowledgeBeforeTheClaimedActionFinishes() {
        Path dir = folder.getRoot()
            .toPath();
        MultiplayerFiles.Inbox inbox = new MultiplayerFiles.Inbox(dir);
        CompletableFuture<Void> action = new CompletableFuture<>();
        MultiplayerFiles
            .publish(MultiplayerFiles.requestFile(dir, 1), new MultiplayerFiles.Request("1", "mod:click", "", false));
        inbox.respond(inbox.poll(), action, Collections.emptyList());
        MultiplayerFiles.expire(dir, 1);
        MultiplayerFiles.publish(MultiplayerFiles.requestFile(dir, 2), new MultiplayerFiles.Request("2", "", "", true));
        inbox.respond(
            inbox.poll(),
            CompletableFuture.completedFuture(null),
            Collections.singletonList("lastScreen=GuiChest"));
        Path cleanup = dir.resolve("2.reply.json");
        assertNull(MultiplayerFiles.read(cleanup, Reply.class));
        action.completeExceptionally(new AssertionError("late failure"));
        Reply reply = MultiplayerFiles.read(cleanup, Reply.class);
        assertNotNull(reply);
        assertEquals(Collections.singletonList("lastScreen=GuiChest"), reply.diagnostics);
        CompletableFuture<Void> result = new CompletableFuture<>();
        reply.complete(result, "Alice", "");
        result.join();
    }

    @Test
    public void expiryCannotRevokeAnAlreadyClaimedAction() {
        Path dir = folder.getRoot()
            .toPath();
        MultiplayerFiles
            .publish(MultiplayerFiles.requestFile(dir, 1), new MultiplayerFiles.Request("1", "mod:click", "", false));
        MultiplayerFiles.Request claimed = MultiplayerFiles.claim(dir, 1);
        assertNotNull(claimed);
        assertEquals("mod:click", claimed.action);
        MultiplayerFiles.expire(dir, 1);
        assertFalse(MultiplayerFiles.expired(dir, 1));
        assertNull(MultiplayerFiles.claim(dir, 1));
    }

    private RunResult optionalCase(Throwable failure) throws Exception {
        Path file = folder.getRoot()
            .toPath()
            .resolve("1.reply.json");
        MultiplayerFiles.publish(file, new Reply("1", failure, Collections.singletonList("lastScreen=GuiChest")));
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
