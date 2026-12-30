package com.gtnewhorizons.horizonqa.report;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ReportPathPreflightTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void createsParentsAndDeletesSentinelFiles() {
        File parent = new File(temporaryFolder.getRoot(), "reports/nested");
        File junit = new File(parent, "TEST-horizonqa.xml");
        File status = new File(parent, "horizonqa-result.json");

        List<IssueResult> issues = ReportPathPreflight.check(junit, status);

        assertTrue(issues.isEmpty());
        assertTrue(parent.isDirectory());
        File[] sentinels = parent.listFiles((dir, name) -> name.startsWith(".horizonqa-preflight-"));
        assertEquals(0, sentinels == null ? 0 : sentinels.length);
    }

    @Test
    public void rejectsSameJunitAndStatusPath() throws Exception {
        File output = temporaryFolder.newFile("same-output.xml");

        List<IssueResult> issues = ReportPathPreflight.check(output, output);

        assertEquals(1, issues.size());
        assertEquals(
            "reportPath:sameOutput",
            issues.get(0)
                .id());
        assertEquals(
            "REPORT_PATH_ERROR",
            issues.get(0)
                .kind());
    }

    @Test
    public void rejectsTargetDirectories() throws Exception {
        File junit = temporaryFolder.newFolder("junit-directory");
        File status = new File(temporaryFolder.getRoot(), "status.json");

        List<IssueResult> issues = ReportPathPreflight.check(junit, status);

        assertEquals(1, issues.size());
        assertEquals(
            "reportPath:junit:targetDirectory",
            issues.get(0)
                .id());
    }

    @Test
    public void previewRejectsNestedReportPathsBeforeCreatingFolders() throws Exception {
        File directory = new File(temporaryFolder.getRoot(), "new");
        assertPreviewConflict(directory, directory.toPath());
        assertPreviewConflict(directory, new File(directory, "horizonqa-preview.json/report").toPath());
        assertNull(
            ReportPathPreflight.checkPreview(
                new File(directory, "horizonqa-preview.json").toPath(),
                new File(directory, "horizonqa-preview.json.bak").toPath()));
        assertFalse(directory.exists());
    }

    @Test
    public void previewKeepsExecutionReportsReachableThroughDirectoryLinks() throws Exception {
        File directory = temporaryFolder.newFolder();
        Path target = new File(directory, "horizonqa-preview.json").toPath();
        Path previous = temporaryFolder.newFolder()
            .toPath();
        try {
            Files.createSymbolicLink(target, previous);
        } catch (IOException | UnsupportedOperationException | SecurityException cannotCreateSymlinks) {
            assumeNoException(cannotCreateSymlinks);
        }
        Path report = target.resolve("report");
        byte[] bytes = "previous run".getBytes(StandardCharsets.UTF_8);
        Files.write(report, bytes);
        assertPreviewConflict(
            directory,
            temporaryFolder.newFile()
                .toPath());
        assertPreviewConflict(directory, report);
        assertTrue(Files.isSymbolicLink(target));
        assertArrayEquals(bytes, Files.readAllBytes(report));
    }

    @Test
    public void previewRejectsHardLinksToExecutionReports() throws Exception {
        File directory = temporaryFolder.newFolder();
        Path target = new File(directory, "horizonqa-preview.json").toPath();
        Path report = temporaryFolder.newFile()
            .toPath();
        try {
            Files.createLink(target, report);
        } catch (IOException | UnsupportedOperationException | SecurityException cannotCreateLinks) {
            assumeNoException(cannotCreateLinks);
        }
        assertPreviewConflict(directory, report);
        assertTrue(Files.isSameFile(target, report));
    }

    @Test
    public void firstPreviewRejectsSymlinkAliasesEvenBeforeOutputDirectoriesExist() throws Exception {
        File reports = temporaryFolder.newFolder();
        Path alias = temporaryFolder.getRoot()
            .toPath()
            .resolve("alias");
        Path dangling = temporaryFolder.getRoot()
            .toPath()
            .resolve("status");
        Path indirect = temporaryFolder.getRoot()
            .toPath()
            .resolve("indirect");
        Path chained = alias.resolveSibling("chained");
        File directory = new File(reports, "new");
        File preview = new File(directory, "horizonqa-preview.json");
        try {
            Files.createSymbolicLink(alias, reports.toPath());
            Files.createSymbolicLink(
                reports.toPath()
                    .resolve("latest"),
                Paths.get("new"));
            Files.createSymbolicLink(
                chained,
                reports.toPath()
                    .resolve("new/../latest/horizonqa-preview.json"));
            Files.createDirectory(new File(reports, "child").toPath());
            Files.createSymbolicLink(alias.resolveSibling("jump"), new File(reports, "child").toPath());
            Files.createSymbolicLink(indirect, Paths.get("jump/../new/horizonqa-preview.json"));
            Files.createSymbolicLink(
                dangling,
                dangling.getParent()
                    .relativize(preview.toPath()));
        } catch (IOException | UnsupportedOperationException | SecurityException cannotCreateSymlinks) {
            assumeNoException(cannotCreateSymlinks);
        }
        for (Path destination : Arrays
            .asList(alias.resolve("new/horizonqa-preview.json"), dangling, indirect, chained)) {
            assertPreviewConflict(directory, destination);
            assertFalse(preview.exists());
            assertFalse(directory.exists());
        }
    }

    private static void assertPreviewConflict(File directory, Path report) throws IOException {
        Path preview = new File(directory, "horizonqa-preview.json").toPath();
        IssueResult issue = ReportPathPreflight.checkPreview(preview, report);
        assertNotNull(report.toString(), issue);
        assertEquals("REPORT_PATH_ERROR", issue.kind());
        assertTrue(issue.fatalInCi());
    }
}
