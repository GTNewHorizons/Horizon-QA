---
title: CI and JUnit reports
description: Headless CI mode, JUnit XML, status JSON, selectors, exit codes, and GitHub Actions wiring.
---

# CI and JUnit reports

Horizon-QA CI runs are normal dedicated-server runs with the Horizon-QA mode set on the **Minecraft server JVM**:

```text
./gradlew runServer --mcJvmArgs="-Dhorizonqa.mode=ci"
```

`--mcJvmArgs` is provided by RetroFuturaGradle (RFG). Repeat the option for each JVM argument; RFG does not split a quoted value on spaces. Do not pass `-Dhorizonqa.mode=ci` directly to Gradle; that sets the property on the Gradle daemon, where the Minecraft server cannot read it.

In `horizonqa.mode=ci`, Horizon-QA discovers tests, runs the selected batch automatically after the server is ready, writes reports, and exits the process with a deterministic status code. Local authoring should use `horizonqa.mode=interactive` or omit the mode property, because interactive is the default.

```mermaid
flowchart LR
    accTitle: CI process boundary and outputs
    accDescr: The runServer command forwards Minecraft JVM arguments to the server, which runs a Reported Run and produces three outputs.
    Gradle["runServer with --mcJvmArgs"] --> JVM["Minecraft server JVM"]
    JVM --> Batch["Horizon-QA Reported Run"]
    Batch --> XML["TEST-horizonqa.xml"]
    Batch --> JSON["horizonqa-result.json"]
    Batch --> Exit["Process exit 0, 1, or 2"]
```

Use `horizonqa.mode=ci -Dhorizonqa.autoRun=false` when you want report files from a manually-started non-interactive batch without CI lifetime management:

```text
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
```

Manual Reported Runs use the same report formats as automatic CI and default to the same void world policy. Then run
`/horizonqa run <testId>`, `/horizonqa runall [selector]`, or `/horizonqa runfailed`. The run writes JUnit XML and status
JSON when it finishes, but the server does not auto-run tests at startup and does not exit afterward. `horizonqa.tests`
and `horizonqa.allowNoTests` only affect automatic execution; for manual runs, use the command arguments to choose tests.

Modes are presets. Override specific behavior when the workflow needs it:

```text
# Use the configured or existing world instead of Horizon-QA's void world
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.world=normal

# Run automatically but keep the server up afterward
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.stopServer=false

# Place the test grid at Y=128
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false --mcJvmArgs=-Dhorizonqa.world=normal --mcJvmArgs=-Dhorizonqa.gridOrigin=0,128,0

# Manual reported batches with CI overrides
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"

# Bounded tick acceleration during the reported batch
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.turbo=10 --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
```

`horizonqa.turbo` accepts `1` through `100` and defaults to `1`. A value above `1` runs that many complete server tick bodies per normal tick slot only while a reported batch is active under CI server behavior. It suppresses tick-scheduled autosaves and `Can't keep up!` warnings during that window. It does not accelerate interactive test sessions or leave the server accelerated after the batch.

## Report files

For isolated dedicated-server runs with automatic cleanup and retention, use the [portable test supervisor](client-tools.md#isolated-dedicated-server-runs):

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runServerTests \
    --project-root "$PWD" --server-task :runServer \
    --tests mymod:MachineTests --accept-eula
```

It uses the same storage policy as client tests, including `--keep-runtime-files`, `--retained-runs` and repository defaults. Ordinary direct `runServer` commands below retain their caller-managed working directory.

By default reports are written in the server process working directory:

```text
TEST-horizonqa.xml
horizonqa-result.json
```

For CI, send them to a predictable artifact directory:

```text
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci --mcJvmArgs=-Dhorizonqa.autoRun=false --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
```

Report path flags:

| Property               | Meaning                                                                            |
|------------------------|------------------------------------------------------------------------------------|
| `horizonqa.reportDir`  | Directory containing `TEST-horizonqa.xml` and, by default, `horizonqa-result.json` |
| `horizonqa.reportFile` | Exact JUnit XML output path; takes precedence over `horizonqa.reportDir`           |
| `horizonqa.statusFile` | Exact status JSON output path                                                      |

Relative paths resolve from the Minecraft server process working directory, which GTNH projects normally set to `run/server` rather than the repository root. Use an absolute path in CI when later steps expect artifacts under the workspace. When `horizonqa.reportDir` is set and `horizonqa.statusFile` is not set, the status JSON is written to `horizonqa-result.json` in that same directory.

## JUnit XML

`TEST-horizonqa.xml` uses a standard JUnit-style `<testsuite>`:

```xml
<testsuite name="horizonqa" tests="…" failures="…" errors="…" skipped="…" …>
  <testcase name="methodName" classname="namespace:ClassName" time="…">
    <!-- failure, error, skipped, and system-out elements as appropriate -->
  </testcase>
</testsuite>
```

| Field        | Meaning                                |
|--------------|----------------------------------------|
| `classname`  | Test ID prefix, for example `mymod:AssemblerTests` |
| `name`       | Method name, with `[caseName]` for a parameterized case |
| `time`       | Measured monotonic wall duration in seconds, including cleanup for a test |

Required assertion failures and timeouts are emitted as `<failure>`. Infrastructure problems known before JUnit writing, such as cleanup, template, configuration, selection, and report-path failures, are emitted as `<error>`. Optional failures and intentional skips are emitted as `<skipped>` so JUnit publishers can show them without failing the suite aggregate. Intentional skips put their reason in the element's `message` attribute.

Horizon-QA writes the console and JUnit reports before publishing the final status JSON. If JUnit cannot be written, the JSON records the reporting error and exit code 2. If the final JSON cannot be written, HQA records that error in the surviving JUnit report and requests exit code 2.

JUnit uses actual elapsed time rather than `ticks / 20`. Its suite time is measured independently and is not the sum of test durations. Unavailable measurements use `time="0.000"` with an explicit `wallTimeState=unavailable` marker. This placeholder does not mean an observed zero-duration test. Partial measurements retain their state in report metadata.

Parameterized cases include a `parameters=[…]` line in `<system-out>`. When event recording is enabled, each
`<testcase>` may also include ordered `[t=NNN] [category] summary` lines there. The server console prints a compact
failure tail.

Disable event recording only for performance investigations:

```text
-Dhorizonqa.events=off
```

## Status JSON schema

`horizonqa-result.json` is the automation surface. Schema version `5` has this top-level shape:

```json
{
  "schemaVersion": 5,
  "status": "passed",
  "exitCode": 0,
  "wallTimeSeconds": 12.5,
  "timing": { "wallTimeSeconds": 12.5, "state": "complete" },
  "configuration": {
    "mode": "ci",
    "rawMode": "ci",
    "world": "void",
    "rawWorld": null,
    "autoRun": true,
    "rawAutoRun": null,
    "stopServer": true,
    "rawStopServer": null,
    "turbo": 1,
    "rawTurbo": null,
    "gridOrigin": "0,64,0",
    "rawGridOrigin": null,
    "tests": null,
    "selectionMode": "prefix",
    "selectsAllTests": true,
    "allowNoTests": false,
    "eventsEnabled": true,
    "reportFile": null,
    "reportDir": "/workspace/project/build/horizonqa",
    "statusFile": null
  },
  "counts": {
    "selectedTests": 1,
    "passed": 1,
    "failed": 0,
    "timedOut": 0,
    "skipped": 0,
    "incomplete": 0,
    "requiredFailures": 0,
    "optionalFailures": 0,
    "issues": 0,
    "diagnosticErrors": 0,
    "junitFailures": 0,
    "junitErrors": 0,
    "junitSkipped": 0
  },
  "reports": {
    "junit": "/workspace/project/build/horizonqa/TEST-horizonqa.xml",
    "status": "/workspace/project/build/horizonqa/horizonqa-result.json"
  },
  "issues": [],
  "tests": []
}
```

Each `issues[]` entry contains `id`, `kind`, `source`, `name`, `message`, `fatalInCi`, and optional `details` /
`stackTrace`. Each `tests[]` entry contains `id`, `classname`, `name`, `status`, `required`, `ticks`, `timeSeconds`,
optional `parameters` for a parameterized case, optional `output` lines, optional `blockedByIssueId`, optional
`failure` details, or `skipReason` / `skipType` for an intentional skip.

Per-test `timeSeconds` means simulated seconds (`ticks / 20`). Use `wallTimeSeconds` for occupied real time. The per-test `output` array contains the same parameter, warning, and ordered event
lines used for JUnit `<system-out>`; the field is omitted when there is no output. Schema version `2` added the
`skipped` count, the per-test `skipped` status, and `skipReason` / `skipType`.

### Failure diagnostics

Schema 5 reports may include `tests[].failure.diagnostic` alongside `message`, `type` and `stackTrace`. Check for the object before reading its `code`. Earlier schema 5 reports and failures without structured facts omit it. Successful cases have no `failure`. The diagnostic does not change the case status, JUnit outcome or exit code.

Run `-Dhorizonqa.tests=horizonqaexamples:FailureDiagnosticTests` to check the captured facts and distinguish final-tick completion from power loss. The suite also produces the four intentional optional failures shown below. In a Gradle launch, pass each property through its own `--mcJvmArgs`.

#### Exact inventory counts

`ITEM_COUNT_MISMATCH` reports the numeric `expected` and `actual` totals across all slots, the item registry name in `item` when registered, and the item damage value in `metadata`. Matching includes NBT. The label overload preserves the supplied string in `target`.

```json title="countByLabel"
{
  "code": "ITEM_COUNT_MISMATCH",
  "position": { "x": 1, "y": 0, "z": 2 },
  "target": "output_bus",
  "item": "minecraft:iron_ingot",
  "metadata": 0,
  "expected": 4,
  "actual": 0,
  "stepIndex": 1,
  "recentEvents": [
    { "type": "StructurePlaced", "tick": 0 },
    { "type": "TestStarted", "tick": 0 },
    { "type": "SequenceStepStarted", "tick": 1 }
  ]
}
```

Coordinates and `TestPos` identify the inventory by `position` alone. This example and the two machine samples use `-Dhorizonqa.events=off`.

```json title="countByPosition"
{
  "code": "ITEM_COUNT_MISMATCH",
  "position": { "x": 1, "y": 0, "z": 2 },
  "item": "minecraft:dye",
  "metadata": 4,
  "expected": 2,
  "actual": 0
}
```

#### Machine deadlines

`elapsedTicks` counts simulated ticks spent in the helper call. These helper assertions produce `failed` cases. The separate test-wide deadline produces `timedOut`. When `runRecipe` observes no startup, there is no active recipe to measure.

```json title="neverStarted"
{
  "code": "MACHINE_NEVER_STARTED",
  "position": { "x": 1, "y": 0, "z": 0 },
  "started": false,
  "elapsedTicks": 10
}
```

When `runRecipe` or `runUntilMachineIdle` reaches its deadline with the controller still active, `progressTicks` and `durationTicks` describe the current recipe. If a second recipe starts immediately, `runRecipe` keeps the original deadline and reports progress for that second recipe. A measured zero is preserved. Unknown observations are omitted.

With a zero-tick budget, `runRecipe` reports the controller state observed on entry and sets `elapsedTicks` to `0`. Finishing on the last allowed tick succeeds. If the recipe aborts or the controller is lost or replaced, `runRecipe` reports the specific failure without a timeout diagnostic.

```json title="stillRunning"
{
  "code": "MACHINE_STILL_RUNNING",
  "position": { "x": 1, "y": 0, "z": 0 },
  "started": true,
  "elapsedTicks": 10,
  "progressTicks": 9,
  "durationTicks": 450
}
```

#### Position, steps and recent events

- `position` uses test-local coordinates after rotation for the inventory or controller.
- When a sequence step causes the reported failure or timeout, `stepIndex` matches the one-based `index` in the same case's `steps` array. Use that entry for its label, phase, attempts and source. A retrying wait reports its last assertion. Cleanup diagnostics omit `stepIndex` even if an earlier step failed.
- When a cleanup error takes precedence, only that error can supply the diagnostic. The original execution failure remains in `stackTrace`.
- `recentEvents` contains up to **eight** recent events in emission order. The snapshot is taken when the assertion fails, even during cleanup. Each entry has the event record's simple name in `type` and its [logical tick](../reference/events.md#line-format-and-clock) in `tick`. The array is omitted when empty or recording is off. The full recorded trace remains in `output` and JUnit `<system-out>`.

## Wall-time measurement and progress

Timing is automatic for every test and declared sequence step, including `thenIdle`, unlabeled steps, queued client work, rendered captures and repeated assertions. Timing starts when a step becomes active, not while Java builds the scenario. An asynchronous step includes time waiting for its target thread and completion. A retrying wait has one interval covering all attempts. Diagnostic event recording can be disabled without disabling these measurements.

Each case includes `timing.total`, `timing.execution` and `timing.cleanup`. Each interval has `wallTimeSeconds` and a `state`: `unavailable`, `running`, `complete` or `partial`. An unavailable interval has a JSON `null` duration. Execution begins as the instance starts, before invoking the test method. Cleanup includes both asynchronous and synchronous teardown. The total spans both intervals. Client startup and fixture placement have no separate timing fields. The suite interval covers reported run preparation and hooks through completion, excluding report file writing.

`tests[].steps[]` includes `index`, `label`, `kind`, `phase`, `status`, `attempts`, `simulationTicks`, `requestedMultiplier`, `operation`, `executionSide`, `source`, `wallTimeSeconds` and `timing`. Steps not reached remain `PENDING` and unmeasured. An active step interrupted by test termination is `INTERRUPTED` with a partial interval. A callback that completes with failure is `FAILED` with an ended measurement, not a successful outcome. Running observations remain explicitly `RUNNING`.

The fluent client wrappers supply operation and execution-side metadata automatically, for example `CLICK`/`CLIENT`, `CAPTURE`/`CLIENT` and `SERVER_WAIT`/`SERVER`. Custom scenario callbacks use `ASYNC_ACTION` or `ASYNC_WAIT` with `SERVER`: this is where the callback starts, regardless of which thread completes the returned stage. Generic sequence steps without an operation label use `GENERAL`. Metadata never comes from parsing labels. Requested multiplier describes the step's request, not a measured speed ratio or an assertion that every tick ran at that rate.

Timing data is included in the status JSON at suite, test and step level. These measurements describe occupied wall time, not CPU time. Overlapping tests and nested intervals must not be added together to estimate suite duration. Simulation ticks and elapsed time stay separate even during acceleration.

While a reported run is active, the console prints progress at most once every two seconds: completed position, total tests, a current test, active or pending step, and elapsed time. Concurrent server tests also show the active count. The client displays the same safely published text in its window title and restores the previous title when the run ends. The title updates on the client thread and does not change screenshots or GUI contents. A frozen process cannot refresh this status. Graceful aborts report partial work, while a forced process termination cannot promise a final report.

Status values are:

| JSON `status` | Exit code | Meaning                                                                                                      |
|---------------|-----------|--------------------------------------------------------------------------------------------------------------|
| `passed`      | `0`       | No required failures and no infrastructure errors                                                            |
| `failed`      | `1`       | At least one required test failed or timed out                                                               |
| `error`       | `2`       | Infrastructure, configuration, selection, template, cleanup, reporting, report-path, or incomplete-run error |

## Selectors

Use `horizonqa.tests` to limit automatic execution. The default `horizonqa.selectionMode=prefix` accepts all of these forms.

```text
-Dhorizonqa.tests=mymod
-Dhorizonqa.tests=AssemblerTests
-Dhorizonqa.tests=mymod:AssemblerTests
-Dhorizonqa.tests=mymod:AssemblerTests.processes
-Dhorizonqa.tests=mymod:AssemblerTests.processesOneRecipe
-Dhorizonqa.tests=mymod,compatmod:BridgeTests.basic
```

Selector grammar:

```text
selectors := selector ("," selector)*
selector  := unqualified-selector | test-id-prefix
unqualified-selector := token-without-colon
test-id-prefix := namespace ":" class-or-method-prefix
```

Rules:

- unset or empty `horizonqa.tests` selects all valid tests,
- an unqualified selector matches either a namespace or a holder's simple or fully qualified class name,
- a test-ID prefix must contain exactly one `:` and matches every valid test ID that starts with it,
- a full test ID also selects any longer IDs beginning with it,
- whitespace around comma-separated tokens is trimmed,
- empty tokens such as `a,,b` are invalid,
- `*` is not supported; omit the property or set it to an empty value to run everything,
- duplicate selections are de-duplicated while preserving discovery order.

For automatic execution, invalid selector syntax aborts before tests run and exits `2`. In prefix mode, a selector that matches no valid tests produces a CI infrastructure issue. Other matched tests still run and the final result includes the selector issue.

If no valid tests are selected automatically, CI still writes `TEST-horizonqa.xml` and `horizonqa-result.json`. By default this exits `2`. Set `-Dhorizonqa.allowNoTests=true` only for jobs where an empty selection is expected and there are no selector infrastructure issues. Manual reported batches ignore these selector properties and use `/horizonqa run`, `/horizonqa runall [selector]`, or `/horizonqa runfailed` arguments instead.

### Preview a selection

Start the same runtime and mods you plan to use for execution. This command lists the entire catalog in the examples project.

```bash
./gradlew :examples:runServer --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.preview=true \
  --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/preview"
```

Add a selector to filter the listing. For example, this command prints **both** `testTitaniumSmelting` and `testTitaniumSmeltingImperative`.

```bash
./gradlew :examples:runServer --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.preview=true \
  --mcJvmArgs=-Dhorizonqa.tests=horizonqaexamples:GTNHExampleTests.testTitaniumSmelting \
  --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/preview"
```

The console shows the selection and reasons for skips or exclusions. Read `build/preview/horizonqa-preview.json` for the
[versioned catalog fields](../reference/jvm-flags.md#horizonqapreview). Preview stops after discovery and selection.
It runs eligible `@MethodSource` providers, places no fixtures and calls no test bodies or batch hooks. It leaves
existing JUnit and status files alone. Startup failures before discovery produce an empty preview with the error.
Client shutdown failures update the preview and retain the discovered IDs. Use a distinct path for each report.
An available case may still skip at execution when a runtime assumption fails.

### Require exact IDs

Add `--mcJvmArgs=-Dhorizonqa.selectionMode=exact` to the smelting preview to select only the first method.
Remove the preview flag to execute it. Include the row suffix when selecting one parameterized case.

```bash
./gradlew :examples:runServer --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.selectionMode=exact \
  --mcJvmArgs='-Dhorizonqa.tests=horizonqaexamples:ParameterizedTests.voltageTierHasPositiveEu[lv]' \
  --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/voltage"
```

Exact mode requires one or more distinct, complete registered IDs separated by commas. An empty request, a duplicate ID,
an unknown row or any unresolved ID rejects the entire selection with code `2`, even with `allowNoTests=true`.
Known individual tests gated by a missing mod remain selectable skips. When the mod prevents row discovery,
only prefix mode can select the skipped group. Exact mode reports the unavailable group and fails selection.

For automatic runs, compare the requested mode with `configuration.selectionMode` in status JSON and
`horizonqa.selectionMode` in the JUnit suite properties. Command-driven batches report `manual`,
so their case IDs come from the command even when `configuration.tests` contains an automatic selector.
Older automatic schema-5 reports without the field used prefix matching.
When verifying an exact run, reject duplicate or extra case IDs and require every requested ID for exit `0` or `1`.
Compare sets because batch order may differ from catalog order.

To check preview against real execution, run `python3 examples/src/test/python/check_selection_preview.py` from
the repository root with the examples server configured and stopped. This optional test launches the server
twice per selection and compares the preview IDs with the cases in the status report. Logs and reports
stay under `build/selection-*`.

## Optional tests

`@GameTest(required = false)` marks a test as optional. Optional tests still run, appear in JUnit XML, and appear in `tests[]` in the status JSON with `required: false`.

An optional failure or timeout:

- increments `counts.optionalFailures`,
- is represented as `<skipped>` in JUnit XML,
- does not make the process exit non-zero by itself.

Use optional tests for genuinely quarantined, experimental, or environment-specific coverage. Required tests should gate merges.

## Intentional skips

A test is intentionally skipped when its holder has a missing `requiredMods` entry or a runtime `assumeTrue` / `assumeFalse` precondition is unmet. Intentional skips:

- increment `counts.skipped`,
- use per-test status `skipped`,
- include `skipReason` and `skipType` in status JSON,
- emit `<skipped message="…">` in JUnit XML,
- do not change the process exit code by themselves.

Setup-blocked cases remain `notStarted` with `blockedByIssueId`; they are not intentional assumptions and their underlying infrastructure issue still produces exit code `2`.

If the server stops or reported execution aborts before completion, active cases become `error` with failure type
`EXECUTION_ABORTED`. If cleanup is interrupted too, the JSON and JUnit error traces retain `CLEANUP_INTERRUPTED` alongside the original abort. Selected cases that did not start remain `notStarted` and reference the fatal run-level abort issue.
While server ticks remain available, cancellation retains runner ownership until asynchronous instance cleanup finishes, then runs batch cleanup and writes the reports. An external client deadline only requests cancellation. The server thread owns cleanup and report publication. If the server is already stopping or has crashed, unfinished asynchronous cleanup is reported as `CLEANUP_INTERRUPTED` because its callbacks can no longer be drained through normal ticks. Synchronous cleanup is still attempted once. The run exits with infrastructure status `2`, and a server-stopping callback never starts a second process exit.

## GitHub Actions handling

Always upload reports with `if: always()` so failed tests still leave artifacts. Publish JUnit XML from a later `always()` step, then let the original `runServer` exit code fail the job.

```yaml
name: Horizon-QA

on:
  pull_request:
  push:
    branches: [ master, main ]

jobs:
  gametest:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version-file: .java-version

      - uses: gradle/actions/setup-gradle@v4

      - name: Run Horizon-QA
        run: >
          ./gradlew runServer
          --mcJvmArgs=-Dhorizonqa.mode=ci
          --mcJvmArgs="-Dhorizonqa.reportDir=${{ github.workspace }}/build/horizonqa"

      - name: Upload Horizon-QA reports
        if: always()
        uses: actions/upload-artifact@v4
        with:
          name: horizonqa-reports
          path: |
            build/horizonqa/TEST-horizonqa.xml
            build/horizonqa/horizonqa-result.json
```

If your workflow uses a JUnit publishing action, run it after the upload step with `if: always()` and point it at `build/horizonqa/TEST-horizonqa.xml`.

## When CI fails

Work from the artifacts before relaunching anything: the `<failure>` message, the event trace in `<system-out>`, and `issues[]` in the status JSON usually identify the cause on their own. The triage workflow, including a failure-signature table and the in-game reproduction loop, is in [Debugging failed tests](debugging.md).

```text
read TEST-horizonqa.xml → identify failed test ID → runServer (interactive)
                        → /horizonqa run <testId> → fix → /horizonqa runthis → push
```

`/horizonqa runfailed` repeats failures remembered in the current runtime; it does not
read a downloaded CI report. If batch hooks matter, use the manual Reported Run
instructions above instead.

## Client automation

Use the [client test guide](client-tests.md) to author real-client scenarios and the [portable client tools](client-tools.md) to launch and verify them. Integrated clients use the same selectors, result protocol and required/optional failure policy described on this page.
