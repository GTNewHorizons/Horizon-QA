package com.gtnewhorizons.horizonqa.report;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.internal.DiscoveryIssue;
import com.gtnewhorizons.horizonqa.internal.GameTestCatalog;
import com.gtnewhorizons.horizonqa.internal.GameTestCatalog.HolderRequirements;
import com.gtnewhorizons.horizonqa.internal.GameTestDefinition;
import com.gtnewhorizons.horizonqa.internal.GameTestSelection;

/** Publishes runtime discovery separately from the evidence produced by executing a suite. */
public final class SelectionPreviewReporter {

    private static final Logger LOG = LogManager.getLogger("GameTest");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .disableHtmlEscaping()
        .create();

    private final File target;
    private final File junit;
    private final File status;
    private final JsonObject out;

    public SelectionPreviewReporter(String selectionMode, boolean client, File target, File junit, File status) {
        this.target = target;
        this.junit = junit;
        this.status = status;
        out = header(selectionMode, client, false);
    }

    private static JsonObject header(String selectionMode, boolean client, boolean provisional) {
        JsonObject out = new JsonObject();
        out.addProperty("schemaVersion", 1);
        if (HorizonQAProperties.LAUNCH_ID != null) out.addProperty("launchId", HorizonQAProperties.LAUNCH_ID);
        out.addProperty("runtime", client ? "client" : "server");
        out.addProperty("provisional", provisional);
        out.addProperty("selectionMode", selectionMode);
        out.add("selectedIds", new JsonArray());
        out.add("tests", new JsonArray());
        out.add("unavailable", new JsonArray());
        out.add("discoveryIssues", new JsonArray());
        return out;
    }

    /** Save discovery from a supervised execution for offline lookup, without running providers a second time. */
    public static void saveCatalog(GameTestCatalog catalog, boolean client, File directory, File junit, File status) {
        File target = new File(directory, "horizonqa-catalog.json");
        try {
            IssueResult conflict = ReportPathPreflight.checkPreview(target.toPath(), junit.toPath(), status.toPath());
            if (conflict != null) {
                LOG.warn("Skipping offline catalog: {}", conflict.message());
                return;
            }
            JsonObject snapshot = header("prefix", client, true);
            describe(snapshot, catalog, catalog.select(true, Collections.emptyList()), false);
            AtomicReportWriter.write(
                target,
                path -> Files.write(
                    path,
                    GSON.toJson(snapshot)
                        .getBytes(StandardCharsets.UTF_8)));
        } catch (IOException | RuntimeException e) {
            // A missing optional cache must not change the execution verdict.
            LOG.warn("Could not save offline catalog {}", target, e);
        }
    }

    /** Retain the discovered metadata if client shutdown adds a failure after the initial preview. */
    public void describe(GameTestCatalog catalog, GameTestSelection selection) {
        LOG.info(
            "Selection preview (runtime={}, selectionMode={}, provisional=false)",
            out.get("runtime")
                .getAsString(),
            out.get("selectionMode")
                .getAsString());
        describe(out, catalog, selection, true);
    }

    private static void describe(JsonObject out, GameTestCatalog catalog, GameTestSelection selection, boolean log) {
        JsonArray ids = new JsonArray();
        JsonArray tests = new JsonArray();
        for (GameTestDefinition test : selection.selectedTests()) {
            ids.add(new JsonPrimitive(test.getTestId()));
            tests.add(
                describe(test, catalog.requirements(test), test.isSkippedAtDiscovery() ? "skipped" : "available", log));
        }
        out.add("selectedIds", ids);
        out.add("tests", tests);
        JsonArray unavailable = new JsonArray();
        for (GameTestDefinition test : selection.unavailableTests()) {
            unavailable.add(describe(test, catalog.requirements(test), "unavailable", log));
        }
        out.add("unavailable", unavailable);
        List<DiscoveryIssue> discovery = catalog.diagnostics()
            .issues();
        if (log) {
            for (DiscoveryIssue issue : discovery) LOG.warn("[{}] {} - {}", issue.kind(), issue.id(), issue.message());
        }
        out.add("discoveryIssues", GSON.toJsonTree(discovery));
    }

    /** Also used when startup fails before discovery, so no execution reports are touched. */
    public RunResult write(RunResult result) {
        out.addProperty("exitCode", result.exitCode());
        JsonArray errors = new JsonArray();
        for (IssueResult issue : result.issues()) {
            LOG.error("[{}] {} - {}", issue.kind(), issue.id(), issue.message());
            errors.add(StatusJsonReporter.issue(issue));
        }
        out.add("issues", errors);
        try {
            // The target depends only on reportDir, so any later failure comes from that file's own property.
            IssueResult conflict = ReportPathPreflight.checkPreview(
                toPath(target, HorizonQAProperties.REPORT_DIR_PROPERTY),
                toPath(junit, HorizonQAProperties.REPORT_FILE_PROPERTY),
                toPath(status, HorizonQAProperties.STATUS_FILE_PROPERTY));
            if (conflict != null) {
                LOG.error(conflict.message());
                return result.withAdditionalIssue(conflict);
            }
            AtomicReportWriter
                .write(target, path -> Files.write(path, (GSON.toJson(out) + "\n").getBytes(StandardCharsets.UTF_8)));
            LOG.info(
                "Selection preview written to {} ({} selected, exit code {})",
                target,
                out.getAsJsonArray("selectedIds")
                    .size(),
                result.exitCode());
            return result;
        } catch (IOException | RuntimeException e) {
            LOG.error("Failed to write selection preview to {}", target, e);
            return result.withAdditionalIssue(IssueResult.reporting("preview", target.getPath(), e));
        }
    }

    private static Path toPath(File file, String property) {
        try {
            return file.toPath();
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException(
                "Invalid -D" + property + " (expected a file system path): " + e.getMessage(),
                e);
        }
    }

    private static JsonObject describe(GameTestDefinition test, HolderRequirements requirements, String availability,
        boolean log) {
        JsonObject out = new JsonObject();
        out.addProperty("id", test.getTestId());
        out.addProperty("holder", test.getHolderClassName());
        out.addProperty("template", test.getTemplateName());
        out.addProperty("timeoutTicks", test.getTimeoutTicks());
        out.addProperty("required", test.isRequired());
        out.add("requiredMods", GSON.toJsonTree(requirements.requiredMods()));
        out.addProperty("clientOnly", requirements.clientOnly());
        out.addProperty("availability", availability);
        out.addProperty("unresolvedCaseFamily", test.isUnresolvedCaseFamily());
        if (test.isSkippedAtDiscovery()) out.addProperty("reason", test.getDiscoverySkipReason());
        if (!log) return out;
        LOG.info(
            "[{}] {} holder={} template={} timeoutTicks={} required={} requiredMods={} clientOnly={}{}{}",
            availability,
            test.getTestId(),
            test.getHolderClassName(),
            test.getTemplateName(),
            test.getTimeoutTicks(),
            test.isRequired(),
            requirements.requiredMods(),
            requirements.clientOnly(),
            test.isUnresolvedCaseFamily() ? " unresolvedCaseFamily=true" : "",
            test.isSkippedAtDiscovery() ? " - " + test.getDiscoverySkipReason() : "");
        return out;
    }
}
