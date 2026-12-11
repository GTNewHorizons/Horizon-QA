package com.gtnewhorizons.horizonqa.report;

import java.io.File;
import java.io.IOException;

import org.apache.logging.log4j.Logger;

import com.gtnewhorizons.horizonqa.internal.FatalErrors;

public final class RunReportWriter {

    private RunReportWriter() {}

    public static RunResult write(RunResult result, File junitFile, File statusFile, Logger log) {
        RunResult console = writeConsole(result, log);
        RunResult reported = writeJUnit(console, junitFile, log);
        try {
            StatusJsonReporter.write(reported, statusFile);
            log.info("Status JSON report written to {}", path(statusFile));
            return reported;
        } catch (IOException | RuntimeException | Error e) {
            FatalErrors.rethrow(e);
            log.error("Failed to write status JSON report: {}", e.getMessage());
            RunResult failed = reported.withAdditionalIssue(IssueResult.reporting("status", path(statusFile), e));
            // Preserve the reporting error in JUnit if it is the only surviving artifact
            return reported == console ? writeJUnit(failed, junitFile, log) : failed;
        }
    }

    private static RunResult writeJUnit(RunResult result, File junitFile, Logger log) {
        try {
            JUnitXmlReporter.write(result, junitFile);
            log.info("JUnit XML report written to {}", path(junitFile));
            return result;
        } catch (IOException | RuntimeException | Error e) {
            FatalErrors.rethrow(e);
            log.error("Failed to write JUnit XML report: {}", e.getMessage());
            return result.withAdditionalIssue(IssueResult.reporting("junit", path(junitFile), e));
        }
    }

    public static RunResult writeConsole(RunResult result, Logger log) {
        try {
            ConsoleReporter.report(result);
        } catch (RuntimeException e) {
            log.error("Failed to write console report: {}", e.getMessage());
            result = result.withAdditionalIssue(IssueResult.reporting("console", "", e));
        } catch (Error e) {
            FatalErrors.rethrow(e);
            log.error("Failed to write console report: {}", e.getMessage());
            result = result.withAdditionalIssue(IssueResult.reporting("console", "", e));
        }
        return result;
    }

    private static String path(File file) {
        return file == null ? "" : file.getAbsolutePath();
    }
}
