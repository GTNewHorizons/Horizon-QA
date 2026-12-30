package com.gtnewhorizons.horizonqa.report;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemLoopException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class ReportPathPreflight {

    private static final byte[] SENTINEL_BYTES = "horizonqa preflight\n".getBytes(StandardCharsets.UTF_8);

    private ReportPathPreflight() {}

    public static List<IssueResult> check(File junitReportFile, File statusReportFile) {
        List<IssueResult> issues = new ArrayList<>();
        Path junitTarget = normalize(junitReportFile);
        Path statusTarget = normalize(statusReportFile);
        Map<String, ParentTarget> parents = new TreeMap<>();

        createParentAndCollect("junit", junitTarget, issues, parents);
        createParentAndCollect("status", statusTarget, issues, parents);

        if (junitTarget != null && statusTarget != null && pathKey(junitTarget).equals(pathKey(statusTarget))) {
            issues.add(
                issue(
                    "reportPath:sameOutput",
                    "same-output",
                    junitTarget,
                    "JUnit XML and status JSON report paths resolve to the same file: " + junitTarget,
                    null));
        }

        rejectTargetDirectory("junit", junitTarget, issues);
        rejectTargetDirectory("status", statusTarget, issues);

        for (ParentTarget parent : parents.values()) {
            verifySentinel(parent, issues);
        }

        return Collections.unmodifiableList(issues);
    }

    private static Path normalize(File file) {
        if (file == null) {
            return null;
        }
        return file.toPath()
            .toAbsolutePath()
            .normalize();
    }

    private static void createParentAndCollect(String label, Path target, List<IssueResult> issues,
        Map<String, ParentTarget> parents) {
        if (target == null) {
            issues.add(
                issue(
                    "reportPath:" + label + ":missing",
                    label,
                    null,
                    "Missing " + label + " report output path",
                    null));
            return;
        }

        Path parent = target.getParent();
        if (parent == null) {
            issues.add(
                issue(
                    "reportPath:" + label + ":missingParent",
                    label,
                    target,
                    "Report output path has no parent directory: " + target,
                    null));
            return;
        }

        try {
            Files.createDirectories(parent);
        } catch (IOException | SecurityException e) {
            issues.add(
                issue(
                    "reportPath:" + label + ":parent",
                    label,
                    target,
                    "Cannot create parent directory for " + label + " report '" + target + "': " + e.getMessage(),
                    e));
            return;
        }

        String key = pathKey(parent);
        ParentTarget parentTarget = parents.computeIfAbsent(key, ignored -> new ParentTarget(parent));
        parentTarget.labels.add(label);
    }

    private static void rejectTargetDirectory(String label, Path target, List<IssueResult> issues) {
        if (target == null) {
            return;
        }
        try {
            if (Files.isDirectory(target)) {
                issues.add(
                    issue(
                        "reportPath:" + label + ":targetDirectory",
                        label,
                        target,
                        label + " report target is a directory, expected a file: " + target,
                        null));
            }
        } catch (SecurityException e) {
            issues.add(
                issue(
                    "reportPath:" + label + ":targetAccess",
                    label,
                    target,
                    "Cannot inspect " + label + " report target '" + target + "': " + e.getMessage(),
                    e));
        }
    }

    private static void verifySentinel(ParentTarget parent, List<IssueResult> issues) {
        Path sentinel = null;
        Exception sentinelError = null;
        try {
            sentinel = Files.createTempFile(parent.path, ".horizonqa-preflight-", ".tmp");
            sentinel.toFile()
                .deleteOnExit();
            Files.write(sentinel, SENTINEL_BYTES);
        } catch (IOException | SecurityException e) {
            sentinelError = e;
            issues.add(
                issue(
                    parentIssueId(parent, "sentinel-write"),
                    parentIssueName(parent),
                    parent.path,
                    "Cannot write sentinel report file in '" + parent.path + "': " + e.getMessage(),
                    sentinelError));
        } finally {
            if (sentinel != null) {
                try {
                    if (!Files.deleteIfExists(sentinel) && sentinelError == null) {
                        issues.add(
                            issue(
                                parentIssueId(parent, "sentinel-delete"),
                                parentIssueName(parent),
                                sentinel,
                                "Cannot delete sentinel report file '" + sentinel + "'",
                                null));
                    }
                } catch (IOException | SecurityException e) {
                    issues.add(
                        issue(
                            parentIssueId(parent, "sentinel-delete"),
                            parentIssueName(parent),
                            sentinel,
                            "Cannot delete sentinel report file '" + sentinel + "': " + e.getMessage(),
                            e));
                }
            }
        }
    }

    private static IssueResult issue(String id, String name, Path target, String message, Exception error) {
        return IssueResult.reportPath(id, name, target == null ? "" : target.toString(), message, error);
    }

    private static String parentIssueId(ParentTarget parent, String suffix) {
        return "reportPath:parent:" + hex(pathKey(parent.path)) + ":" + suffix;
    }

    private static String parentIssueName(ParentTarget parent) {
        return String.join("+", parent.labels);
    }

    /** Check before creating directories. Publishing a preview must leave both execution reports reachable. */
    static IssueResult checkPreview(Path target, Path... reports) throws IOException {
        if (Files.isDirectory(target)) {
            return issue("reportPath:preview", "directory", target, "Preview target is a directory: " + target, null);
        }
        Path preview = resolveOutput(target);
        for (Path report : reports) {
            Path output = resolveOutput(report);
            boolean same = preview.equals(output)
                || (Files.exists(target) && Files.exists(report) && Files.isSameFile(target, report));
            if (same || preview.startsWith(output) || output.startsWith(preview)) {
                String message = same ? "Preview and execution report paths resolve to the same file: " + target
                    : "One report path is a parent of the other: " + target + " and " + report;
                return issue("reportPath:preview", "conflict", target, message, null);
            }
        }
        return null;
    }

    /** Follow each link before interpreting the next component, including ".." after a missing directory. */
    private static Path resolveOutput(Path path) throws IOException {
        Path absolute = path.toAbsolutePath()
            .normalize();
        Path resolved = absolute.getRoot();
        Deque<Path> remaining = new ArrayDeque<>();
        absolute.forEach(remaining::addLast);
        int links = 0;
        while (!remaining.isEmpty()) {
            Path next = resolved.resolve(remaining.removeFirst())
                .normalize();
            if (!Files.isSymbolicLink(next)) {
                resolved = next;
                continue;
            }
            if (++links > 40) throw new FileSystemLoopException(next.toString());
            Path link = resolved.resolve(Files.readSymbolicLink(next))
                .toAbsolutePath();
            resolved = link.getRoot();
            for (int i = link.getNameCount() - 1; i >= 0; i--) {
                remaining.addFirst(link.getName(i));
            }
        }
        return resolveExisting(resolved);
    }

    private static String pathKey(Path path) {
        String value = resolveExisting(path).toString();
        return isWindows() ? value.toLowerCase(Locale.ROOT) : value;
    }

    private static Path resolveExisting(Path path) {
        Path resolved = path.toAbsolutePath()
            .normalize();
        try {
            if (Files.exists(resolved)) {
                resolved = resolved.toRealPath();
            } else {
                Path parent = resolved.getParent();
                if (parent != null && Files.exists(parent)) {
                    resolved = parent.toRealPath()
                        .resolve(resolved.getFileName())
                        .normalize();
                }
            }
        } catch (IOException | SecurityException ignored) {}

        return resolved;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "")
            .toLowerCase(Locale.ROOT)
            .contains("win");
    }

    private static String hex(String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            int v = b & 0xFF;
            if (v < 0x10) {
                out.append('0');
            }
            out.append(Integer.toHexString(v));
        }
        return out.toString();
    }

    private static final class ParentTarget {

        final Path path;
        final Set<String> labels = new TreeSet<>();

        ParentTarget(Path path) {
            this.path = path;
        }
    }
}
