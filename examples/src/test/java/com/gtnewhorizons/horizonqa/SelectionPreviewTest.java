package com.gtnewhorizons.horizonqa;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.AfterBatch;
import com.gtnewhorizons.horizonqa.api.annotation.BeforeBatch;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.tests.GTNHExampleTests;
import com.gtnewhorizons.horizonqa.examples.tests.ParameterizedTests;
import com.gtnewhorizons.horizonqa.internal.GameTestCatalog;
import com.gtnewhorizons.horizonqa.internal.GameTestRegistry;
import com.gtnewhorizons.horizonqa.report.IssueResult;
import com.gtnewhorizons.horizonqa.report.RunResult;
import com.gtnewhorizons.horizonqa.report.SelectionPreviewReporter;

import cpw.mods.fml.common.discovery.ASMDataTable;

public class SelectionPreviewTest {

    private static final Gson GSON = new Gson();
    private static final String SMELTING = "horizonqaexamples:GTNHExampleTests.testTitaniumSmelting";
    private static final String VOLTAGE = "horizonqaexamples:ParameterizedTests.voltageTierHasPositiveEu";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void savedCatalogContainsAllDiscoveredRowsAndCannotReplaceExecutionReports() throws Exception {
        File directory = folder.newFolder();
        File junit = new File(directory, "TEST-horizonqa.xml");
        File status = new File(directory, "horizonqa-result.json");
        File snapshot = new File(directory, "horizonqa-catalog.json");
        GameTestCatalog catalog = catalog();
        SelectionPreviewReporter.saveCatalog(catalog, false, directory, junit, status);
        JsonObject saved = GSON
            .fromJson(new String(Files.readAllBytes(snapshot.toPath()), StandardCharsets.UTF_8), JsonObject.class);
        JsonObject live = preview(null, false, 0);
        for (String field : Arrays.asList("selectedIds", "tests", "unavailable", "discoveryIssues")) {
            assertEquals(field, live.get(field), saved.get(field));
        }
        assertTrue(
            saved.get("provisional")
                .getAsBoolean());
        assertFalse(saved.has("exitCode"));
        assertFalse(junit.exists());
        assertFalse(status.exists());

        byte[] previous = "execution evidence".getBytes(StandardCharsets.UTF_8);
        Files.write(snapshot.toPath(), previous);
        SelectionPreviewReporter.saveCatalog(catalog, false, directory, junit, snapshot);
        assertArrayEquals(previous, Files.readAllBytes(snapshot.toPath()));
    }

    @Test
    public void listingDoesNotInvokeTestBodiesOrBatchHooksAndKeepsDiscoveryIssues() throws Exception {
        try {
            JsonObject all = preview(null, false, 0);
            assertTrue(
                Arrays.asList(ids(all))
                    .contains("probe:Probe.body"));
            assertEquals(0, Probe.calls);
            assertFalse(
                all.get("provisional")
                    .getAsBoolean());
            assertEquals("server", string(all, "runtime"));
            JsonObject diagnostic = all.getAsJsonArray("discoveryIssues")
                .get(0)
                .getAsJsonObject();
            assertEquals("DISCOVERY_ERROR", string(diagnostic, "kind"));
            assertTrue(string(diagnostic, "message").contains("invalidSignature"));
        } finally {
            Probe.calls = 0;
        }
    }

    @Test
    public void fullSmeltingNameIsStillAPrefixUnlessExactWasRequested() throws Exception {
        JsonObject prefix = preview(SMELTING, false, 0);
        assertEquals("prefix", string(prefix, "selectionMode"));
        assertArrayEquals(new String[] { SMELTING, SMELTING + "Imperative" }, ids(prefix));
        JsonObject exact = preview(SMELTING, true, 0);
        assertEquals("exact", string(exact, "selectionMode"));
        assertArrayEquals(new String[] { SMELTING }, ids(exact));
        JsonObject test = exact.getAsJsonArray("tests")
            .get(0)
            .getAsJsonObject();
        assertEquals(SMELTING, string(test, "id"));
        assertEquals(GTNHExampleTests.class.getName(), string(test, "holder"));
        assertEquals("horizonqaexamples:ebf", string(test, "template"));
        assertEquals(
            1500,
            test.get("timeoutTicks")
                .getAsInt());
        assertTrue(
            test.get("required")
                .getAsBoolean());
        assertEquals("available", string(test, "availability"));
    }

    @Test
    public void voltageRowsRemainIndividuallySelectableInDiscoveryOrder() throws Exception {
        String lv = VOLTAGE + "[lv]";
        String mv = VOLTAGE + "[mv]";
        String hv = VOLTAGE + "[hv]";
        assertArrayEquals(new String[] { lv, mv, hv }, ids(preview(VOLTAGE, false, 0)));
        assertArrayEquals(new String[] { lv }, ids(preview(lv, true, 0)));
        assertArrayEquals(new String[] { lv, hv }, ids(preview(hv + ", " + lv, true, 0)));
    }

    @Test
    public void serverShowsRestrictedMetadataWithoutLoadingTheClientHolder() throws Exception {
        String id = "probe:ScreenTests.opens";
        JsonObject preview = preview(id, true, 2);
        assertEquals(0, ids(preview).length);
        JsonObject excluded = preview.getAsJsonArray("unavailable")
            .get(0)
            .getAsJsonObject();
        assertEquals(id, string(excluded, "id"));
        assertTrue(
            excluded.get("clientOnly")
                .getAsBoolean());
        assertTrue(string(excluded, "reason").contains("client"));
        assertEquals(
            0,
            excluded.getAsJsonArray("requiredMods")
                .size());
    }

    @Test
    public void invalidExactRequestsSelectNothingEvenWithAValidSibling() throws Exception {
        for (String request : Arrays.asList(
            null,
            "",
            VOLTAGE,
            VOLTAGE + "[unknown]",
            SMELTING + "," + SMELTING,
            SMELTING + ", " + VOLTAGE + "[bad]",
            "horizonqaexamples:GTNHExampleTests.testTitanium")) {
            JsonObject rejection = preview(request, true, 2);
            assertEquals(0, ids(rejection).length);
            assertEquals(
                1,
                rejection.getAsJsonArray("issues")
                    .size());
        }
    }

    @Test
    public void startupFailureReplacesStalePreviewAndPreservesExecutionReports() throws Exception {
        File directory = folder.newFolder();
        Properties properties = previewProperties(directory);
        properties.setProperty("horizonqa.mode", "typo");
        byte[] previous = "previous run".getBytes(StandardCharsets.UTF_8);
        File junit = new File(directory, "TEST-horizonqa.xml");
        File status = new File(directory, "horizonqa-result.json");
        File preview = new File(directory, "horizonqa-preview.json");
        for (File file : Arrays.asList(junit, status, preview)) Files.write(file.toPath(), previous);

        RecordingProxy proxy = new RecordingProxy(HorizonQAProperties.parse(properties));
        proxy.serverStarting(null);

        assertEquals(2, proxy.result.exitCode());
        assertArrayEquals(previous, Files.readAllBytes(junit.toPath()));
        assertArrayEquals(previous, Files.readAllBytes(status.toPath()));
        JsonObject json = readPreview(directory);
        assertEquals(
            2,
            json.get("exitCode")
                .getAsInt());
        assertEquals(0, ids(json).length);
        assertEquals(
            "CONFIG_ERROR",
            string(
                json.getAsJsonArray("issues")
                    .get(0)
                    .getAsJsonObject(),
                "kind"));
    }

    @Test
    public void invalidStatusFileFailsPreview() throws Exception {
        assertInvalidPath("horizonqa.statusFile", "bad\0.json");
    }

    @Test
    public void invalidReportFileFailsPreview() throws Exception {
        assertInvalidPath("horizonqa.reportFile", "bad\0.xml");
    }

    @Test
    public void invalidReportDirectoryFailsWithDefaultOutputFiles() {
        assertInvalidDirectory(new File(folder.getRoot(), "bad\0dir"));
    }

    @Test
    public void windowsDoesNotUseDefaultReportNamesAsMissingUncShares() {
        assumeTrue(File.separatorChar == '\\');
        assertInvalidDirectory(new File("\\\\localhost"));
    }

    private void assertInvalidDirectory(File directory) {
        Properties properties = previewProperties(directory);
        HorizonQAProperties.ParsedProperties options = HorizonQAProperties.parse(properties);
        // Check before starting preview so a regression cannot access an unintended network share.
        assertEquals(directory, options.previewReportFile());
        assertEquals(directory, HorizonQAProperties.junitReportFile(options, folder.getRoot()));
        assertEquals(directory, HorizonQAProperties.statusReportFile(options, folder.getRoot()));
        assertPathFailure(properties, "horizonqa.reportDir");
    }

    private void assertInvalidPath(String property, String filename) throws Exception {
        File directory = folder.newFolder();
        Properties properties = previewProperties(directory);
        Path junit = new File(directory, "TEST-horizonqa.xml").toPath();
        Path status = new File(directory, "horizonqa-result.json").toPath();
        properties.setProperty("horizonqa.reportFile", junit.toString());
        properties.setProperty("horizonqa.statusFile", status.toString());
        properties.setProperty(property, new File(directory, filename).getPath());
        byte[] previous = "previous run".getBytes(StandardCharsets.UTF_8);
        Files.write(junit, previous);
        Files.write(status, previous);

        assertPathFailure(properties, property);
        assertArrayEquals(previous, Files.readAllBytes(junit));
        assertArrayEquals(previous, Files.readAllBytes(status));
        assertFalse(new File(directory, "horizonqa-preview.json").exists());
    }

    private static void assertPathFailure(Properties properties, String property) {
        RecordingProxy proxy = new RecordingProxy(HorizonQAProperties.parse(properties));
        proxy.startAutomaticTests(catalog());
        assertEquals(property, 2, proxy.result.exitCode());
        assertTrue(
            proxy.result.cases()
                .isEmpty());
        assertEquals(
            1,
            proxy.result.issues()
                .size());
        IssueResult issue = proxy.result.issues()
            .get(0);
        assertTrue(issue.fatalInCi());
        assertTrue(
            issue.message(),
            issue.message()
                .contains(property));
    }

    @Test
    public void previewRejectsExecutionReportAliasesWithoutOverwritingThem() throws Exception {
        File directory = folder.newFolder();
        Path target = new File(directory, "horizonqa-preview.json").toPath();
        Path other = new File(directory, "other").toPath();
        byte[] previous = "previous run".getBytes(StandardCharsets.UTF_8);
        Files.write(target, previous);
        Files.write(other, previous);
        GameTestCatalog catalog = catalog();
        String alias = new File(directory, "alias/../horizonqa-preview.json").getPath();
        for (boolean statusAlias : new boolean[] { true, false }) {
            Properties properties = previewProperties(directory);
            properties.setProperty("horizonqa.statusFile", statusAlias ? alias : other.toString());
            properties.setProperty("horizonqa.reportFile", statusAlias ? other.toString() : alias);
            RecordingProxy proxy = new RecordingProxy(HorizonQAProperties.parse(properties));
            proxy.startAutomaticTests(catalog);
            assertEquals(2, proxy.result.exitCode());
            assertEquals(
                "REPORT_PATH_ERROR",
                proxy.result.issues()
                    .get(0)
                    .kind());
            assertArrayEquals(previous, Files.readAllBytes(target));
            assertArrayEquals(previous, Files.readAllBytes(other));
        }
    }

    @Test
    public void invalidAutomaticPolicyCannotImpersonateACommand() throws Exception {
        File directory = folder.newFolder();
        Properties properties = previewProperties(directory);
        properties.setProperty("horizonqa.selectionMode", "manual");
        RecordingProxy proxy = new RecordingProxy(HorizonQAProperties.parse(properties));
        proxy.startAutomaticTests(catalog());
        assertEquals(2, proxy.result.exitCode());
        assertTrue(
            proxy.result.issues()
                .get(0)
                .message()
                .contains("manual"));
        JsonObject json = readPreview(directory);
        assertEquals("invalid", string(json, "selectionMode"));
        assertEquals(0, ids(json).length);
    }

    private static GameTestCatalog catalog() {
        ASMDataTable table = new ASMDataTable();
        for (Class<?> holder : Arrays.asList(GTNHExampleTests.class, ParameterizedTests.class, Probe.class)) {
            table.addASMData(
                null,
                GameTestHolder.class.getName(),
                holder.getName(),
                holder.getName(),
                Collections.emptyMap());
        }
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("value", "probe");
        metadata.put("clientOnly", true);
        String clientHolder = "unavailable.client.ScreenTests";
        table.addASMData(null, GameTestHolder.class.getName(), clientHolder, clientHolder, metadata);
        table.addASMData(null, GameTest.class.getName(), clientHolder, "opens()V", Collections.emptyMap());
        return GameTestRegistry.discoverTests(table);
    }

    private static Properties previewProperties(File directory) {
        Properties properties = new Properties();
        properties.setProperty("horizonqa.mode", "ci");
        properties.setProperty("horizonqa.reportDir", directory.getPath());
        properties.setProperty("horizonqa.preview", "true");
        return properties;
    }

    private static JsonObject readPreview(File directory) throws Exception {
        byte[] bytes = Files.readAllBytes(new File(directory, "horizonqa-preview.json").toPath());
        return GSON.fromJson(new String(bytes, StandardCharsets.UTF_8), JsonObject.class);
    }

    private JsonObject preview(String request, boolean exact, int expectedCode) throws Exception {
        GameTestCatalog catalog = catalog();
        File directory = folder.newFolder();
        Properties properties = previewProperties(directory);
        if (exact) properties.setProperty("horizonqa.selectionMode", "exact");
        if (request != null) properties.setProperty("horizonqa.tests", request);
        HorizonQAProperties.ParsedProperties options = HorizonQAProperties.parse(properties);
        RecordingProxy proxy = new RecordingProxy(options);
        proxy.startAutomaticTests(catalog);
        assertEquals(expectedCode, proxy.result.exitCode());
        assertTrue(
            proxy.result.cases()
                .isEmpty());
        assertFalse(new File(directory, "TEST-horizonqa.xml").exists());
        assertFalse(new File(directory, "horizonqa-result.json").exists());
        JsonObject json = readPreview(directory);
        assertEquals(
            expectedCode,
            json.get("exitCode")
                .getAsInt());
        return json;
    }

    private static String[] ids(JsonObject json) {
        return GSON.fromJson(json.get("selectedIds"), String[].class);
    }

    private static String string(JsonObject json, String field) {
        return json.get(field)
            .getAsString();
    }

    private static class RecordingProxy extends CommonProxy {

        private RunResult result;

        RecordingProxy(HorizonQAProperties.ParsedProperties options) {
            super(options);
        }

        @Override
        public void finishRun(RunResult result) {
            this.result = result;
        }
    }

    @GameTestHolder("probe")
    public static class Probe {

        private static int calls;

        @BeforeBatch("")
        public static void before() {
            calls++;
        }

        @AfterBatch("")
        public static void after() {
            calls++;
        }

        @GameTest
        public static void body(GameTestHelper helper) {
            calls++;
        }

        @GameTest
        public static void invalidSignature() {}
    }
}
