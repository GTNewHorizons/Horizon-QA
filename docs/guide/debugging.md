---
title: Debugging failed tests
description: Triage a failure from the JUnit XML and event trace, then reproduce and fix it in-game.
---

# Debugging failed tests

Start with the reports from the failing launch. If the game never produced them, use [setup troubleshooting](troubleshooting.md#reports-are-missing).

## 1. Read the report

1. Open `horizonqa-result.json`. Check `exitCode`, `issues`, then `tests[].status`. Copy the full case ID, including any parameter suffix.
2. In `TEST-horizonqa.xml`, find the corresponding `classname` and `name`. Read `<failure>` for a required assertion or timeout, `<error>` for infrastructure trouble and `<skipped>` for an optional failure, skip or blocked case.
3. Read `<system-out>` in order. Compare the last successful event to the action you expected next. For inventories and recipe deadlines, check [structured diagnostics](../reference/reports.md#failure-diagnostics) in JSON.

For example, the deliberate mismatch in [the first test](../getting-started/enable-and-run.md#3-see-a-failure-and-recover) produces this message.

```text
Expected minecraft:dirt at (0,0,0) but found minecraft:stone
```

The assertion ran, so the template loaded and its label resolved. Compare `Blocks.dirt` in the test with `minecraft:stone` in the fixture. A missing label would have failed earlier with `LABEL_ERROR`.

For a machine that never starts, compare the [example trace](../reference/events.md#representative-trace) with your trace. If virtual power was scheduled but processing never began, inspect the recipe inputs, circuit, maintenance flags and supply duration. The absence of `RecipeStarted` alone is inconclusive because the first observation can have zero progress.

For failed cases, the console prints a short event history and rerun arguments. Copy both printed `--mcJvmArgs` values into your [automatic launch](ci.md#run-one-exact-test) to select the exact case. Keep the quotes around a parameterized ID.

## 2. Match the failure signature

| What you see | What to check next |
|---|---|
| `runRecipe` never started | Check input amounts, the circuit, maintenance and power. Compare the startup state with a passing trace. |
| `runRecipe` still active at the deadline | Compare progress with duration. Look for back-to-back recipes sharing the budget. |
| `RecipeAborted` | Check the shutdown key, such as `power_loss`, or the fallback `CheckRecipeResult` ID. |
| `MachineExploded` | The watched controller tile disappeared. The cause is recorded as `UNKNOWN`. Inspect preceding events and the machine’s safety logic. |
| `EUBufferOverflow` | A supply job pushed into a full buffer. Check the supply rate and duration. |
| `StructureCheckRan` without `MachineFormed` | Inspect the template and facings. Try `rotation = 0` to isolate rotation errors. |
| Wrong output count after a completed recipe | Check the recipe and the assertion. `ItemMatcher.of(stack).count(n)` requires a minimum in one slot. `assertInventoryCount` checks the exact total. |
| `<error>` | Read `tests[].failure` and `issues[]`. Check fixture loading, cleanup, configuration and report paths. |
| `IsolationViolation` | Use the reported position to find a GregTech tile in the protected margin. Keep mutations inside the cell and register cleanup. |
| Unexpected `<skipped>` | Check `status`, `required`, `skipReason`, `skipType` and `blockedByIssueId` against the [case outcomes](../reference/reports.md#case-outcomes). |

## 3. Reproduce in-game

Use the same pack and runtime as the failing job. For a common test in your mod, start the interactive server from your mod root. Use `:examples:runServer` only for the bundled examples.

```bash
./gradlew runServer
```

Join as an operator and substitute the ID from the report.

```text
/qa run mymod:StructureTests.singleStonePresent
/qa tp mymod:StructureTests.singleStonePresent
/qa pos
```

`/qa runfailed` uses the current session’s failures. It cannot load a downloaded report. If the case depends on batch hooks, [start a reported run manually](../getting-started/enable-and-run.md#start-reported-batches-manually). Reproduce client-only failures with the [client launcher](client-tools.md).

Interactive cells stay on the grid for inspection.

- Each cell shows a color-coded beacon, a highlight box, and floating text with the test name (the ID suffix) and status.
- Block-level assertion failures place a **red ghost block** with a label at the offending position.
- `/qa pos` prints world and test-local coordinates. Use local coordinates with HQA helpers and world coordinates for direct Minecraft calls.

For an assertion edit, recompile with `./gradlew classes` and reload the changed class through your debugger. Compiling alone leaves the running JVM unchanged. See [repeating a local test](repeating-tests.md) for a HotSwap check, when to restart and how to keep a separate report for every attempt.

Use `/qa runthis` inside a cell or `/qa runthat` while looking at one within 64 blocks. Clear the grid with `/qa clearall` when you finish. See the [command reference](../reference/commands.md) for targeting details.

## 4. Make the next failure cheaper

Write the failure so the next reader can diagnose it from JUnit alone.

- Include expected and actual state in assertion messages, for example `Expected 64 copper plates in output_bus after processing, found 32`.
- If a warp produced no recipe events, pass world-absolute controller positions to `fastForwardTicks(n, watched)`. `helper.absolute("controller")` converts a label for that overload. `runRecipe()` registers its controller automatically.
- To check a sequence of events, such as whether exactly one recipe finished, [inspect the recorder snapshot](../reference/events.md#programmatic-access).

## Related pages

- [Test event log](../reference/events.md) for the full catalog and differ behavior.
- [Report formats and exit codes](../reference/reports.md) for schema fields and verdicts.
- [Negative assertions](negative-tests.md) for catching a forbidden state that lasts only one tick.
