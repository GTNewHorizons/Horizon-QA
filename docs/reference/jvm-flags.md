---
title: JVM properties
description: Horizon-QA server JVM properties for interactive authoring, CI execution, reports, selectors, and event recording.
---

# JVM properties

Horizon-QA reads Java system properties from the Minecraft **server** JVM. With RetroFuturaGradle `runServer`, pass them through RFG's `--mcJvmArgs` option:

```text
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
```

Repeat `--mcJvmArgs` for each JVM argument. RFG exposes it as a Gradle collection option and does not split a quoted value on spaces.

Passing `-Dhorizonqa.mode=ci` directly to Gradle sets the property on the Gradle daemon, where the server never sees it.

## `horizonqa.client`

Set `-Dhorizonqa.client=true` on a physical client JVM to enable automatic client scenarios.
Use `horizonqa.mode=ci`. The client defaults to the required normal world, auto-run, shutdown and global turbo `1`.
Dedicated servers filter client-only holders before loading. Integrated clients also execute common holders under their original IDs.
See [Client tests](../guide/client-tests.md) for bootstrap, isolation and runtime prerequisites.

## `horizonqa.client.sound`

For manual laboratories, see the separate [lab audio profile](../guide/client-tests.md#audio-and-gameplay-settings).

Automatic client sessions enabled by `-Dhorizonqa.client=true` silence all sound categories by default. Set `-Dhorizonqa.client.sound=true` to use the configured sound levels as the run default. A scenario can override this with `sound(true)` or `sound(false)`, and teardown restores the run default. The override applies to effective playback levels, including startup, and does not change saved user options or normal interactive gameplay. Pass each property through a separate `--mcJvmArgs` when invoking `runClient`. See [automatic session behavior](../guide/client-tests.md#automated-session-behavior) for isolated options and physical input handling.

## `horizonqa.manualSession`

Select a public static `@ManualSession.Setup` method by `namespace:Holder.method` in an integrated client. For example, pass `--mcJvmArgs=-Dhorizonqa.manualSession=mymod:WorkshopLab.prepare` to the client task. The selector starts a manually controlled laboratory without an automated verdict or execution timeout. It takes precedence over automatic client execution. A dedicated server reports the invalid client-only property and exits with infrastructure code 2. See [manual laboratories](../guide/client-tests.md#manual-laboratories) for setup, ownership and cleanup.

## `horizonqa.mode`

| Property         | Values                         | Default       |
|------------------|--------------------------------|---------------|
| `horizonqa.mode` | `off` / `interactive` / `ci`   | `interactive` |

Controls Horizon-QA runtime behavior.

`interactive`
:   Enables `/horizonqa` commands, discovery, and client-side test visuals for local authoring. This is the default when the property is unset.

`ci`
:   Automation preset: non-interactive server behavior, automatic selected-test execution, report writing, and server exit. Defaults to the void test world.

`off`
:   Loads the mod while leaving commands, discovery, runner behavior, and test visuals inert.

Modes are presets. Runtime behavior is resolved from the mode defaults plus the override properties below, so you do not need a new mode for every combination of world, autorun, shutdown, and placement policy.

Examples:

```text
./gradlew runServer --mcJvmArgs="-Dhorizonqa.mode=interactive"
./gradlew runServer --mcJvmArgs="-Dhorizonqa.mode=ci"
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false --mcJvmArgs=-Dhorizonqa.world=normal --mcJvmArgs=-Dhorizonqa.gridOrigin=0,128,0
./gradlew runServer --mcJvmArgs="-Dhorizonqa.mode=off"
```

## Runtime behavior overrides

| Property               | Values             | Default                                                   |
|------------------------|--------------------|-----------------------------------------------------------|
| `horizonqa.world`      | `void` / `normal`  | `void` on a dedicated CI server, otherwise `normal`        |
| `horizonqa.autoRun`    | `true` / `false`   | `true` in `ci`, otherwise `false`                         |
| `horizonqa.stopServer` | `true` / `false`   | `true` in `ci` when autorun is enabled, otherwise `false` |
| `horizonqa.turbo`      | integer `1`–`100`  | `1`                                                       |
| `horizonqa.gridOrigin` | `x,y,z`            | `0,64,0`                                                  |

`horizonqa.world`
:   `void` forces Horizon-QA's dedicated void world type for dimension 0. `normal` leaves the server's configured or existing world type alone.

`horizonqa.autoRun`
:   Runs the selected tests automatically after server startup. When this is `false`, `/horizonqa run`, `/horizonqa runall`, and `/horizonqa runfailed` still start Reported Runs in `ci` mode. If enabled in interactive mode, startup uses the Reported Run lifecycle; interactive launch, relaunch, and clear commands are rejected until it finishes.

`horizonqa.stopServer`
:   Requests process exit after a Reported Run finishes. When `false`, the server remains up after the result is written.

`horizonqa.turbo`
:   Runs up to this many server ticks for each normal 20 TPS accumulator slot while a Reported Run is active in `ci` mode. `1` leaves the normal tick rate unchanged. Turbo stops when the run finishes; interactive test sessions and server time outside that window keep the normal cadence. Tick-scheduled player/world autosaves and vanilla's `Can't keep up!` warning are suppressed only while turbo is active.

    Every tick body still runs in order. Code that mixes ticks with wall-clock time can therefore behave differently under turbo, and a configured multiplier can still be limited by the CPU cost of a tick.

`horizonqa.gridOrigin`
:   Sets the absolute world coordinate where the test grid starts. Use `x,y,z`; `y` must be between `0` and `255`, and the full template height must still fit below the build limit. This affects both automatic and manual test placement.

Useful combinations:

```text
# CI reports, normal terrain, exit when done
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.world=normal

# CI-style autorun, normal terrain, keep the server available afterward
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.world=normal --mcJvmArgs=-Dhorizonqa.stopServer=false

# Manual Reported Runs at Y=128 in the configured world
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false --mcJvmArgs=-Dhorizonqa.world=normal --mcJvmArgs=-Dhorizonqa.gridOrigin=0,128,0

# Manual Reported Runs with CI overrides
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"

# Ten times the normal tick target during the Reported Run
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.turbo=10 --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
```

## `horizonqa.tests`

| Property          | Values                    | Default         |
|-------------------|---------------------------|-----------------|
| `horizonqa.tests` | comma-separated selectors | all valid tests |

Limits automatic execution to selected tests. The grammar below applies to the default `prefix` mode.
Manual reported batches use the command arguments and ignore the automatic selection and preview properties.

Selector grammar:

```text
selectors := selector ("," selector)*
selector  := unqualified-selector | test-id-prefix
unqualified-selector := token-without-colon
test-id-prefix := namespace ":" class-or-method-prefix
```

Rules:

- unset or empty selects all valid tests,
- an unqualified selector matches either a namespace or a holder's simple or fully qualified class name,
- a test-ID prefix contains `:` and matches every valid test ID that starts with the selector,
- a full ID also selects longer IDs that start with it,
- tokens are trimmed around commas,
- empty tokens such as `a,,b` are invalid,
- `*` is not supported,
- test-ID prefixes must contain exactly one `:`.

Examples:

```text
-Dhorizonqa.tests=horizonqaexamples
-Dhorizonqa.tests=BasicTests
-Dhorizonqa.tests=horizonqaexamples:BasicTests
-Dhorizonqa.tests=horizonqaexamples:BasicTests.simple
-Dhorizonqa.tests=horizonqaexamples:BasicTests.simplePass
-Dhorizonqa.tests=horizonqaexamples,othermod:SmokeTests.boots
```

For automatic execution, invalid selector syntax is a fatal CI configuration issue and exits `2`. In prefix mode, selectors that match no valid tests produce CI infrastructure issues. Other matched tests still run.

## `horizonqa.selectionMode`

| Property | Values | Default |
|---|---|---|
| `horizonqa.selectionMode` | `prefix` / `exact` | `prefix` |

Use `exact` with a comma-separated list of full, case-sensitive test IDs, including any `[row]` suffix.
Whitespace around each ID is trimmed. Empty selections, repeated IDs, ambiguous registrations and unresolved
IDs reject the entire request with code `2`. The console, JUnit suite property `horizonqa.selectionMode` and
status JSON field `configuration.selectionMode` record the automatic policy. Command-driven reported batches
record `manual` in all three outputs, even if a previous automatic run used `exact`. The value `manual` is
report metadata only. The JVM property accepts `prefix` and `exact`. An unsupported value produces a
configuration error with the rejected input and records `invalid` as the selection mode.

## `horizonqa.preview`

| Property | Values | Default |
|---|---|---|
| `horizonqa.preview` | `true` / `false` | `false` |

With automatic startup enabled, `true` lists the runtime catalog or previews the current selectors. The usual
`stopServer` policy applies. The console prints text and `horizonqa-preview.json` goes to `horizonqa.reportDir`
or the game working directory. Preview leaves the JUnit and status reports untouched, including on startup
and shutdown failures. If Java cannot parse a path in `horizonqa.reportDir`, `horizonqa.reportFile` or
`horizonqa.statusFile` on the current platform, preview names the first offending property and fails with code `2`.
Preview also fails with code `2` if its destination is a directory, aliases an execution report, or uses one
report file as a directory for another. Check the process exit code and the console before using an existing
preview file, since a path or write error can prevent a new preview from being published.
See [the runnable examples](../guide/ci.md#preview-a-selection).

| Preview schema 1 field | Meaning |
|---|---|
| `schemaVersion`, `runtime`, `provisional` | Version `1`, the requested test runtime (`server` or `client`), and `false` for a live runtime. A dedicated server asked for a client preview reports `client` with `CLIENT_UNAVAILABLE` and no IDs. Any offline catalog must be marked `provisional: true`. |
| `selectionMode`, `selectedIds` | Matching policy and selected IDs in discovery order, including known skips. |
| `tests` | Selected cases with `id`, fully qualified `holder`, resolved `template`, `timeoutTicks`, `required`, `requiredMods`, `clientOnly`, `availability` (`available` or `skipped`), `unresolvedCaseFamily` and a `reason` for skips. |
| `unavailable` | Matching entries excluded from selection, with the same metadata, `availability: "unavailable"` and a reason. Includes client-only holders on the server and unresolved groups requested in exact mode. |
| `discoveryIssues` | Catalog diagnostics with `id`, `kind` and `message`, including invalid definitions, duplicate IDs and invalid hooks. Unrelated diagnostics do not fail a valid selection. |
| `issues`, `exitCode` | Selection and configuration issues, and code `0` for a valid preview or `2` for an infrastructure error. A file write failure also returns `2`. |

## `horizonqa.allowNoTests`

| Property                 | Values           | Default |
|--------------------------|------------------|---------|
| `horizonqa.allowNoTests` | `true` / `false` | `false` |

Allows an automatic CI run with no selected valid tests to pass. This has no effect on manual reported batches, which select tests from the command arguments. For automatic execution, this only applies when the empty selection is otherwise clean; selector/configuration infrastructure issues still fail CI.

```text
-Dhorizonqa.allowNoTests=true
```

## `horizonqa.allowLegacyNumericItemIds`

| Property                               | Values           | Default |
|----------------------------------------|------------------|---------|
| `horizonqa.allowLegacyNumericItemIds` | `true` / `false` | `false` |

Temporarily allows interactive `/horizonqa load` to interpret numeric ItemStack IDs in a version 1 template using the current item registry. Parsing is strict: only lowercase `true` and `false` are accepted.

This property is a migration tool, not a compatibility mode. It affects only interactive `/horizonqa load`; automatic CI, reported batches, and interactive test execution continue to reject legacy numeric ItemStack IDs even when it is `true`.

Run it only in the original environment whose numeric registry produced the template, then use `/horizonqa export` to create a portable version 2 template and remove the property:

```text
./gradlew runServer --mcJvmArgs="-Dhorizonqa.allowLegacyNumericItemIds=true"
```

## `horizonqa.events`

| Property           | Values       | Default |
|--------------------|--------------|---------|
| `horizonqa.events` | `on` / `off` | `on`    |

Controls the event recorder behind `EventLog`.

`on`
:   Records typed events. Each JUnit `<testcase>` may include the event log under `<system-out>`.

`off`
:   Disables recording. Emit sites use suppliers that are never invoked, so payload allocation work is skipped.

```text
-Dhorizonqa.events=off
```

Disable event recording only for performance investigations; it is the primary CI failure diagnostic.

## Report paths

Default outputs:

```text
TEST-horizonqa.xml
horizonqa-result.json
```

| Property               | Meaning                                                   |
|------------------------|-----------------------------------------------------------|
| `horizonqa.reportFile` | Exact JUnit XML output path                               |
| `horizonqa.reportDir`  | Directory containing `TEST-horizonqa.xml`                 |
| `horizonqa.launchId`   | Supervisor-supplied ID identifying both reports from one launch |
| `horizonqa.statusFile` | Exact status JSON output path                             |

`horizonqa.reportFile` wins over `horizonqa.reportDir` for the JUnit XML path. When `horizonqa.reportDir` is set and `horizonqa.statusFile` is not set, status JSON defaults to `horizonqa-result.json` in that same directory.

Relative paths resolve from the Minecraft server process working directory. In GTNH Gradle projects this is normally `run/server`, not the repository root. Prefer an absolute path for CI artifacts.

Recommended CI and manual-report forms:

```text
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
```

## Status JSON

The status JSON is a machine-readable summary. Schema version `5` contains:

| Top-level field | Meaning                                                                        |
|-----------------|--------------------------------------------------------------------------------|
| `schemaVersion` | Integer schema version, currently `5`                                          |
| `launchId`      | Present when a launcher supplied `horizonqa.launchId` |
| `status`        | `passed`, `failed`, or `error`                                                 |
| `exitCode`      | Process exit code Horizon-QA requests                                          |
| `configuration` | Effective property values and defaults                                         |
| `counts`        | Aggregate selected, passed, failed, timeout, skipped, optional, issue, and JUnit counts |
| `reports`       | JUnit and status JSON report paths                               |
| `wallTimeSeconds`, `timing` | Observed suite wall duration and measurement state, independent of summed test durations |
| `issues`        | Infrastructure/configuration/selection/reporting issues                        |
| `tests`         | Per-test status, optional report output, and optional failure details           |

Issue entries contain `id`, `kind`, `source`, `name`, `message`, `fatalInCi`, and optional `details` / `stackTrace`.
Test entries contain `id`, `classname`, `name`, `status`, `required`, `ticks`, `timeSeconds`, optional `parameters`
for a parameterized case, optional `output` for parameter, warning, and event-log lines, optional
`blockedByIssueId`, optional `failure`, or `skipReason` / `skipType` when `status` is `skipped`. The `output` field
is omitted when empty. Inventory count mismatches and machine timeouts can include
[`failure.diagnostic`](../guide/ci.md#failure-diagnostics) with the facts observed at the assertion.

Each test also contains `wallTimeSeconds`, `timing` with total/execution/cleanup intervals, and structured `steps`. Existing `timeSeconds` remains simulated time (`ticks / 20`). Measured wall time is independent of acceleration. An unavailable interval is `null` with state `unavailable`, and an interrupted measurement is marked `partial`. See [wall-time reports](../guide/ci.md#wall-time-measurement-and-progress) for step fields, measurement boundaries and progress output. JUnit `time` now uses measured wall time.

## Exit codes

| Code | Status   | Meaning                                                                                                                |
|------|----------|------------------------------------------------------------------------------------------------------------------------|
| `0`  | `passed` | No required test failures and no infrastructure errors                                                                 |
| `1`  | `failed` | At least one required test failed or timed out                                                                         |
| `2`  | `error`  | Infrastructure, configuration, discovery-selection, template, cleanup, execution-abort, report-path, reporting, or incomplete-run error |

Optional failures and intentional skips do not change the process exit code by themselves. They are counted in status JSON and represented as skipped in JUnit XML.

!!! warning "Use lowercase property values"

    CI property parsing is strict. Use `ci`, `interactive`, `void`, `normal`, `true`, `false`, `on`, and `off` exactly as documented.
