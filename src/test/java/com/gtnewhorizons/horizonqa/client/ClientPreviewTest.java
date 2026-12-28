package com.gtnewhorizons.horizonqa.client;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.internal.GameTestCatalog;
import com.gtnewhorizons.horizonqa.internal.GameTestRegistry;
import com.gtnewhorizons.horizonqa.report.RunResult;
import com.gtnewhorizons.horizonqa.report.SelectionPreviewReporter;

import cpw.mods.fml.common.discovery.ASMDataTable;

public class ClientPreviewTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void shutdownFailureUpdatesOnlyThePreviewAndKeepsDiscoveredIds() throws Exception {
        File target = folder.newFile("horizonqa-preview.json");
        File junit = folder.newFile("TEST-horizonqa.xml");
        File status = folder.newFile("horizonqa-result.json");
        byte[] previous = "previous run".getBytes(StandardCharsets.UTF_8);
        for (File file : Arrays.asList(junit, status)) Files.write(file.toPath(), previous);
        SelectionPreviewReporter preview = new SelectionPreviewReporter("prefix", true, target, junit, status);
        ASMDataTable table = new ASMDataTable();
        String holder = Probe.class.getName();
        table.addASMData(null, GameTestHolder.class.getName(), holder, holder, Collections.emptyMap());
        GameTestCatalog catalog = GameTestRegistry.discoverTests(table);
        preview.describe(catalog, catalog.select(true, Collections.emptyList()));
        RunResult initial = preview.write(RunResult.preRun("preview", Collections.emptyList(), ""));
        assertEquals(0, initial.exitCode());

        RunResult failed = ClientTestRuntime
            .restoreClient(initial, () -> { throw new IllegalStateException("restore failed"); });
        assertEquals(
            2,
            ClientTestRuntime.publishFailure(preview, failed)
                .exitCode());

        assertArrayEquals(previous, Files.readAllBytes(junit.toPath()));
        assertArrayEquals(previous, Files.readAllBytes(status.toPath()));
        JsonObject json = new Gson()
            .fromJson(new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8), JsonObject.class);
        assertEquals(
            2,
            json.get("exitCode")
                .getAsInt());
        assertEquals(
            "probe:Probe.body",
            json.getAsJsonArray("selectedIds")
                .get(0)
                .getAsString());
        assertTrue(
            json.getAsJsonArray("issues")
                .get(0)
                .getAsJsonObject()
                .get("message")
                .getAsString()
                .contains("restore failed"));
    }

    @GameTestHolder("probe")
    public static class Probe {

        @GameTest
        public static void body(GameTestHelper helper) {}
    }
}
