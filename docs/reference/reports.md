---
title: Report formats and exit codes
description: Interpret schema 5 status JSON, JUnit XML, failure diagnostics, case outcomes, step timing and run exit codes.
---

# Report formats and exit codes

A reported run produces `horizonqa-result.json` and `TEST-horizonqa.xml`. Use JSON for the run verdict and individual case status. Use JUnit for failure traces and CI publishers. [Report path properties](jvm-flags.md#report-paths) determine where both files go.

A [selection preview](jvm-flags.md#horizonqapreview) writes a different file and leaves any earlier execution reports in place. A [supervised launch](../guide/client-tools.md#verify-a-completed-run) also produces `launch-result.json`, which accounts for process exits and verification.

## Exit codes

Read the most severe applicable outcome. An infrastructure problem takes precedence over a failed test.

| `exitCode` | Run `status` | Meaning |
|---|---|---|
| `2` | `error` | Fatal issue, case error, incomplete run or reporting failure |
| `1` | `failed` | At least one required case failed or timed out |
| `0` | `passed` | Neither condition above applies. Check individual cases for skips and optional failures. |

These codes belong to HQA. A Gradle task can return a generic failure for both `1` and `2`. A manual reported run records the verdict even when the server stays open. Missing, stale or inconsistent reports cannot establish success.

A dedicated server that crashes during an automatic run writes both reports and exits with `2`. If it crashes before discovery, it exits with `2` and writes neither. Read the Minecraft crash report instead.

## Case outcomes

| `tests[].status` | JUnit child | Effect on the run |
|---|---|---|
| `passed` | No outcome element | The case completed and cleanup succeeded |
| `failed` or `timedOut`, required | `<failure>` | Exit 1 unless a more severe error occurred |
| `failed` or `timedOut`, optional | `<skipped>` | Counted in `counts.optionalFailures`, no exit change |
| `skipped` | `<skipped>` | Check `skipType` and `skipReason` for a missing mod or failed assumption |
| `error` | `<error>` | Exit 2, including for optional tests |
| `notStarted` | `<skipped>` | Incomplete, exit 2. Follow `blockedByIssueId` to the issue. |
| `running` | Incomplete | A case still running cannot establish a completed run |

A JUnit skip alone cannot tell you whether the test executed. Check the JSON status, `required` and the issue list. Run-level issues also appear as JUnit cases with `<error>`, so the suite count can exceed `counts.selectedTests`.

## Status JSON schema

`schemaVersion` is `5`. The following **excerpt** shows the fields needed to identify the [bundled stone test](../getting-started/index.md). Synchronous success before the first world tick explains the zero tick count.

```json title="horizonqa-result.json (excerpt)"
{
  "schemaVersion": 5,
  "status": "passed",
  "exitCode": 0,
  "configuration": {"selectionMode": "exact"},
  "counts": {"selectedTests": 1, "passed": 1},
  "issues": [],
  "tests": [
    {
      "id": "horizonqaexamples:StructureTests.singleStonePresent",
      "classname": "horizonqaexamples:StructureTests",
      "name": "singleStonePresent",
      "status": "passed",
      "required": true,
      "ticks": 0,
      "steps": []
    }
  ]
}
```

| Field | Contents |
|---|---|
| `launchId` | Present when `horizonqa.launchId` is set. Match it across the launch and reports. [Manual batches](../guide/repeating-tests.md#verify-each-command) share one launch ID per JVM. |
| `configuration` | Resolved mode, world, auto-run, shutdown, turbo, grid origin, raw overrides, selection, event and path settings |
| `counts` | `selectedTests`, `passed`, `failed`, `timedOut`, `skipped`, `incomplete`, `requiredFailures`, `optionalFailures`, `issues`, `diagnosticErrors`, `junitFailures`, `junitErrors` and `junitSkipped` |
| `reports` | Paths in `junit` and `status` |
| `issues[]` | Run problems with `id`, `kind`, `source`, `name`, `message`, `fatalInCi` and optional `details` and `stackTrace` |
| `tests[]` | One entry per reported case, including skips and blocked cases |
| `wallTimeSeconds`, `timing` | Measured suite duration and availability |

Case entries include the identity and outcome above, `timeSeconds` (simulated `ticks / 20`), `wallTimeSeconds`, `timing` and `steps`. A parameterized row adds `parameters`. Optional `output` lines contain parameters, warnings and [events](events.md). The reporter omits empty output. A failed case has a `failure` object. Intentional skips use `skipReason` and `skipType`.

### Interrupted runs

If the server stops or reported execution aborts before completion, active cases become `error` with failure type
`EXECUTION_ABORTED`. If cleanup is interrupted too, the JSON and JUnit error traces retain `CLEANUP_INTERRUPTED` alongside the original abort. Selected cases that did not start remain `notStarted` and reference the fatal run-level abort issue.
While server ticks remain available, cancellation retains runner ownership until asynchronous instance cleanup finishes, then runs batch cleanup and writes the reports. An external client deadline only requests cancellation. The server thread owns cleanup and report publication. If the server is already stopping or has crashed, unfinished asynchronous cleanup is reported as `CLEANUP_INTERRUPTED` because its callbacks can no longer be drained through normal ticks. Synchronous cleanup is still attempted once. The run exits with infrastructure status `2`, and a server-stopping callback never starts a second process exit.

## JUnit XML

The `horizonqa` suite splits each test ID at the class/method boundary. For example, `mymod:MachineTests.acceptsVoltage[lv]` becomes `classname="mymod:MachineTests"` and `name="acceptsVoltage[lv]"`. The suite properties include `horizonqa.selectionMode` and, when supplied, `horizonqa.launchId`.

Horizon-QA writes the console and JUnit reports before publishing the final status JSON. If JUnit cannot be written, the JSON records the reporting error and exit code 2. If the final JSON cannot be written, HQA records that error in the surviving JUnit report and requests exit code 2.

JUnit uses actual elapsed time rather than `ticks / 20`. Its suite time is measured independently and is not the sum of test durations. Unavailable measurements use `time="0.000"` with an explicit `wallTimeState=unavailable` marker. This placeholder does not mean an observed zero-duration test. Partial measurements retain their state in report metadata.

Parameterized cases include a `parameters=[…]` line in `<system-out>`. When event recording is enabled, each
`<testcase>` may also include ordered `[t=NNN] [category] summary` lines there. The server console prints a compact
failure tail.

## Failure diagnostics

Schema 5 reports may include `tests[].failure.diagnostic` alongside `message`, `type` and `stackTrace`. Check for the object before reading its `code`. Earlier schema 5 reports and failures without structured facts omit it. Successful cases have no `failure`. The diagnostic does not change the case status, JUnit outcome or exit code.

Select `--mcJvmArgs=-Dhorizonqa.tests=horizonqaexamples:FailureDiagnosticTests` in the examples project to check the captured facts. The holder includes four intentional optional failures. In a Gradle launch, pass each property through its own `--mcJvmArgs`.

### Exact inventory counts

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

### Machine deadlines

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

### Position, steps and recent events

- `position` uses test-local coordinates after rotation for the inventory or controller.
- When a sequence step causes the reported failure or timeout, `stepIndex` matches the one-based `index` in the same case's `steps` array. Use that entry for its label, phase, attempts and source. A retrying wait reports its last assertion. Cleanup diagnostics omit `stepIndex` even if an earlier step failed.
- When a cleanup error takes precedence, only that error can supply the diagnostic. The original execution failure remains in `stackTrace`.
- `recentEvents` contains up to **eight** recent events in emission order. The snapshot is taken when the assertion fails, even during cleanup. Each entry has the event record's simple name in `type` and its [logical tick](events.md#line-format-and-clock) in `tick`. The array is omitted when empty or recording is off. The full recorded trace remains in `output` and JUnit `<system-out>`.

## Wall-time measurement and progress

Timing is automatic for every test and declared sequence step, including `thenIdle`, unlabeled steps, queued client work, rendered captures and repeated assertions. Timing starts when a step becomes active, not while Java builds the scenario. An asynchronous step includes time waiting for its target thread and completion. A retrying wait has one interval covering all attempts. Diagnostic event recording can be disabled without disabling these measurements.

Each case includes `timing.total`, `timing.execution` and `timing.cleanup`. Each interval has `wallTimeSeconds` and a `state`: `unavailable`, `running`, `complete` or `partial`. An unavailable interval has a JSON `null` duration. Execution begins as the instance starts, before invoking the test method. Cleanup includes both asynchronous and synchronous teardown. The total spans both intervals. Client startup and fixture placement have no separate timing fields. The suite interval covers reported run preparation and hooks through completion, excluding report file writing.

`tests[].steps[]` includes `index`, `label`, `kind`, `phase`, `status`, `attempts`, `simulationTicks`, `requestedMultiplier`, `operation`, `executionSide`, `source`, `wallTimeSeconds` and `timing`. Steps not reached remain `PENDING` and unmeasured. An active step interrupted by test termination is `INTERRUPTED` with a partial interval. A callback that completes with failure is `FAILED` with an ended measurement, not a successful outcome. Running observations remain explicitly `RUNNING`.

The fluent client wrappers supply operation and execution-side metadata automatically, for example `CLICK`/`CLIENT`, `CAPTURE`/`CLIENT` and `SERVER_WAIT`/`SERVER`. Custom scenario callbacks use `ASYNC_ACTION` or `ASYNC_WAIT` with `SERVER`: this is where the callback starts, regardless of which thread completes the returned stage. Generic sequence steps without an operation label use `GENERAL`. Metadata never comes from parsing labels. Requested multiplier describes the step's request, not a measured speed ratio or an assertion that every tick ran at that rate.

Timing data is included in the status JSON at suite, test and step level. These measurements describe occupied wall time, not CPU time. Overlapping tests and nested intervals must not be added together to estimate suite duration. Simulation ticks and elapsed time stay separate even during acceleration.

While a reported run is active, the console prints progress at most once every two seconds: completed position, total tests, a current test, active or pending step, and elapsed time. Concurrent server tests also show the active count. The client displays the same safely published text in its window title and restores the previous title when the run ends. The title updates on the client thread and does not change screenshots or GUI contents. A frozen process cannot refresh this status. Graceful aborts report partial work, while a forced process termination cannot promise a final report.
