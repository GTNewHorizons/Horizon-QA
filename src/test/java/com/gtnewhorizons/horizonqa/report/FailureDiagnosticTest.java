package com.gtnewhorizons.horizonqa.report;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

import org.apache.logging.log4j.LogManager;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.gtnewhorizons.horizonqa.api.FailureDiagnostic;
import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.event.WarpFinished;
import com.gtnewhorizons.horizonqa.internal.GameTestDefinition;
import com.gtnewhorizons.horizonqa.internal.GameTestInstance;
import com.gtnewhorizons.horizonqa.internal.SequenceStepTimeoutException;
import com.gtnewhorizons.horizonqa.internal.TestEventRecorder;

public class FailureDiagnosticTest {

    private static final TestPos LOCAL = TestPos.at(1, 0, 2);
    private static final TestPos ABSOLUTE = TestPos.at(101, 64, 202);

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void missingInputsFailAtCaptureBeforeTheyCanBreakReporting() {
        FailureDiagnostic.Details details = new FailureDiagnostic.MachineTimeout(false, 10, null, null);
        assertThrows(NullPointerException.class, () -> new FailureDiagnostic(null, details, Collections::emptyList));
        assertThrows(NullPointerException.class, () -> new FailureDiagnostic(LOCAL, null, Collections::emptyList));
        assertThrows(NullPointerException.class, () -> new FailureDiagnostic(LOCAL, details, null));
    }

    @Test
    public void javaSerializationPreservesAssertionMessageAndPositionWithoutReportData() throws Exception {
        GameTestAssertException failure = failure(start(true), new FailureDiagnostic.MachineTimeout(true, 10, 0, 200));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(failure);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            GameTestAssertException restored = (GameTestAssertException) in.readObject();
            assertEquals(failure.getMessage(), restored.getMessage());
            assertEquals(ABSOLUTE, restored.getPos());
            assertNull(restored.diagnostic());
        }
        assertNotNull(failure.diagnostic());
    }

    @Test
    public void retryTimeoutReportsLastCountsAndFailedStepAlongsideReadableFailure() throws Exception {
        GameTestInstance instance = start(true);
        new GameTestHelper(instance, null, 100, 64, 200).startSequence()
            .thenExecute("prepare", () -> {})
            .thenWaitUntil("check output", 2, () -> {
                long actual = 2 - instance.getTickCount();
                throw failure(
                    instance,
                    new FailureDiagnostic.ItemCountMismatch("output_bus", "minecraft:dye", 4, 3_000_000_000L, actual));
            })
            .thenSucceed();
        tick(instance);
        tick(instance);

        SequenceStepTimeoutException timeout = (SequenceStepTimeoutException) instance.getFailureCause();
        GameTestAssertException lastAssertion = (GameTestAssertException) timeout.getCause();
        FailureDiagnostic expected = lastAssertion.diagnostic();
        FailureDiagnostic forwarded = timeout.diagnostic();
        assertNotNull(expected);
        assertNotNull(forwarded);
        assertEquals(expected.position(), forwarded.position());
        assertEquals(expected.details(), forwarded.details());
        assertEquals(expected.recentEvents(), forwarded.recentEvents());
        RunResult result = result(instance);
        assertEquals(1, result.exitCode());
        JsonObject test = reportedCase(result);
        assertEquals(new JsonPrimitive("failed"), test.get("status"));
        JsonObject failure = test.getAsJsonObject("failure");
        assertTrue(
            failure.get("message")
                .getAsString()
                .contains("check output"));
        assertTrue(
            failure.get("stackTrace")
                .getAsString()
                .contains("Caused by: " + GameTestAssertException.class.getName()));
        JsonObject diagnostic = failure.getAsJsonObject("diagnostic");
        assertEquals(new JsonPrimitive("ITEM_COUNT_MISMATCH"), diagnostic.get("code"));
        assertEquals(new JsonPrimitive("output_bus"), diagnostic.get("target"));
        assertEquals(new JsonPrimitive("minecraft:dye"), diagnostic.get("item"));
        assertEquals(new JsonPrimitive(4), diagnostic.get("metadata"));
        assertEquals(new JsonPrimitive(3_000_000_000L), diagnostic.get("expected"));
        assertEquals(new JsonPrimitive(0), diagnostic.get("actual"));
        assertEquals(new JsonPrimitive(2), diagnostic.get("stepIndex"));
        assertEquals(
            new JsonPrimitive(1),
            diagnostic.getAsJsonObject("position")
                .get("x"));
        assertTrue(xml(result).contains("<failure message=\"Sequence "));
    }

    @Test
    public void unlabeledCountThroughTestDeadlineOmitsUnknownItemAndTarget() throws Exception {
        GameTestInstance instance = start(true);
        new GameTestHelper(instance, null, 100, 64, 200).startSequence()
            .thenWaitUntil(
                "empty bus",
                () -> { throw failure(instance, new FailureDiagnostic.ItemCountMismatch(null, null, 0, 0, 3)); });
        tick(instance);
        tick(instance);

        JsonObject test = reportedCase(result(instance));
        assertEquals(new JsonPrimitive("timedOut"), test.get("status"));
        JsonObject diagnostic = test.getAsJsonObject("failure")
            .getAsJsonObject("diagnostic");
        assertFalse(diagnostic.has("target"));
        assertFalse(diagnostic.has("item"));
        assertEquals(new JsonPrimitive(1), diagnostic.get("stepIndex"));
        assertEquals(new JsonPrimitive(0), diagnostic.get("expected"));
        assertEquals(new JsonPrimitive(3), diagnostic.get("actual"));
        assertEquals(
            new JsonPrimitive(2),
            diagnostic.getAsJsonObject("position")
                .get("z"));
    }

    @Test
    public void activeMachinePreservesObservedZeroAndOnlyTheLastEightEventsBeforeFailure() throws Exception {
        GameTestInstance instance = start(false);
        for (int tick = 1; tick <= 12; tick++) {
            WarpFinished event = new WarpFinished(tick, 1, "completed");
            instance.getRecorder()
                .record(() -> event);
        }
        instance.fail(failure(instance, new FailureDiagnostic.MachineTimeout(true, 12, 0, 200)));

        RunResult result = result(instance);
        assertEquals(0, result.exitCode());
        assertEquals(1, result.junitSkipped());
        assertTrue(xml(result).contains("<skipped message=\"readable failure\""));
        JsonObject diagnostic = reportedCase(result).getAsJsonObject("failure")
            .getAsJsonObject("diagnostic");
        assertEquals(new JsonPrimitive("MACHINE_STILL_RUNNING"), diagnostic.get("code"));
        assertEquals(new JsonPrimitive(true), diagnostic.get("started"));
        assertEquals(new JsonPrimitive(12), diagnostic.get("elapsedTicks"));
        assertEquals(new JsonPrimitive(0), diagnostic.get("progressTicks"));
        assertEquals(new JsonPrimitive(200), diagnostic.get("durationTicks"));
        assertFalse(diagnostic.has("stepIndex"));
        assertEquals(TestEventRecorder.isEnabled(), diagnostic.has("recentEvents"));
        if (TestEventRecorder.isEnabled()) {
            JsonArray events = diagnostic.getAsJsonArray("recentEvents");
            assertEquals(8, events.size());
            for (int i = 0; i < events.size(); i++) {
                JsonObject event = events.get(i)
                    .getAsJsonObject();
                assertEquals(new JsonPrimitive("WarpFinished"), event.get("type"));
                assertEquals(new JsonPrimitive(i + 5), event.get("tick"));
            }
        }
    }

    @Test
    public void missingObservationsStayAbsentAndReportingErrorTakesPrecedence() throws Exception {
        GameTestInstance instance = start(true);
        instance.fail(failure(instance, new FailureDiagnostic.MachineTimeout(false, 10, null, null)));
        RunResult result = result(instance);
        JsonObject diagnostic = reportedCase(result).getAsJsonObject("failure")
            .getAsJsonObject("diagnostic");
        assertEquals(new JsonPrimitive("MACHINE_NEVER_STARTED"), diagnostic.get("code"));
        assertEquals(new JsonPrimitive(false), diagnostic.get("started"));
        assertFalse(diagnostic.has("progressTicks"));
        assertFalse(diagnostic.has("durationTicks"));
        File junit = temporaryFolder.newFile();
        RunResult written = RunReportWriter.write(result, junit, temporaryFolder.newFolder(), LogManager.getLogger());
        assertEquals(2, written.exitCode());
        String xml = new String(Files.readAllBytes(junit.toPath()), StandardCharsets.UTF_8);
        assertTrue(xml.contains("REPORT_WRITE_ERROR"));
        assertTrue(xml.contains("readable failure"));
    }

    @Test
    public void cleanupDiagnosticDoesNotInheritTheFailedExecutionStep() throws Exception {
        GameTestInstance instance = start(true);
        GameTestHelper helper = new GameTestHelper(instance, null, 100, 64, 200);
        helper.afterTest(
            () -> {
                throw failure(
                    instance,
                    new FailureDiagnostic.ItemCountMismatch("output_bus", "minecraft:iron_ingot", 0, 4, 7));
            });
        helper.startSequence()
            .thenExecute("verify structure", () -> helper.fail("structure mismatch"));
        tick(instance);

        RunResult result = result(instance);
        assertEquals(2, result.exitCode());
        JsonObject test = reportedCase(result);
        JsonObject step = test.getAsJsonArray("steps")
            .get(0)
            .getAsJsonObject();
        assertEquals(new JsonPrimitive("FAILED"), step.get("status"));
        JsonObject failure = test.getAsJsonObject("failure");
        assertEquals(new JsonPrimitive(CaseResult.CLEANUP_ERROR), failure.get("type"));
        assertTrue(
            failure.get("stackTrace")
                .getAsString()
                .contains("structure mismatch"));
        JsonObject diagnostic = failure.getAsJsonObject("diagnostic");
        assertEquals(new JsonPrimitive("output_bus"), diagnostic.get("target"));
        assertFalse(diagnostic.has("stepIndex"));
    }

    @Test
    public void plainCleanupErrorDoesNotInheritTheExecutionDiagnostic() throws Exception {
        GameTestInstance instance = start(true);
        new GameTestHelper(instance, null, 100, 64, 200)
            .afterTest(() -> { throw new IllegalStateException("cleanup failed"); });
        instance
            .fail(failure(instance, new FailureDiagnostic.ItemCountMismatch("output_bus", "minecraft:dye", 4, 2, 0)));

        JsonObject failure = reportedCase(result(instance)).getAsJsonObject("failure");
        assertEquals(new JsonPrimitive(CaseResult.CLEANUP_ERROR), failure.get("type"));
        assertFalse(failure.has("diagnostic"));
        assertTrue(
            failure.get("stackTrace")
                .getAsString()
                .contains("readable failure"));
    }

    @Test
    public void successAndPlainFailuresDoNotGainDiagnostics() throws Exception {
        GameTestInstance passed = start(true);
        passed.succeed();
        assertFalse(reportedCase(result(passed)).has("failure"));
        GameTestInstance plain = start(true);
        plain.fail("Machine is still active after 10 ticks");
        assertFalse(
            reportedCase(result(plain)).getAsJsonObject("failure")
                .has("diagnostic"));
    }

    private static GameTestAssertException failure(GameTestInstance instance, FailureDiagnostic.Details details) {
        return new GameTestAssertException(
            "readable failure",
            ABSOLUTE,
            new FailureDiagnostic(LOCAL, details, instance.getRecorder()));
    }

    private static GameTestInstance start(boolean required) throws Exception {
        GameTestDefinition definition = new GameTestDefinition(
            "mod:Suite.example",
            FailureDiagnosticTest.class.getMethod("example", GameTestHelper.class),
            "",
            2,
            "",
            required,
            0);
        GameTestInstance instance = new GameTestInstance(definition, 100, 64, 200);
        instance.start(null);
        return instance;
    }

    public static void example(GameTestHelper helper) {}

    private static void tick(GameTestInstance instance) {
        instance.tickStart();
        instance.tickEnd();
    }

    private static RunResult result(GameTestInstance instance) {
        return RunResult.completed("ci", Collections.singletonList(instance), Collections.emptyList(), "TEST.xml");
    }

    private static JsonObject reportedCase(RunResult result) {
        String json = StatusJsonReporter.toJson(result, new File("status.json"));
        JsonObject report = new Gson().fromJson(json, JsonObject.class);
        assertEquals(new JsonPrimitive(5), report.get("schemaVersion"));
        assertEquals(new JsonPrimitive(result.exitCode()), report.get("exitCode"));
        return report.getAsJsonArray("tests")
            .get(0)
            .getAsJsonObject();
    }

    private String xml(RunResult result) throws Exception {
        File junit = temporaryFolder.newFile();
        JUnitXmlReporter.write(result, junit);
        return new String(Files.readAllBytes(junit.toPath()), StandardCharsets.UTF_8);
    }
}
