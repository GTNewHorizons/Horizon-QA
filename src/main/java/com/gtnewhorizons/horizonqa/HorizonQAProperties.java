package com.gtnewhorizons.horizonqa;

import java.io.File;
import java.nio.file.InvalidPathException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;

public final class HorizonQAProperties {

    public static final String MODE_PROPERTY = "horizonqa.mode";
    public static final String CLIENT_PROPERTY = "horizonqa.client";
    public static final String MANUAL_SESSION_PROPERTY = "horizonqa.manualSession";
    public static final String CLIENT_SOUND_PROPERTY = "horizonqa.client.sound";
    public static final String WORLD_PROPERTY = "horizonqa.world";
    public static final String AUTO_RUN_PROPERTY = "horizonqa.autoRun";
    public static final String STOP_SERVER_PROPERTY = "horizonqa.stopServer";
    public static final String TURBO_PROPERTY = "horizonqa.turbo";
    public static final String GRID_ORIGIN_PROPERTY = "horizonqa.gridOrigin";
    public static final String TESTS_PROPERTY = "horizonqa.tests";
    /** Set to {@code exact} to require a nonempty list of distinct registered IDs for automatic runs. */
    public static final String SELECTION_MODE_PROPERTY = "horizonqa.selectionMode";
    /** Set to {@code true} to publish automatic selection as text and JSON without starting any batches. */
    public static final String PREVIEW_PROPERTY = "horizonqa.preview";
    public static final String ALLOW_NO_TESTS_PROPERTY = "horizonqa.allowNoTests";
    public static final String ALLOW_LEGACY_NUMERIC_ITEM_IDS_PROPERTY = "horizonqa.allowLegacyNumericItemIds";
    public static final String REPORT_FILE_PROPERTY = "horizonqa.reportFile";
    public static final String REPORT_DIR_PROPERTY = "horizonqa.reportDir";
    public static final String STATUS_FILE_PROPERTY = "horizonqa.statusFile";
    public static final String EVENTS_PROPERTY = "horizonqa.events";

    private static final String DEFAULT_JUNIT_REPORT = "TEST-horizonqa.xml";
    private static final String DEFAULT_STATUS_REPORT = "horizonqa-result.json";
    /** Maximum number of full server ticks requested per normal server-loop iteration */
    public static final int MAX_TURBO_MULTIPLIER = 100;
    private static final GridOrigin DEFAULT_GRID_ORIGIN = new GridOrigin(0, 64, 0);

    /** Identifies reports from the same supervised game process, or null for a direct launch */
    public static final String LAUNCH_ID = System.getProperty("horizonqa.launchId");

    private static final ParsedProperties PARSED = parse();

    private HorizonQAProperties() {}

    /** Enables an isolated integrated client for automated tests or a selected manual laboratory. */
    public static boolean clientTestsEnabled() {
        return PARSED.clientTests() || !manualSessionId().isEmpty();
    }

    /** Enables automated input isolation and cursor control in test clients. */
    public static boolean clientAutomationEnabled() {
        return MultiplayerFiles.client() || clientTestsEnabled() && manualSessionId().isEmpty();
    }

    /** Explicit laboratory selector, using the same namespace:Holder.method identity as test discovery. */
    public static String manualSessionId() {
        return manualSessionId(System.getProperty(MANUAL_SESSION_PROPERTY));
    }

    private static String manualSessionId(String raw) {
        return raw == null ? "" : raw.trim();
    }

    /** Enables configured sound levels in otherwise silent automated client sessions without changing saved options */
    public static boolean clientSoundEnabled() {
        return Boolean.getBoolean(CLIENT_SOUND_PROPERTY);
    }

    public static Mode mode() {
        return PARSED.mode();
    }

    public static String rawMode() {
        return PARSED.rawMode();
    }

    public static boolean hasModeError() {
        return PARSED.modeIssue() != null;
    }

    public static String modeError() {
        return PARSED.modeIssue() != null ? PARSED.modeIssue()
            .message() : null;
    }

    public static boolean isOff() {
        return PARSED.mode() == Mode.OFF;
    }

    public static boolean isActive() {
        return PARSED.mode() == Mode.INTERACTIVE || PARSED.mode() == Mode.CI;
    }

    public static boolean isInteractive() {
        return PARSED.mode() == Mode.INTERACTIVE;
    }

    public static boolean isCi() {
        return PARSED.mode() == Mode.CI;
    }

    public static boolean usesCiServerBehavior() {
        return usesHeadlessServerBehavior();
    }

    public static boolean usesHeadlessServerBehavior() {
        return PARSED.mode() == Mode.CI;
    }

    public static boolean usesReportedCommandBatches() {
        return usesReportedCommandBatches(PARSED);
    }

    public static boolean interactiveFeaturesEnabled() {
        return PARSED.mode() == Mode.INTERACTIVE;
    }

    public static WorldPolicy worldPolicy() {
        return PARSED.worldPolicy();
    }

    public static String worldPolicyName() {
        return PARSED.worldPolicy()
            .name()
            .toLowerCase();
    }

    public static String rawWorld() {
        return PARSED.rawWorld();
    }

    public static boolean usesVoidWorld() {
        return PARSED.worldPolicy() == WorldPolicy.VOID;
    }

    public static boolean autoRunTests() {
        return PARSED.autoRunTests();
    }

    public static String rawAutoRun() {
        return PARSED.rawAutoRun();
    }

    public static boolean stopServerAfterRun() {
        return PARSED.stopServerAfterRun();
    }

    public static String rawStopServer() {
        return PARSED.rawStopServer();
    }

    public static int turboMultiplier() {
        return PARSED.turboMultiplier();
    }

    public static String rawTurbo() {
        return PARSED.rawTurbo();
    }

    public static int gridOriginX() {
        return PARSED.gridOrigin()
            .x();
    }

    public static int gridOriginY() {
        return PARSED.gridOrigin()
            .y();
    }

    public static int gridOriginZ() {
        return PARSED.gridOrigin()
            .z();
    }

    public static String gridOriginName() {
        GridOrigin origin = PARSED.gridOrigin();
        return origin.x() + "," + origin.y() + "," + origin.z();
    }

    public static String rawGridOrigin() {
        return PARSED.rawGridOrigin();
    }

    public static String modeName() {
        return PARSED.mode()
            .name()
            .toLowerCase();
    }

    public static String rawTests() {
        return PARSED.rawTests();
    }

    /** Automatic selector policy, or {@code invalid} when configuration was rejected. */
    public static String selectionMode() {
        return PARSED.selectionMode();
    }

    static ParsedProperties parsed() {
        return PARSED;
    }

    public static boolean selectsAllTests() {
        return PARSED.selectsAllTests();
    }

    public static List<TestSelector> testSelectors() {
        return PARSED.testSelectors();
    }

    public static boolean allowNoTests() {
        return PARSED.allowNoTests();
    }

    public static String rawAllowNoTests() {
        return PARSED.rawAllowNoTests();
    }

    public static boolean allowLegacyNumericItemIds() {
        return PARSED.allowLegacyNumericItemIds();
    }

    public static String rawAllowLegacyNumericItemIds() {
        return PARSED.rawAllowLegacyNumericItemIds();
    }

    public static String reportFile() {
        return PARSED.reportFile();
    }

    public static String reportDir() {
        return PARSED.reportDir();
    }

    public static String statusFile() {
        return PARSED.statusFile();
    }

    public static File junitReportFile() {
        return junitReportFile(PARSED, new File(System.getProperty("user.dir", ".")));
    }

    static File junitReportFile(ParsedProperties parsed, File workingDirectory) {
        return resolveReportFile(parsed, workingDirectory, parsed.reportFile(), DEFAULT_JUNIT_REPORT);
    }

    /** Directory for files written by one test, next to the JUnit report */
    public static File artifactDirectory(String testId) {
        return artifactDirectory(junitReportFile(), testId);
    }

    static File artifactDirectory(File junitReport, String testId) {
        return new File(
            junitReport.getAbsoluteFile()
                .getParentFile(),
            "artifacts/" + testId.replaceAll("[^a-zA-Z0-9._-]", "_"));
    }

    public static File statusReportFile() {
        return statusReportFile(PARSED, new File(System.getProperty("user.dir", ".")));
    }

    static File statusReportFile(ParsedProperties parsed, File workingDirectory) {
        return resolveReportFile(parsed, workingDirectory, parsed.statusFile(), DEFAULT_STATUS_REPORT);
    }

    private static File resolveReportFile(ParsedProperties parsed, File workingDirectory, String explicitFile,
        String defaultName) {
        if (explicitFile != null) return resolveServerFile(workingDirectory, explicitFile);
        if (parsed.reportDir() == null) return resolveServerFile(workingDirectory, defaultName);
        return resolveServerFile(workingDirectory, parsed.reportDir(), defaultName);
    }

    public static boolean eventsEnabled() {
        return PARSED.eventsEnabled();
    }

    public static String rawEvents() {
        return PARSED.rawEvents();
    }

    public static List<PropertyIssue> propertyIssues() {
        return PARSED.issues();
    }

    public static List<PropertyIssue> ciInfrastructureIssues() {
        return PARSED.automaticIssues();
    }

    public static List<PropertyIssue> reportInfrastructureIssues() {
        return reportInfrastructureIssues(PARSED);
    }

    static List<PropertyIssue> reportInfrastructureIssues(ParsedProperties parsed) {
        return infrastructureIssues(parsed, usesReportedCommandBatches(parsed), false);
    }

    private static List<PropertyIssue> infrastructureIssues(ParsedProperties parsed, boolean enabled,
        boolean includeAutomaticOnlyProperties) {
        List<PropertyIssue> issues = new ArrayList<>();
        if (parsed.modeIssue() != null) {
            issues.add(parsed.modeIssue());
            return Collections.unmodifiableList(issues);
        }
        if (!enabled) {
            return Collections.emptyList();
        }
        for (PropertyIssue issue : parsed.issues()) {
            if (issue.fatalInCi() && (includeAutomaticOnlyProperties || !isAutomaticOnlyIssue(issue))) {
                issues.add(issue);
            }
        }
        return Collections.unmodifiableList(issues);
    }

    private static boolean usesReportedCommandBatches(ParsedProperties parsed) {
        return isActive(parsed.mode()) && parsed.mode() != Mode.INTERACTIVE;
    }

    private static boolean isActive(Mode mode) {
        return mode == Mode.INTERACTIVE || mode == Mode.CI;
    }

    private static boolean isAutomaticOnlyIssue(PropertyIssue issue) {
        return TESTS_PROPERTY.equals(issue.property()) || SELECTION_MODE_PROPERTY.equals(issue.property())
            || PREVIEW_PROPERTY.equals(issue.property())
            || ALLOW_NO_TESTS_PROPERTY.equals(issue.property());
    }

    private static ParsedProperties parse() {
        return parse(System::getProperty);
    }

    static ParsedProperties parse(Properties properties) {
        if (properties == null) {
            return parse(property -> null);
        }
        return parse(properties::getProperty);
    }

    private static ParsedProperties parse(PropertySource properties) {
        List<PropertyIssue> issues = new ArrayList<>();

        BooleanParseResult client = parseStrictBoolean(CLIENT_PROPERTY, properties.getProperty(CLIENT_PROPERTY), false);
        if (client.issue() != null) issues.add(client.issue());

        String rawMode = properties.getProperty(MODE_PROPERTY);
        ModeParseResult mode = parseMode(rawMode);
        if (mode.issue() != null) {
            issues.add(mode.issue());
        }

        String rawWorld = properties.getProperty(WORLD_PROPERTY);
        boolean integrated = client.value()
            || !manualSessionId(properties.getProperty(MANUAL_SESSION_PROPERTY)).isEmpty();
        WorldPolicy defaultWorld = mode.mode() == Mode.CI && !integrated ? WorldPolicy.VOID : WorldPolicy.NORMAL;
        WorldPolicyParseResult world = parseWorldPolicy(rawWorld, defaultWorld);
        if (world.issue() != null) {
            issues.add(world.issue());
        }

        String rawAutoRun = properties.getProperty(AUTO_RUN_PROPERTY);
        BooleanParseResult autoRun = parseStrictBoolean(AUTO_RUN_PROPERTY, rawAutoRun, defaultAutoRun(mode.mode()));
        if (autoRun.issue() != null) {
            issues.add(autoRun.issue());
        }

        String rawStopServer = properties.getProperty(STOP_SERVER_PROPERTY);
        BooleanParseResult stopServer = parseStrictBoolean(
            STOP_SERVER_PROPERTY,
            rawStopServer,
            defaultStopServer(mode.mode(), autoRun.value()));
        if (stopServer.issue() != null) {
            issues.add(stopServer.issue());
        }

        String rawTurbo = properties.getProperty(TURBO_PROPERTY);
        IntegerParseResult turbo = parseTurboMultiplier(rawTurbo);
        if (turbo.issue() != null) {
            issues.add(turbo.issue());
        }

        String rawGridOrigin = properties.getProperty(GRID_ORIGIN_PROPERTY);
        GridOriginParseResult gridOrigin = parseGridOrigin(rawGridOrigin);
        if (gridOrigin.issue() != null) {
            issues.add(gridOrigin.issue());
        }

        String selectionMode = properties.getProperty(SELECTION_MODE_PROPERTY);
        if (selectionMode == null) selectionMode = "prefix";
        if (!"prefix".equals(selectionMode) && !"exact".equals(selectionMode)) {
            issues.add(
                configIssue(
                    "config:" + SELECTION_MODE_PROPERTY,
                    SELECTION_MODE_PROPERTY,
                    "Invalid -D" + SELECTION_MODE_PROPERTY
                        + "="
                        + renderRawValue(selectionMode)
                        + " (expected prefix or exact)",
                    true));
            selectionMode = "invalid";
        }
        BooleanParseResult preview = parseStrictBoolean(
            PREVIEW_PROPERTY,
            properties.getProperty(PREVIEW_PROPERTY),
            false);
        if (preview.issue() != null) issues.add(preview.issue());

        String rawTests = properties.getProperty(TESTS_PROPERTY);
        SelectorParseResult selectors = parseSelectors(rawTests, "exact".equals(selectionMode));
        issues.addAll(selectors.issues());

        String rawAllowNoTests = properties.getProperty(ALLOW_NO_TESTS_PROPERTY);
        BooleanParseResult allowNoTests = parseStrictBoolean(ALLOW_NO_TESTS_PROPERTY, rawAllowNoTests, false);
        if (allowNoTests.issue() != null) {
            issues.add(allowNoTests.issue());
        }

        String rawAllowLegacyNumericItemIds = properties.getProperty(ALLOW_LEGACY_NUMERIC_ITEM_IDS_PROPERTY);
        BooleanParseResult allowLegacyNumericItemIds = parseStrictBoolean(
            ALLOW_LEGACY_NUMERIC_ITEM_IDS_PROPERTY,
            rawAllowLegacyNumericItemIds,
            false);
        if (allowLegacyNumericItemIds.issue() != null) {
            issues.add(allowLegacyNumericItemIds.issue());
        }

        String reportFile = parsePathProperty(
            REPORT_FILE_PROPERTY,
            properties.getProperty(REPORT_FILE_PROPERTY),
            issues);
        String reportDir = parsePathProperty(REPORT_DIR_PROPERTY, properties.getProperty(REPORT_DIR_PROPERTY), issues);
        String statusFile = parsePathProperty(
            STATUS_FILE_PROPERTY,
            properties.getProperty(STATUS_FILE_PROPERTY),
            issues);

        String rawEvents = properties.getProperty(EVENTS_PROPERTY);
        EventsParseResult events = parseEvents(rawEvents);
        if (events.issue() != null) {
            issues.add(events.issue());
        }

        return new ParsedProperties(
            client.value(),
            rawMode,
            mode.mode(),
            mode.issue(),
            rawWorld,
            world.policy(),
            rawAutoRun,
            autoRun.value(),
            rawStopServer,
            stopServer.value(),
            rawTurbo,
            turbo.value(),
            rawGridOrigin,
            gridOrigin.origin(),
            rawTests,
            selectionMode,
            preview.value(),
            selectors.selectsAll(),
            selectors.selectors(),
            rawAllowNoTests,
            allowNoTests.value(),
            rawAllowLegacyNumericItemIds,
            allowLegacyNumericItemIds.value(),
            reportFile,
            reportDir,
            statusFile,
            rawEvents,
            events.enabled(),
            Collections.unmodifiableList(new ArrayList<>(issues)));
    }

    private static ModeParseResult parseMode(String raw) {
        if (raw == null) {
            return new ModeParseResult(Mode.INTERACTIVE, null);
        }
        switch (raw) {
            case "off" -> {
                return new ModeParseResult(Mode.OFF, null);
            }
            case "interactive" -> {
                return new ModeParseResult(Mode.INTERACTIVE, null);
            }
            case "ci" -> {
                return new ModeParseResult(Mode.CI, null);
            }
        }
        String value = renderRawValue(raw);
        return new ModeParseResult(
            Mode.OFF,
            configIssue(
                "config:" + MODE_PROPERTY,
                MODE_PROPERTY,
                "Invalid -D" + MODE_PROPERTY + "=" + value + " (expected one of: off, interactive, ci)",
                true));
    }

    private static boolean defaultAutoRun(Mode mode) {
        return mode == Mode.CI;
    }

    private static boolean defaultStopServer(Mode mode, boolean autoRunTests) {
        return mode == Mode.CI && autoRunTests;
    }

    private static IntegerParseResult parseTurboMultiplier(String raw) {
        if (raw == null) {
            return new IntegerParseResult(1, null);
        }
        Integer value = parseInteger(raw);
        if (value != null && value >= 1 && value <= MAX_TURBO_MULTIPLIER) {
            return new IntegerParseResult(value, null);
        }
        return new IntegerParseResult(
            1,
            configIssue(
                "config:" + TURBO_PROPERTY,
                TURBO_PROPERTY,
                "Invalid -D" + TURBO_PROPERTY
                    + "="
                    + renderRawValue(raw)
                    + " (expected an integer from 1 to "
                    + MAX_TURBO_MULTIPLIER
                    + ")",
                true));
    }

    private static WorldPolicyParseResult parseWorldPolicy(String raw, WorldPolicy defaultPolicy) {
        if (raw == null) {
            return new WorldPolicyParseResult(defaultPolicy, null);
        }
        switch (raw) {
            case "void" -> {
                return new WorldPolicyParseResult(WorldPolicy.VOID, null);
            }
            case "normal" -> {
                return new WorldPolicyParseResult(WorldPolicy.NORMAL, null);
            }
        }
        return new WorldPolicyParseResult(
            defaultPolicy,
            configIssue(
                "config:" + WORLD_PROPERTY,
                WORLD_PROPERTY,
                "Invalid -D" + WORLD_PROPERTY + "=" + renderRawValue(raw) + " (expected void or normal)",
                true));
    }

    private static GridOriginParseResult parseGridOrigin(String raw) {
        if (raw == null) {
            return new GridOriginParseResult(DEFAULT_GRID_ORIGIN, null);
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return invalidGridOrigin(raw);
        }

        String[] parts = value.split(",", -1);
        if (parts.length != 3) {
            return invalidGridOrigin(raw);
        }

        Integer x = parseInteger(parts[0]);
        Integer y = parseInteger(parts[1]);
        Integer z = parseInteger(parts[2]);
        if (x == null || y == null || z == null || y < 0 || y > 255) {
            return invalidGridOrigin(raw);
        }

        return new GridOriginParseResult(new GridOrigin(x, y, z), null);
    }

    private static Integer parseInteger(String raw) {
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static GridOriginParseResult invalidGridOrigin(String raw) {
        return new GridOriginParseResult(
            DEFAULT_GRID_ORIGIN,
            configIssue(
                "config:" + GRID_ORIGIN_PROPERTY,
                GRID_ORIGIN_PROPERTY,
                "Invalid -D" + GRID_ORIGIN_PROPERTY
                    + "="
                    + renderRawValue(raw)
                    + " (expected x,y,z with y between 0 and 255)",
                true));
    }

    static SelectorParseResult parseSelectors(String raw) {
        return parseSelectors(raw, false);
    }

    private static SelectorParseResult parseSelectors(String raw, boolean exact) {
        if (raw == null || raw.isEmpty()) {
            if (exact) {
                return new SelectorParseResult(
                    false,
                    Collections.emptyList(),
                    Collections.singletonList(
                        invalidSelector("Exact selection requires -D" + TESTS_PROPERTY + "=<test-id>.")));
            }
            return new SelectorParseResult(true, Collections.emptyList(), Collections.emptyList());
        }

        List<TestSelector> selectors = new ArrayList<>();
        List<PropertyIssue> issues = new ArrayList<>();
        String[] tokens = raw.split(",", -1);
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i].trim();
            if (token.isEmpty()) {
                issues.add(
                    new PropertyIssue(
                        "selector:invalid",
                        "INVALID_SELECTOR",
                        TESTS_PROPERTY,
                        "Invalid -D" + TESTS_PROPERTY + ": empty selector token at position " + (i + 1),
                        true));
                continue;
            }
            int colon = token.indexOf(':');
            if (exact && (token.indexOf('*') >= 0 || colon <= 0
                || colon == token.length() - 1
                || colon != token.lastIndexOf(':'))) {
                issues.add(invalidSelector("Expected a full test ID for exact selection, got '" + token + "'."));
                continue;
            }
            if (token.indexOf('*') >= 0) {
                issues.add(
                    invalidSelector(
                        "Invalid selector '" + token
                            + "': '*' is not supported; omit -D"
                            + TESTS_PROPERTY
                            + " or set it to an empty value to run all valid tests."));
                continue;
            }

            if (colon < 0) {
                selectors.add(new TestSelector(SelectorType.NAMESPACE_OR_HOLDER, token));
                continue;
            }

            if (colon == 0) {
                issues.add(invalidSelector("Invalid selector '" + token + "' (missing namespace before ':')"));
                continue;
            }
            if (colon == token.length() - 1) {
                issues.add(
                    invalidSelector(
                        "Invalid selector '" + token + "' (use namespace without ':' to select all tests)"));
                continue;
            }
            if (token.indexOf(':', colon + 1) >= 0) {
                issues.add(
                    invalidSelector(
                        "Invalid selector '" + token
                            + "' (expected one ':' in a test id prefix, for example namespace:Class.method)"));
                continue;
            }

            selectors.add(new TestSelector(exact ? SelectorType.EXACT_TEST_ID : SelectorType.TEST_ID_PREFIX, token));
        }

        return new SelectorParseResult(
            false,
            Collections.unmodifiableList(new ArrayList<>(selectors)),
            Collections.unmodifiableList(new ArrayList<>(issues)));
    }

    private static BooleanParseResult parseStrictBoolean(String property, String raw, boolean defaultValue) {
        if (raw == null) {
            return new BooleanParseResult(defaultValue, null);
        }
        switch (raw) {
            case "true" -> {
                return new BooleanParseResult(true, null);
            }
            case "false" -> {
                return new BooleanParseResult(false, null);
            }
        }
        return new BooleanParseResult(
            defaultValue,
            configIssue(
                "config:" + property,
                property,
                "Invalid -D" + property + "=" + renderRawValue(raw) + " (expected true or false)",
                true));
    }

    private static String parsePathProperty(String property, String raw, List<PropertyIssue> issues) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            issues.add(
                configIssue(
                    "config:" + property,
                    property,
                    "Invalid -D" + property + "=" + renderRawValue(raw) + " (expected a file system path)",
                    true));
            return null;
        }
        return value;
    }

    static File resolveServerFile(File workingDirectory, String path) {
        return resolveServerFile(workingDirectory, path, "");
    }

    /**
     * Keeps a path the platform rejects as configured, so reporting fails on it instead of startup. The child is
     * appended only after parsing because it can turn an incomplete UNC path like {@code \\server} into a valid one.
     */
    private static File resolveServerFile(File workingDirectory, String path, String child) {
        File file = new File(path);
        if (!file.isAbsolute()) {
            File base = workingDirectory == null ? new File(System.getProperty("user.dir", ".")) : workingDirectory;
            file = new File(base, path);
        }
        try {
            return file.toPath()
                .toAbsolutePath()
                .resolve(child)
                .normalize()
                .toFile();
        } catch (InvalidPathException e) {
            return file;
        }
    }

    private static EventsParseResult parseEvents(String raw) {
        if (raw == null) {
            return new EventsParseResult(true, null);
        }
        switch (raw) {
            case "on" -> {
                return new EventsParseResult(true, null);
            }
            case "off" -> {
                return new EventsParseResult(false, null);
            }
        }
        return new EventsParseResult(
            true,
            configIssue(
                "config:" + EVENTS_PROPERTY,
                EVENTS_PROPERTY,
                "Invalid -D" + EVENTS_PROPERTY + "=" + renderRawValue(raw) + " (expected on or off)",
                true));
    }

    private static PropertyIssue invalidSelector(String message) {
        return new PropertyIssue("selector:invalid", "INVALID_SELECTOR", TESTS_PROPERTY, message, true);
    }

    private static PropertyIssue configIssue(String id, String property, String message, boolean fatalInCi) {
        return new PropertyIssue(id, "CONFIG_ERROR", property, message, fatalInCi);
    }

    private static String renderRawValue(String raw) {
        return raw == null ? "<unset>"
            : raw.isEmpty() ? "<empty>"
                : raw.trim()
                    .isEmpty() ? "<blank>" : raw;
    }

    public enum Mode {
        OFF,
        INTERACTIVE,
        CI
    }

    public enum WorldPolicy {
        VOID,
        NORMAL
    }

    public enum SelectorType {
        NAMESPACE_OR_HOLDER,
        TEST_ID_PREFIX,
        EXACT_TEST_ID
    }

    @Desugar
    public record TestSelector(SelectorType type, String value) {

    }

    @Desugar
    public record PropertyIssue(String id, String kind, String property, String message, boolean fatalInCi) {

    }

    @Desugar
    record ParsedProperties(boolean clientTests, String rawMode, Mode mode, PropertyIssue modeIssue, String rawWorld,
        WorldPolicy worldPolicy, String rawAutoRun, boolean autoRunTests, String rawStopServer,
        boolean stopServerAfterRun, String rawTurbo, int turboMultiplier, String rawGridOrigin, GridOrigin gridOrigin,
        String rawTests, String selectionMode, boolean preview, boolean selectsAllTests,
        List<TestSelector> testSelectors, String rawAllowNoTests, boolean allowNoTests,
        String rawAllowLegacyNumericItemIds, boolean allowLegacyNumericItemIds, String reportFile, String reportDir,
        String statusFile, String rawEvents, boolean eventsEnabled, List<PropertyIssue> issues) {

        File previewReportFile() {
            return resolveReportFile(this, null, null, "horizonqa-preview.json");
        }

        List<PropertyIssue> automaticIssues() {
            return infrastructureIssues(this, autoRunTests, true);
        }
    }

    @Desugar
    private record ModeParseResult(Mode mode, PropertyIssue issue) {

    }

    @Desugar
    record GridOrigin(int x, int y, int z) {

    }

    @Desugar
    private record WorldPolicyParseResult(WorldPolicy policy, PropertyIssue issue) {

    }

    @Desugar
    private record GridOriginParseResult(GridOrigin origin, PropertyIssue issue) {

    }

    @Desugar
    record SelectorParseResult(boolean selectsAll, List<TestSelector> selectors, List<PropertyIssue> issues) {

    }

    @Desugar
    private record BooleanParseResult(boolean value, PropertyIssue issue) {

    }

    @Desugar
    private record IntegerParseResult(int value, PropertyIssue issue) {

    }

    @Desugar
    private record EventsParseResult(boolean enabled, PropertyIssue issue) {

    }

    private interface PropertySource {

        String getProperty(String property);
    }
}
