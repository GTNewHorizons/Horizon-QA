---
title: Getting started
description: Run a bundled Horizon-QA test or add a labeled block test to a Forge 1.7.10 mod.
---

# Getting started

Run a server test without a client. HQA places a block, finds it by label and checks that it’s stone.

## Run the bundled test { #try-it-in-the-horizon-qa-repository }

Start in the [HQA checkout](../contributing/index.md#development-setup) or skip to [your own mod](#add-a-test-to-your-own-mod).

!!! warning "Use a disposable development world"

    HQA clears part of the world in `examples/run/server/`. At first launch, proceed only if you accept the [Minecraft EULA](https://www.minecraft.net/eula).

=== "Bash"

    ```bash
    ./gradlew :examples:runServer \
      --mcJvmArgs=-Dhorizonqa.mode=ci \
      --mcJvmArgs=-Dhorizonqa.selectionMode=exact \
      --mcJvmArgs=-Dhorizonqa.tests=horizonqaexamples:StructureTests.singleStonePresent \
      --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/first-run"
    ```

=== "PowerShell"

    ```powershell
    .\gradlew.bat :examples:runServer `
      --mcJvmArgs="-Dhorizonqa.mode=ci" `
      --mcJvmArgs="-Dhorizonqa.selectionMode=exact" `
      --mcJvmArgs="-Dhorizonqa.tests=horizonqaexamples:StructureTests.singleStonePresent" `
      --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/first-run"
    ```

The server runs one test and stops. Open `build/horizonqa/first-run/` and check the two files.

- **`horizonqa-result.json`** should show `counts.selectedTests` and `counts.passed` both equal to `1`.
- **`TEST-horizonqa.xml`** should contain `name="singleStonePresent"` and `classname="horizonqaexamples:StructureTests"`.

??? example "What does a passing case look like?"

    This [report excerpt](../reference/reports.md#status-json-schema) shows a synchronous pass. The assertion finishes before the first counted server tick.

    ```json title="horizonqa-result.json · tests[0] (excerpt)" hl_lines="3"
    {
      "id": "horizonqaexamples:StructureTests.singleStonePresent",
      "status": "passed",
      "ticks": 0
    }
    ```

If the reports are missing, follow the [startup and report checks](../guide/troubleshooting.md#reports-are-missing). To try a machine, parameter row or client scenario, use the [examples catalog](../contributing/examples-mod.md).

## Add a test to your own mod

Start in a GTNH Gradle project with a working `runServer` task. You can complete all three steps without cloning HQA.

1. [Add Horizon-QA to your mod](mod-setup.md) and verify that the development build resolves it.
2. [Write your first test](first-test.md) with one Java class and a one-block JSON fixture.
3. [Run the test](enable-and-run.md), check the reports and make the assertion fail once to see how HQA describes a regression.

For a GUI, use the [client tutorial](../guide/client-tests.md). For a coding assistant working in an existing mod, start with the [AI assistant guide](../guide/ai-assistants.md).
