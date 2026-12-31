---
title: Run tests
description: Run a single GameTest by exact ID, verify the result, reproduce a failure and choose between interactive and reported execution.
---

# Run tests

Use the `mymod:StructureTests.singleStonePresent` test from [the previous step](first-test.md). Substitute your namespace if you changed it. For the HQA checkout, use the [bundled example command](index.md#try-it-in-the-horizon-qa-repository).

## 1. Run one case

Run this command from your mod root in a disposable development world.

=== "Bash"

    ```bash
    ./gradlew runServer \
      --mcJvmArgs=-Dhorizonqa.mode=ci \
      --mcJvmArgs=-Dhorizonqa.selectionMode=exact \
      --mcJvmArgs=-Dhorizonqa.tests=mymod:StructureTests.singleStonePresent \
      --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/stone"
    ```

=== "PowerShell"

    ```powershell
    .\gradlew.bat runServer `
      --mcJvmArgs="-Dhorizonqa.mode=ci" `
      --mcJvmArgs="-Dhorizonqa.selectionMode=exact" `
      --mcJvmArgs="-Dhorizonqa.tests=mymod:StructureTests.singleStonePresent" `
      --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/stone"
    ```

The `ci` preset also works locally. It runs the selection after startup, writes reports and stops the server. `exact` prevents a longer test ID with the same prefix from joining the run. Repeat `--mcJvmArgs` for every Minecraft JVM property. A bare `-D` goes to Gradle.

## 2. Check both reports

Open the new files in `build/horizonqa/stone/`. Confirm that their timestamps match this launch.

- In `horizonqa-result.json`, expect `exitCode` of `0`, one entry in `tests` with the requested `id` and `status` of `passed`, and no fatal issue.
- In `TEST-horizonqa.xml`, find the same case by `classname="mymod:StructureTests"` and `name="singleStonePresent"`. It should have no `<failure>`, `<error>` or `<skipped>` child.

If either file is missing, check [setup troubleshooting](../guide/troubleshooting.md). A successful run can include skipped cases or optional failures. Always check the individual case you meant to exercise.

## 3. See a failure and recover

Change just the **expected** block in the assertion to `Blocks.dirt`, leaving the JSON unchanged. Rerun the same command with a fresh report directory such as `build/horizonqa/wrong-block`.

Expect a failed Gradle task. Check the JUnit `<failure>` message against this example.

```text title="Expected failure"
Expected minecraft:dirt at (0,0,0) but found minecraft:stone
```

Look for `exitCode: 1` in the status JSON. If the code is `2`, check the [report issues and case errors](../reference/reports.md) before changing the assertion. Restore `Blocks.stone` and rerun to confirm the case passes.

## Inspect and rerun a failure

To see the fixture, start `./gradlew runServer` (PowerShell `.\gradlew.bat runServer`) without any HQA flags. Join with a matching development client and permission level 2. In chat, run the test and visit its cell.

```text
/qa run mymod:StructureTests.singleStonePresent
/qa tp mymod:StructureTests.singleStonePresent
/qa pos
```

`/qa` is short for `/horizonqa`. Use `/qa runthis` while standing in a cell, `/qa runfailed` to retry failures in this session, and `/qa clearall` to clear the grid. Restart the server after changing the test or fixture so it reloads both. See [Commands](../reference/commands.md) for all options.

## Start reported batches manually

Default interactive commands leave cells for inspection and bypass batch hooks. If the test depends on `@BeforeBatch` or `@AfterBatch`, start a server that waits for a command and writes reports.

=== "Bash"

    ```bash
    ./gradlew runServer \
      --mcJvmArgs=-Dhorizonqa.mode=ci \
      --mcJvmArgs=-Dhorizonqa.autoRun=false \
      --mcJvmArgs=-Dhorizonqa.stopServer=false \
      --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/manual"
    ```

=== "PowerShell"

    ```powershell
    .\gradlew.bat runServer `
      --mcJvmArgs="-Dhorizonqa.mode=ci" `
      --mcJvmArgs="-Dhorizonqa.autoRun=false" `
      --mcJvmArgs="-Dhorizonqa.stopServer=false" `
      --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/manual"
    ```

Run `/qa run mymod:StructureTests.singleStonePresent` or `/qa runall mymod`. Omit the leading slash in the server console.

Each batch overwrites the same JSON and JUnit files. [Verify both reports](../guide/client-tools.md#verify-a-completed-run) in place, then move them aside before the next command, even after a failure. A command that runs no tests, such as `/qa runfailed` with no failures, can leave old reports untouched.

HQA clears each cell before placing the next fixture. World state outside the cell and static fields can persist. Use a fresh server to confirm the fix.

## Next steps

- [Write a test that waits for a state change](../guide/sequences.md).
- [Check that an invalid machine never forms](../guide/negative-tests.md).
- [Preview more tests and run them in CI](../guide/ci.md).
- [Compare the runtime modes and overrides](../reference/jvm-flags.md).
