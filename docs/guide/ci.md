---
title: Run tests in CI
description: Select exact GameTests or suites, preview discovery, verify reports and keep failure evidence in automation.
---

# Run tests in CI

Use a reported run when you need batch hooks, a machine-readable verdict or evidence for a pull request. The commands below assume a POSIX shell and a working development server with its first-run setup complete. The [portable launcher](client-tools.md#isolated-dedicated-server-runs) can instead create and supervise a fresh server directory.

## Run one exact test

Run this from the mod root and replace the example ID with your test. Use a fresh absolute report directory for each job so a failed launch cannot leave you reading a previous result.

```bash
./gradlew runServer \
  --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.selectionMode=exact \
  --mcJvmArgs=-Dhorizonqa.tests=mymod:StructureTests.singleStonePresent \
  --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/ci"
```

RFG forwards each `--mcJvmArgs` value as one argument to Minecraft. A bare `-D` sets a property on Gradle. By default, the dedicated CI server uses a void world, runs the selection after startup, writes reports and stops.

To trigger a reported run yourself, [disable autorun and use a command](../getting-started/enable-and-run.md#start-reported-batches-manually). These runs use command arguments and record `manual` for the selection mode.

## Selectors

| Goal | `horizonqa.tests` | `horizonqa.selectionMode` |
|---|---|---|
| One test | `mymod:StructureTests.singleStonePresent` | `exact` |
| One parameter row | `mymod:MachineTests.acceptsVoltage[lv]` | `exact` |
| Two specific cases | `mymod:ATests.first,mymod:BTests.second` | `exact` |
| A family of related cases | `mymod:MachineTests.acceptsVoltage` | `prefix` |
| A holder across namespaces | `StructureTests` | `prefix` |
| One mod | `mymod` | `prefix` |
| All discovered tests | Omit the property | `prefix` |

The default is `prefix`. Even a complete ID can match additional cases. Quote selectors that contain brackets so the shell leaves them intact. See [selector syntax](../reference/jvm-flags.md#horizonqatests) for token rules, invalid selections and empty runs.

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

## Report files

1. Open `horizonqa-result.json`. Check `configuration.selectionMode` and the exact IDs in `tests[]`. Review `issues[]` and any case with a status other than `passed`.
2. Open `TEST-horizonqa.xml`. Match `classname` and `name` to each selected case. Read the failure message and the trace in `<system-out>`.
3. Preserve both reports even if Gradle fails. A supervised job should also retain `launch-result.json` and `verification.log`. The [verifier](client-tools.md#verify-a-completed-run) checks freshness and consistency.

HQA reports `0` for a successful run, `1` for required failures or timeouts and `2` for infrastructure or incomplete execution. Read the [report reference](../reference/reports.md) to distinguish these outcomes when Gradle reports a generic task failure.

### Optional tests

`@GameTest(required = false)` still runs the test. Its failure or timeout increments `counts.optionalFailures` and appears as a JUnit skip. A setup or cleanup error still fails the run.

### Intentional skips

Missing `requiredMods` and unmet runtime assumptions increment `counts.skipped`. Check `skipReason` and `skipType`. A case blocked by a failed setup has `status: notStarted` and points to its cause through `blockedByIssueId`.

## GitHub Actions handling

Add these steps to a job that already checks out your mod, configures its JDKs and Gradle wrapper, and prepares the development server. Replace `mymod` with your namespace. The upload runs after a failed test while the original step still fails the job.

```yaml title="GitHub Actions job steps"
- name: Run Horizon-QA
  run: |
    ./gradlew runServer \
      --mcJvmArgs=-Dhorizonqa.mode=ci \
      --mcJvmArgs=-Dhorizonqa.tests=mymod \
      --mcJvmArgs="-Dhorizonqa.reportDir=$GITHUB_WORKSPACE/build/horizonqa/ci"

- name: Upload Horizon-QA reports
  if: always()
  uses: actions/upload-artifact@v4
  with:
    name: horizonqa-reports
    path: build/horizonqa/ci/
    if-no-files-found: error
```

For a JUnit publisher, use `if: always()` and `build/horizonqa/ci/TEST-horizonqa.xml`. See the [repository workflow](https://github.com/GTNewHorizons/Horizon-QA/blob/master/.github/workflows/build-and-test.yml) for examples with the portable tools and a Linux display.

## When CI fails

- No current reports or zero selected tests → [troubleshoot the launch](troubleshooting.md).
- A case failed → [read its trace and reproduce it](debugging.md). `/qa runfailed` only knows the current session.
- A supervisor rejected a passing game report → [check process completion and verification](client-tools.md#verify-a-completed-run).

## Report reference

- [JUnit XML](../reference/reports.md#junit-xml){ #junit-xml } and [status JSON schema](../reference/reports.md#status-json-schema){ #status-json-schema }
- [Failure diagnostics](../reference/reports.md#failure-diagnostics){ #failure-diagnostics } for [inventory counts](../reference/reports.md#exact-inventory-counts){ #exact-inventory-counts }, [machine deadlines](../reference/reports.md#machine-deadlines){ #machine-deadlines } and [steps and events](../reference/reports.md#position-steps-and-recent-events){ #position-steps-and-recent-events }
- [Wall-time measurement and progress](../reference/reports.md#wall-time-measurement-and-progress){ #wall-time-measurement-and-progress }

## Client automation

[Integrated client tests](client-tests.md) and [multiplayer tests](multiplayer.md) use the same case outcomes. Use the [portable tools](client-tools.md) to enforce time limits and check process exits.
