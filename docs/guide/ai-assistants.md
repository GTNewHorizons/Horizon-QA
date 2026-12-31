---
title: AI assistant guide
description: Help a coding assistant choose the right Horizon-QA runtime, write a meaningful test and verify the actual case result.
---

# AI assistant guide

Use this page when asking an assistant to add or diagnose a test in a GTNH mod. The [Markdown index](../llms.txt) links directly to the source pages. For work on HQA itself, also read the [contributor guide](../contributing/index.md) and the checkout’s `AGENTS.md`.

## Give the assistant a testable goal

Name the behavior, the starting state and the evidence you want. For example, in the HQA checkout you can ask for this investigation.

> Verify that the Electric Blast Furnace stays unformed when its coils are missing. Find the existing test and fixture, explain what forces the initial check, run only that case, and report the case ID, observed tick count and paths to both reports.

The [runnable example](../contributing/examples-mod.md#run-a-server-example) should produce one passed case at 60 ticks. The check would be weaker if it only observed the final tick.

## 1. Identify the project and runtime

Find the pinned HQA dependency, the module that launches Minecraft, the nearest annotated holder and its resource root. Check the existing build and CI scripts for task names and working directories. Use the documentation and examples for the same version. The `:examples:` tasks belong to the HQA checkout.

| Behavior under test | Read before implementing |
|---|---|
| Server block, inventory or entity state | [Core helpers](../reference/helper-api.md) and [fixture isolation](../concepts/fixtures-and-isolation.md) |
| Formation, recipes or EU | [GregTech guide](gtnh-api.md) and [negative assertions](negative-tests.md) |
| GUI input or rendering | [Client scenarios](client-tests.md) and [live targets](client-input.md) |
| Synchronization between players | [Multiplayer scenario](multiplayer.md) |
| Human inspection without a verdict | [Manual lab](manual-labs.md) |

## 2. Establish what the test can prove

- State which production decision must remain real. Supply inputs, power or fixture state. Leave recipe matching, structure validation and output routing to the game.
- Reuse an exported fixture when it fits. Check the actual names in `annotations.labels`. Use `helper.pos` for test-local positions and `helper.absolute` for a world API that requires them.
- For a GT multiblock with survival construction, [generate a candidate fixture](gtnh-api.md#generate-a-gt-fixture) and check hatch roles against the controller. Save the reviewed files and replay them in an independent test.
- For a new stateful fixture, [export it in the target pack](structures.md#export-workflow). Keep the JSON and its sidecar together. If an export is still needed, report the missing fixture, labels and required state. Do not invent tile data or mark the test verified.
- Capture old values and register restoration before mutating global state. [Cells separate space](../concepts/fixtures-and-isolation.md#spatial-separation-and-global-state), but tests can share recipes, registries and world settings.

## 3. Implement one observable check

Use the [complete holder example](../getting-started/first-test.md) for imports and the [annotation reference](../reference/annotations.md) for signatures. A basic method is `public static void` with a `GameTestHelper`. A [parameter source](parameterized-tests.md) supplies additional values. Keep GUI imports off dedicated-server load paths.

Choose [one success condition](writing-tests.md#choose-one-success-condition). Deliver an input at START if the same world tick needs to see it. Observe state at END. Retry assertions, keep actions that change state outside the retry, and use [bounded waits](sequences.md) for eventual results. An invariant must be checked throughout its observation window.

## 4. Prove the selected case ran

1. If the ID is uncertain, use the [hqa CLI](client-tools.md#use-the-hqa-command) to read the last runtime catalog with `hqa list` or `hqa describe ID --from RUN_ID`. Saved catalogs are provisional. For a new or changed runtime, [preview the selection](ci.md#preview-a-selection) with `hqa list --refresh` and the appropriate launch options. Only refresh starts Minecraft. Copy the full `namespace:Holder.method[row]` ID, omitting brackets for a non-parameterized case.
2. Run compatible [exact selectors](ci.md#run-one-exact-test) together with `hqa run ID --exact` and the runtime options. Use `hqa result RUN_ID --json` to recheck the outcome offline. Direct RFG launches need one `--mcJvmArgs` per property. The [portable launcher](client-tools.md) takes `--selection-mode exact --tests horizonqaexamples:GTNHExampleTests.doesNotFormWithoutCoils` for the furnace example. Interactive commands bypass batch hooks.
3. Match the requested IDs to `tests[].id` in `horizonqa-result.json` and `classname` plus `name` in `TEST-horizonqa.xml`. Check each `status` and `required` value. For a supervised run also check `launch-result.json` and `verification.log`.
4. Report the exact IDs, outcome, relevant observation and evidence paths. Separate skipped or unexecuted cases from passes. A build, preview or screenshot alone cannot establish that the behavior passed.

If a run fails, distinguish a [required failure or timeout](../reference/reports.md#case-outcomes) from [setup or reporting problems](troubleshooting.md). Include the first failing step, expected and observed state, or blocking issue. After a fix, rerun the same selection before widening it.

For a short local investigation, [repeat a manual reported batch](repeating-tests.md). Verify and archive each pair of reports before the next command. Use a fresh launch to confirm a fix.

## Where to look inside HQA

Start with the class closest to the symptom in [the framework source](https://github.com/GTNewHorizons/Horizon-QA/tree/master/src/main/java/com/gtnewhorizons/horizonqa).

| Question | Source |
|---|---|
| Why is a case missing? | [`GameTestRegistry`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/internal/GameTestRegistry.java), [`MethodSourceResolver`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/internal/MethodSourceResolver.java) and [`GameTestSelection`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/internal/GameTestSelection.java) |
| Why does a property change the run? | [`HorizonQAProperties`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/HorizonQAProperties.java) and [`ReportedRun`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/internal/ReportedRun.java) |
| When does a callback or timeout run? | [`GameTestInstance`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/internal/GameTestInstance.java) and [`SequenceRunner`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/internal/SequenceRunner.java) |
| Which files and coordinates reach the world? | [`HybridStructureLoader`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/structure/HybridStructureLoader.java) and [`FixturePreparation`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/internal/FixturePreparation.java) |
| Why did the run exit this way? | [`CaseResult`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/report/CaseResult.java), [`IssueResult`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/report/IssueResult.java), [`RunResult`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/report/RunResult.java) and [`RunReportWriter`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/src/main/java/com/gtnewhorizons/horizonqa/report/RunReportWriter.java) |

The [runtime lifecycle](../concepts/runtime-lifecycle.md) connects these components. Check public method signatures against the pinned source or [Javadoc](https://www.gtnewhorizons.com/Horizon-QA/javadoc/) before using them.
