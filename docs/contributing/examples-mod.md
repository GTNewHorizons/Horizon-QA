---
title: Runnable examples
description: Find the source, fixture, runtime and expected result for the bundled examples, including intentional failures.
---

# Runnable examples

The `examples` subproject is a development mod that loads the current checkout of HQA alongside GT5-Unofficial. Start with [one passing test](../getting-started/index.md). Each link below opens the relevant source. Fixtures are in the [examples assets](https://github.com/GTNewHorizons/Horizon-QA/tree/master/examples/src/main/resources/assets/horizonqaexamples/horizonqastructures).

## Run a server example

From the repository root, run the missing-coils example shown on the homepage. It should pass after 60 ticks.

```bash
./gradlew :examples:runServer \
  --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.selectionMode=exact \
  --mcJvmArgs=-Dhorizonqa.tests=horizonqaexamples:GTNHExampleTests.doesNotFormWithoutCoils \
  --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/coils"
```

Replace the selector with `horizonqaexamples:Holder.method`, including `[row]` for parameterized tests. To list available IDs without running them, [preview the selection](../guide/ci.md#preview-a-selection). For visual inspection, start `./gradlew :examples:runServer` and use `/qa run horizonqaexamples:StructureTests.singleStonePresent`.

!!! warning "The entire namespace includes deliberate failures"

    In the examples mod, `/qa runall` shows six deliberate failures (`BasicTests.simpleFail`, `HelperApiTests.testGhostBlockDiff` and the four `FailureDiagnosticTests`) and one deliberate timeout (`BasicTests.timeoutTest`). All seven are optional. Use a focused selector to check your setup.

    Interactive commands skip the two batch-hook checks in `ReportedRunLifecycleTests` because they bypass batch hooks. In a reported run, the example deliberately throws from a before-hook and causes the run to exit with code 2.

| Server holder | What to look for |
|---|---|
| [`StructureTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/StructureTests.java) | `singleStonePresent` loads a labeled fixture. Other methods check placement and export. |
| [`BasicTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/BasicTests.java) | Delayed success, runtime skip and optional failures |
| [`HelperApiTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/HelperApiTests.java) | Blocks, inventories, NBT, entities, redstone, world controls and fake players |
| [`ParameterizedTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/ParameterizedTests.java) | `voltageTierHasPositiveEu[lv]` selects a single named row |
| [`SequencePhaseTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/SequencePhaseTests.java) | START and END ordering, scoped callbacks, the final allowed tick and the legacy sequence bridge |
| [`GTNHExampleTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/GTNHExampleTests.java) | Formation, EU, fluid hatches, maintenance and temporary recipes |
| [`RunRecipeTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/RunRecipeTests.java) | Startup, chained cycles, controller loss and shutdown near a deadline |
| [`FailureDiagnosticTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/FailureDiagnosticTests.java) | [Structured failure data](../reference/reports.md#failure-diagnostics) and four optional failures |
| [`MissingModGatedTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/MissingModGatedTests.java) | Skips when a dependency is absent, including an unresolved parameter family |
| [`ReportedRunLifecycleTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/ReportedRunLifecycleTests.java) | Cleanup after a failed batch setup and a blocked test |

## Run an example with a client

These examples need a graphics context. Use the launch instructions for the indicated runtime.

| Source | What to try |
|---|---|
| [`InventoryClientTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/InventoryClientTests.java) | [Open, capture and close a creative inventory](../guide/client-tests.md#run-the-scenario) |
| [`ClientClickTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/ClientClickTests.java) | [Target a live control](../guide/client-input.md#targets-that-follow-the-live-gui) during input or resizing |
| [`ClientInputTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/ClientInputTests.java) | Keyboard, scrolling, dragging and frame-sensitive input |
| [`ClientMobTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/ClientMobTests.java) | Mob admission, fixture lifetime and cleanup between scenarios |
| [`ChickenLab`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/ChickenLab.java) | [Prepare a world for manual inspection](../guide/manual-labs.md) with `ChickenLab.prepare` |
| [`MultiplayerChestTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/MultiplayerChestTests.java) | [Check a chest from two clients](../guide/multiplayer.md) |
| [`MultiplayerChestActions`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/MultiplayerChestActions.java) | Client handlers for the chest scenario |
| [`MultiplayerCleanupTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/MultiplayerCleanupTests.java) | Player reuse and cleanup after intentional failures and timeouts |

## Add an example

Use one focused method for a new author-facing behavior. Include its fixture when needed, run the exact case, and link it from the relevant guide. The [examples build](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/dependencies.gradle) uses `devOnlyNonPublishable(project(":"))`. In a separate mod, [depend on a release](../getting-started/mod-setup.md) and follow its [test package layout](../reference/package-layout.md).
