---
title: JVM properties
description: Configure Minecraft runtime modes, test selection, client automation, previews, reporting and event recording.
---

# JVM properties

HQA reads Java system properties in the **Minecraft JVM**. Pass a separate `--mcJvmArgs` for each value on the RFG `runServer` or `runClient` task. A bare `-D` configures Gradle. Use the lowercase values shown below.

```sh
./gradlew runServer \
  --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.tests=mymod \
  --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa"
```

## `horizonqa.mode`

Choose a preset. Individual [runtime overrides](#runtime-behavior-overrides) take precedence over its defaults.

`interactive` (default)
:   Enables `/horizonqa` commands, discovery, and client-side test visuals for local authoring.

`ci`
:   Runs selected tests automatically, writes reports and stops the server. A dedicated server uses the void test world by default.

`off`
:   Loads the mod while leaving commands, discovery, runner behavior, and test visuals inert.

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
:   Runs the selected tests automatically after server startup. When this is `false`, `/horizonqa run`, `/horizonqa runall`, and `/horizonqa runfailed` still start Reported Runs in `ci` mode. If enabled in interactive mode, startup uses the Reported Run lifecycle. Interactive launch, relaunch, and clear commands are rejected until it finishes.

`horizonqa.stopServer`
:   Requests process exit after a Reported Run finishes. When `false`, the server remains up after the result is written.

`horizonqa.turbo`
:   Runs up to this many server ticks for each normal 20 TPS accumulator slot while a Reported Run is active in `ci` mode. `1` leaves the normal tick rate unchanged. Turbo stops when the run finishes. Interactive test sessions and server time outside that window keep the normal cadence. Tick-scheduled player/world autosaves and vanilla's `Can't keep up!` warning are suppressed only while turbo is active.

    Every tick body still runs in order. Code that mixes ticks with wall-clock time can therefore behave differently under turbo, and a configured multiplier can still be limited by the CPU cost of a tick.

`horizonqa.gridOrigin`
:   Sets the absolute world coordinate where the test grid starts. Use `x,y,z`. The value of `y` must be between `0` and `255`, and the full template height must still fit below the build limit. This affects both automatic and manual test placement.

See [running a reported batch manually](../getting-started/enable-and-run.md#start-reported-batches-manually) and [automating a selection](../guide/ci.md).

## `horizonqa.tests`

Pass comma-separated selectors for automatic execution. In the default `prefix` mode, an unset or empty property selects all valid tests. The grammar below describes prefix matching.
Manual reported batches use the command arguments and ignore the automatic selection and preview properties.

```text
selectors := selector ("," selector)*
selector  := unqualified-selector | test-id-prefix
unqualified-selector := token-without-colon
test-id-prefix := namespace ":" class-or-method-prefix
```

- An unqualified selector matches a namespace or the simple or fully qualified name of a holder class.
- A selector with one `:` matches every test ID that starts with that prefix. Even a full ID can select longer IDs.
- HQA trims whitespace around tokens and rejects empty tokens such as `a,,b`, multiple colons and wildcards.

These examples show individual values for the property.

```text
-Dhorizonqa.tests=horizonqaexamples
-Dhorizonqa.tests=BasicTests
-Dhorizonqa.tests=horizonqaexamples:BasicTests
-Dhorizonqa.tests=horizonqaexamples:BasicTests.simple
-Dhorizonqa.tests=horizonqaexamples:BasicTests.simplePass
-Dhorizonqa.tests=horizonqaexamples,othermod:SmokeTests.boots
```

For automatic execution, invalid selector syntax is a fatal CI configuration issue and exits `2`. In prefix mode, selectors that match no valid tests produce CI infrastructure issues. Other matched tests still run. Overlapping prefixes select a case only once.

## `horizonqa.selectionMode`

Use `prefix` (default) for [prefix matching](#horizonqatests). Use `exact` with a comma-separated list of full, case-sensitive test IDs, including any `[row]` suffix.
Whitespace around each ID is trimmed. Empty selections, repeated IDs, ambiguous registrations and unresolved
IDs reject the entire request with code `2`. The console, JUnit suite property `horizonqa.selectionMode` and
status JSON field `configuration.selectionMode` record the automatic policy. Command-driven reported batches
record `manual` in all three outputs, even if a previous automatic run used `exact`. The value `manual` is
report metadata only. The JVM property accepts `prefix` and `exact`. An unsupported value produces a
configuration error with the rejected input and records `invalid` as the selection mode.

## `horizonqa.preview`

Defaults to `false`. With automatic startup enabled, `true` lists the runtime catalog or previews the current selectors. The usual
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
| `launchId` | Present on supervised previews. Identifies the launch that produced the catalog. |
| `selectionMode`, `selectedIds` | Matching policy and selected IDs in discovery order, including known skips. |
| `tests` | Selected cases with `id`, fully qualified `holder`, resolved `template`, `timeoutTicks`, `required`, `requiredMods`, `clientOnly`, `availability` (`available` or `skipped`), `unresolvedCaseFamily` and a `reason` for skips. |
| `unavailable` | Matching entries excluded from selection, with the same metadata, `availability: "unavailable"` and a reason. Includes client-only holders on the server and unresolved groups requested in exact mode. |
| `discoveryIssues` | Catalog diagnostics with `id`, `kind` and `message`, including invalid definitions, duplicate IDs and invalid hooks. Unrelated diagnostics do not fail a valid selection. |
| `issues`, `exitCode` | Selection and configuration issues, and code `0` for a valid preview or `2` for an infrastructure error. A file write failure also returns `2`. |

After successful selection, a supervised execution with a launch ID and report directory also saves `horizonqa-catalog.json`. This optional snapshot uses the catalog fields above for the full runtime, with `selectionMode: "prefix"` and `provisional: true`. It reuses discovery without invoking providers again. It contains no `issues` or `exitCode` and cannot establish a test verdict. An unavailable snapshot does not fail execution. See [offline catalog lookup](../guide/client-tools.md#use-the-hqa-command).

## `horizonqa.allowNoTests`

Defaults to `false`. Set `true` to let an automatic CI run pass when it selects no valid tests. Selector and configuration errors still fail CI. Manual reported batches use the command arguments and ignore this setting.

```text
-Dhorizonqa.allowNoTests=true
```

## `horizonqa.allowLegacyNumericItemIds`

Defaults to `false`. Use lowercase `true` to let interactive `/horizonqa load` read numeric ItemStack IDs in version 1 templates. Automatic CI, reported batches and interactive test execution still reject these IDs.

!!! warning "Use the original item registry"

    The current registry determines which item each numeric ID maps to. Run this command in the environment that created the template. Use `/horizonqa export` to save a portable version 2 template, then remove the property.

```text
./gradlew runServer --mcJvmArgs="-Dhorizonqa.allowLegacyNumericItemIds=true"
```

## `horizonqa.events`

Controls the event recorder behind `EventLog`.

`on` (default)
:   Records typed events. Each JUnit `<testcase>` may include the event log under `<system-out>`.

`off`
:   Disables recording. Emit sites use suppliers that are never invoked, so payload allocation work is skipped.

```text
-Dhorizonqa.events=off
```

Keep event recording enabled for CI failure diagnostics. Disable it only for performance investigations.

## Report paths

By default HQA writes `TEST-horizonqa.xml` and `horizonqa-result.json` in the game working directory.

| Property               | Meaning                                                   |
|------------------------|-----------------------------------------------------------|
| `horizonqa.reportFile` | Exact JUnit XML output path                               |
| `horizonqa.reportDir`  | Directory containing `TEST-horizonqa.xml`                 |
| `horizonqa.launchId`   | Optional ID shared by both reports. The supervisor supplies it automatically. All [manual batches](../guide/repeating-tests.md#verify-each-command) on the same JVM share this ID. |
| `horizonqa.statusFile` | Exact status JSON output path                             |

`horizonqa.reportFile` wins over `horizonqa.reportDir` for the JUnit XML path. When `horizonqa.reportDir` is set and `horizonqa.statusFile` is not set, status JSON defaults to `horizonqa-result.json` in that same directory.

Relative paths resolve from the Minecraft server process working directory. In GTNH Gradle projects this is normally `run/server`, not the repository root. Prefer an absolute path for CI artifacts.

## Status JSON

See the [schema 5 field reference](reports.md#status-json-schema) for run status, counts, case outcomes, issues, optional diagnostic data and timing.

## Exit codes

See [exit codes](reports.md#exit-codes) and [case outcomes](reports.md#case-outcomes) for the distinction between required failures, optional failures, intentional skips and infrastructure errors.

## `horizonqa.client`

Set `-Dhorizonqa.client=true` on a physical client JVM to enable automatic client scenarios.
Use `horizonqa.mode=ci`. The client defaults to the required normal world, auto-run, shutdown and global turbo `1`.
Dedicated servers filter client-only holders before loading. Integrated clients also execute common holders under their original IDs.
See [Client tests](../guide/client-tests.md) for bootstrap, isolation and runtime prerequisites.

## `horizonqa.client.sound`

For manual laboratories, see the separate [lab audio profile](../guide/manual-labs.md#audio-and-gameplay-settings).

Automatic client sessions enabled by `-Dhorizonqa.client=true` silence all sound categories by default. Set `-Dhorizonqa.client.sound=true` to use the configured sound levels as the run default. A scenario can override this with `sound(true)` or `sound(false)`, and teardown restores the run default. The override applies to effective playback levels, including startup, and does not change saved user options or normal interactive gameplay. Pass each property through a separate `--mcJvmArgs` when invoking `runClient`. See [automatic session behavior](../guide/client-tests.md#automated-session-behavior) for isolated options and physical input handling.

## `horizonqa.manualSession`

Select a public static `@ManualSession.Setup` method by `namespace:Holder.method` in an integrated client. For example, pass `--mcJvmArgs=-Dhorizonqa.manualSession=mymod:WorkshopLab.prepare` to the client task. The selector starts a manually controlled laboratory without an automated verdict or execution timeout. It takes precedence over automatic client execution. A dedicated server reports the invalid client-only property and exits with infrastructure code 2. See [manual laboratories](../guide/manual-labs.md) for setup, ownership and cleanup.
