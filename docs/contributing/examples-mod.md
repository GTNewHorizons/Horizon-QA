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
| [`SequencePhaseTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/SequencePhaseTests.java) | START and END ordering, scoped callbacks and the final allowed tick. [Repeat the hopper transfer](../guide/repeating-tests.md) to check fixture reset and report freshness. |
| [`GTNHExampleTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/GTNHExampleTests.java) | Formation, EU, fluid hatches, maintenance and temporary recipes |
| [`RunRecipeTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/RunRecipeTests.java) | Startup, chained cycles, controller loss and shutdown near a deadline |
| [`FailureDiagnosticTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/FailureDiagnosticTests.java) | [Structured failure data](../reference/reports.md#failure-diagnostics) and four optional failures |
| [`MissingModGatedTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/MissingModGatedTests.java) | Skips when a dependency is absent, including an unresolved parameter family |
| [`ReportedRunLifecycleTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/ReportedRunLifecycleTests.java) | Cleanup after a failed batch setup and a blocked test |
| [`ConstructionIsolationTests`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/ConstructionIsolationTests.java) | Blocked writes outside a construction cell and the reported position of a stall |

## Generate and replay GregTech fixtures

The [generation examples](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/StructureGenerationTests.java) use the [GT fixture builder](../guide/gtnh-api.md#generate-a-gt-fixture) in a disposable development world.

```bash
./gradlew :examples:runServer \
  --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.tests=horizonqaexamples:StructureGenerationTests \
  --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/generate"
```

| Case | What it checks |
|---|---|
| `generateOilCracker` | Renames the side and middle input hatches to `feedstock` and `catalyst` and checks their positions before export. |
| `crackHeavyFuel` | Loads the reviewed `generated/oil_cracker` fixture independently and produces at least 1,000 mB of lightly hydrocracked heavy fuel. |
| `generateTower` | Builds a 12-block Distillation Tower and checks the output hatch on each layer above the base. |
| `generateAssemblyLine` | Uses a larger cell and custom components. Checks the terminal output bus, 16 input buses, four fluid inputs and a data access hatch. |

Look under `build/horizonqa/generate/artifacts/` for the generated JSON layouts and matching sidecars. To adopt a new export, review its labels, [replace the layout and sidecar together](../guide/structures.md#export-workflow), and rerun the recipe in a fresh launch.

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
