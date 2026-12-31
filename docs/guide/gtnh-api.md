---
title: GTNH multiblock API
description: Drive GregTech multiblocks with typed controller lists, virtual EU supply, time-warp, maintenance helpers, and temporary recipes.
---

# GTNH multiblock API

`helper.gtnh()` returns `GTNHGameTestHelper`, the GregTech-facing entry point.

| Style | Use it when |
|---|---|
| Fluent `Multiblock` facade | A standard `MTEMultiBlockBase` exposes the controller lists used by the test |
| Imperative `GTNHGameTestHelper` | You need a known position, low-level setup, or a controller the facade does not fully model |

The facade is the safer default for complete recipe scenarios because it keeps world coordinates out of the test body and provides a two-phase recipe runner.

## A complete multiblock scenario

This variant of [`GTNHExampleTests.testTitaniumSmelting`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/GTNHExampleTests.java) checks the quantity of nickel aluminide in the labeled output bus. To run it in the examples project, add the method to that holder. It uses `ebf.json` and `ebf_tiles.nbt` under `assets/horizonqaexamples/horizonqastructures/`. In another mod, keep both files together under your holder’s namespace.

In addition to the [basic imports](../getting-started/first-test.md), use `com.gtnewhorizons.horizonqa.api.gt.Multiblock`, `gregtech.api.enums.Materials` and `gregtech.api.enums.TierEU`.

```java title="GTNHExampleTests.java" hl_lines="6 11-12"
@GameTest(template = "ebf", timeoutTicks = 1500, batch = "gtnh")
public static void smeltsNickelAluminide(GameTestHelper helper) {
    Multiblock ebf = helper.gtnh().multiblock(helper.pos("controller"));
    ebf.assertFormed();
    ebf.fixMaintenance();
    helper.assertInventoryCount("output_bus", Materials.NickelAluminide.getIngots(1), 0);
    ebf.inputBus(0)
        .insert(Materials.Nickel.getDust(1), Materials.Aluminium.getDust(3))
        .programmedCircuit(0);
    ebf.energyHatch(0).supply(TierEU.EV, 1, 900);
    ebf.runRecipe();
    helper.assertInventoryCount("output_bus", Materials.NickelAluminide.getIngots(1), 4);
    helper.succeed();
}
```

1. Resolve the rotation-aware controller label and verify formation before accessing live hatch lists.
2. Repair maintenance for this positive test. Check that the expected ingots are absent before inserting ingredients.
3. Schedule virtual power for up to 900 simulated ticks. The job starts supplying EU during the warp.
4. `runRecipe()` enables the controller and waits for processing to start and return to idle. The default 1,500-tick warp budget is independent of `@GameTest.timeoutTicks`.
5. Check the exact inventory total. A fluent `assertContains(stack)` accepts any total of at least the stack size. `ItemMatcher.of(stack).count(4)` requires at least four in one matching slot.

Hatch and bus indices are positions in GregTech's live typed lists, such as `mInputBusses` and `mEnergyHatches`. They are not template labels. Use labels to find important world positions, and use the facade when the controller's standard lists describe the machine correctly.

## Generate a GT fixture

When a controller implements StructureLib survival construction, let GT build a candidate layout in a dedicated authoring test. HQA supplies the items, places a north-facing controller, and asks GT to check the finished structure. Save the reviewed export for separate regression tests. They can then catch changes that break existing machines even if GT can still build a new working layout.

Use `com.gtnewhorizons.horizonqa.api.gt.GTStructureBuilder`, `gregtech.api.enums.MetaTileEntityIDs` and `gregtech.common.misc.GTStructureChannels` with the [usual test imports](../getting-started/first-test.md).

```java
@GameTest(template = GTStructureBuilder.AREA)
public static void generateTower(GameTestHelper helper) {
    helper.gtnh()
        .construct(MetaTileEntityIDs.DISTILLATION_TOWER_CONTROLLER)
        .channel(GTStructureChannels.STRUCTURE_HEIGHT, 12)
        .export("tower_12", layout -> {
            helper.assertEquals(12, layout.sizeY(), "Tower height");
            helper.assertEquals(11, layout.labels().get("output_hatch_11").y(), "Top output");
        });
}
```

For a controller that needs no options, use `helper.gtnh().construct(MetaTileEntityIDs.EBF_CONTROLLER).export("ebf")`. Construction advances at END until GT reports completion. An unresolved stall, unsupported construction environment, failed formation check or timeout fails the case. A stall failure names the blocked world position and the block there. `export` finishes the test after writing the files. Calling `helper.succeed()` in the test body would end the test too early.

| API | Behavior |
|---|---|
| `construct(controller)` | Accepts a `MetaTileEntityIDs` value or a registered GT machine ID. The controller must support survival construction and the standard GT multiblock check. |
| `channel(channel, value)` | Set a positive trigger value by GT channel or lowercase StructureLib channel name. The hatch channel defaults to 1. |
| `components(choices)` | Replace the candidate list with a map of GT machine IDs to label stems. Use a `LinkedHashMap` in preference order. GT picks the first compatible item. HQA supplies exact stack requests separately. |
| `rename(part, label)` | Assign a name to a generated part. Missing sources and duplicate final labels fail the test. The `controller` label is reserved. |
| `export(name[, verify])` | Crop to occupied blocks, run optional assertions on `Layout`, then write the JSON and sidecar to the test's [artifact directory](../reference/helper-api.md). Use a simple name without a path or extension. |

The default candidates are EV energy, maintenance, EV input and output buses, EV input and output hatches, then an EV muffler. Their labels are `energy_hatch`, `maintenance`, `input_bus`, `output_bus`, `input_hatch`, `output_hatch` and `muffler`. Other GT parts use `mte_<id>`. Repeated stems receive suffixes starting at `_1`, ordered by increasing Y, then Z, then X. `Layout.sizeX()`, `sizeY()` and `sizeZ()` describe the export. The read-only `labels()` map contains `TestPos` values relative to its minimum corner. Check the positions before assigning roles such as feedstock and catalyst.

### Construction area and isolation

`GTStructureBuilder.AREA` selects `horizonqa:construction_area`, an empty 9 × 16 × 9 template with `controller` at (4, 2, 4). For larger machines, supply your own all-air template with a `controller` label and enough room around it. HQA reserves the cell before the test starts. Changing the time-warp range has no effect on construction.

Some controllers build overlapping pieces. For example, the Assembly Line first places a casing where its last slice needs an output bus. If construction stalls, HQA traces a repeat pass with StructureLib. It can clear one ordinary block when two different elements visit the blocked position on a retry. HQA leaves tile entities in place and lets GT choose and place the replacement. The run records the cleared block and position. GT must still pass a fresh formation check before export.

During controller placement, survival construction and the final check, HQA rejects synchronous block, metadata and tile entity writes through the standard world methods outside the reserved cell. The guard ends after each call, including on failure. It does not intercept direct chunk edits or work a mod schedules for later. Use the [wand workflow](structures.md#export-workflow) for custom builds, stored contents or controllers without a suitable survival implementation.

Run the authoring test in the target pack. Review the labels and copy both files from the case's artifacts into your mod's structure resources. Load that template in a separate test and exercise the real recipe. The [generation and replay examples](../contributing/examples-mod.md#generate-and-replay-gregtech-fixtures) cover an oil cracker, a 12-block tower and a 16-slice Assembly Line.

## Time-warp

Time-warp force-ticks GregTech tile entities without waiting at 20 TPS.

| API | Behavior |
|---|---|
| `ebf.runRecipe(maxTicks)` | Wait for processing to start and return to idle within one tick budget |
| `gtnh.runUntilMachineIdle(controller, maxTicks)` | Stop as soon as the controller is idle, even if no recipe ever started. Fails if the machine is missing |
| `gtnh.fastForwardTicks(n)` | Simulate exactly `n` ticks without controller recipe diffs |
| `gtnh.fastForwardTicks(n, watchedAbsolutePositions)` | Simulate `n` ticks and watch each distinct world-absolute controller position once |

```mermaid
flowchart TD
    accTitle: GregTech time-warp loop
    accDescr: Each simulated tick advances logical time, processes virtual EU, ticks GregTech tiles, diffs watched controllers, and checks the stop condition.
    Call["Recipe runner or fast-forward call"] --> Prime["Optionally snapshot watched controllers"]
    Prime --> Simulate["Advance time, supply EU<br/>and tick GregTech tiles"]
    Simulate --> Diff["Emit watched controller changes"]
    Diff --> Stop{"Condition met<br/>or budget spent?"}
    Stop -->|No| Simulate
    Stop -->|Yes| Return["Return synchronously to the test body"]
```

Pass `helper.pos("controller")` to `runUntilMachineIdle`. Use `helper.absolute("controller")` for the watch list in the two-argument `fastForwardTicks` overload. Both return `TestPos`, so the compiler cannot catch a mix-up.

`runRecipe(maxTicks)` counts a recipe already in progress as started. If the controller immediately starts another recipe, the helper keeps waiting for idle within the original budget. Returning to idle on the last allowed tick succeeds. For controllers that continuously restart, such as the Purification Plant, use `gtnh.fastForwardTicks(n)` to observe a bounded interval.

The helper throws `GameTestAssertException` if processing never starts, the controller is still active at the deadline, the controller disappears or is replaced, or GregTech reports an abort. It also fails if processing stops early, even if a neighboring tile clears the shutdown flag. The message includes the controller position, simulated ticks spent, whether processing started, and the last observed progress. If processing never started, progress is unavailable. These checks work with event recording disabled.

The [machine deadline diagnostics](../reference/reports.md#machine-deadlines) distinguish a `runRecipe` startup timeout from an active recipe at the deadline in either `runRecipe` or `runUntilMachineIdle`. For an interrupted recipe or a lost controller, `runRecipe` reports the specific failure without a timeout diagnostic.

Failure messages include the GregTech shutdown key when available and flag critical shutdowns. This distinguishes `NONE` from `CRITICAL_NONE` even though both have the key `none`. Re-enabling a machine on the same tick cannot undo an abort the helper has already observed.

**Assert the expected output separately** after `runRecipe` returns. Two cases deserve particular care.

- A Concrete Backfiller can shut down with `NONE` when it finishes its last cycle. The helper accepts this when GregTech counts the completion in the same update. A driller running out of pipes or energy, or an Advanced Assembly Line losing power, can give the same signals.
- For a linked purification unit, include the unit and each plant in the same template. The helper follows the unit if it switches plants and waits for the unit to become idle. If another tile stops and re-enables a plant, its unit can restart without reporting a shutdown. A later cycle can finish even though the interrupted cycle produced nothing.

Try `horizonqaexamples:RunRecipeTests.completesOnLastTick`, `RunRecipeTests.failsOnLastTickPowerLoss` and `RunRecipeTests.backfillerShutsDownAfterCompletingJob`. The [event reference](../reference/events.md#differ-behavior) explains how the helper detects cycle boundaries and interruptions.

The warp region is the test's own cell: the whole placed template, and at least 5 blocks on each axis from the origin. Tests in a batch run side by side, so `withWarpRange(blocks)` with a larger region also advances the machines of neighboring tests.

Only `IGregTechTileEntity` instances in that region are force-ticked. Global server time, normal entities, vanilla tile entities, and the outer `GameTestSequence` scheduler do not advance.

For explicit event watching, pass world-absolute controller positions:

```java
gtnh.fastForwardTicks(
    200,
    Collections.singletonList(helper.absolute("controller")));
```

Every watched position must hold a multiblock controller. Passing an empty position, a test-local coordinate or a hatch throws `IllegalArgumentException` before the warp starts, even with event recording disabled. See `RunRecipeTests.rejectsWatchedHatch`.

The event recorder clock advances inside the warp, so trace timestamps represent logical test time rather than wall-clock duration. See [Test event log](../reference/events.md).

## Virtual EU supply

```java
ebf.energyHatch(0).supply(TierEU.EV, 1, durationTicks);

// Imperative form for a known test-local hatch position
gtnh.supplyEU(energyHatch, TierEU.EV, 1, durationTicks);
```

Supply jobs advance only during `runRecipe`, `runUntilMachineIdle`, or `fastForwardTicks`. Each simulated tick attempts to add `voltage × amperage` directly to the hatch buffer until the registered duration is exhausted.

This helper controls supply only. It does not simulate cables, packet loss, packet voltage, or hatch-tier rejection. `EUBufferOverflow` is recorded when a job attempts another push after the buffer is already at capacity.

## Maintenance

```java
ebf.fixMaintenance();
gtnh.assertMachineHasIssues(controller, MaintenanceType.WRENCH);
```

`fixMaintenance()` calls GregTech's maintenance repair path and enables the controller. `assertMachineHasIssues(...)` verifies that all named tool issues are currently present.

When maintenance gating itself is under test, do not call `fixMaintenance()`. Supply the other preconditions, advance the machine deliberately, and assert that processing does not begin.

## Buses and hatches

Typed accessors include:

- `inputBus(index)`, `outputBus(index)`, `inputs()`, and `outputs()`
- `energyHatch(index)`
- `inputHatch(index)` and `outputHatch(index)`

For normal insertion behavior:

```java
ebf.inputBus(0).insert(stack);
```

For direct fixture setup that intentionally bypasses insertion rules:

```java
ebf.outputBus(0).setSlot(0, stack);
ebf.outputBus(0).fillAllSlots(stack);
```

For item assertions:

```java
ebf.outputs().assertContains(Materials.Gold.getIngots(4));               // at least 4, over all buses and slots
ebf.outputBus(0).assertContains(ItemMatcher.of(stack).count(4));         // at least 4 in one slot
ebf.outputs().assertNotContains(unexpectedStack);
```

For fluids:

```java
ebf.inputHatch(0)
    .fill("nitrogen", 2000)
    .assertContains("nitrogen", 2000);
```

The name overload resolves a Forge fluid registry name and rejects unknown names.

## Facade coverage

The facade intentionally follows standard `MTEMultiBlockBase` lists. Use the imperative API for unsupported controller layouts.

- Steam multiblocks do not populate the standard input/output bus lists used by `inputBus`, `outputBus`, `inputs`, and `outputs`.
- ME crafting input buses and ME fluid input hatches are skipped or rejected by normal insert/fill helpers.
- `energyHatch(index)` covers standard `mEnergyHatches`, not TecTech, GT++, or exotic energy lists.
- An index outside the controller's list fails the test and reports the list size.
- Mod-specific controllers that store hatches outside standard lists may need labeled positions plus `supplyEU`, `fillHatch`, `gtTile`, or `metaTileEntity`.

## Structure checks

`assertFormed()` runs a forced structure check when needed and fails if the controller remains unformed.

For an invalid template:

```java
Multiblock ebf = helper.gtnh()
    .multiblock(helper.pos("controller"));

ebf.assertNeverForms("EBF formed without coils");
```

`assertNeverForms(...)` performs an immediate forced check, registers a per-test-tick invariant, and succeeds at timeout. If Java code mutates a previously valid fixture, use `assertNotFormed(...)` or `forceStructureCheck()` before trusting `isFormed()`.

## Temporary recipes

`withTestRecipe` adds a recipe to the controller's real recipe map and registers removal through `afterTest`:

```java
GTRecipeBuilder synthetic = GTValues.RA.stdBuilder()
    .itemInputs(Materials.Lead.getDust(1))
    .itemOutputs(Materials.Gold.getIngots(1))
    .duration(200)
    .eut(TierEU.EV);

gtnh.withTestRecipe(ebf, synthetic);
```

The recipe lifetime is scoped to the test, but the underlying recipe map is global. Other concurrently running tests can see it until cleanup. Use unique inputs. In reported execution, keep tests that modify the same map in different batches; run them separately during interactive development.

Injection and removal emit `TestRecipeInjected` and `TestRecipeRemoved`.

## Low-level access and compatibility

The warp differ reads controller snapshots through `GT5UnofficialAdapter`, which contains much of the compatibility-sensitive event logic. The fluent facade and recipe scope also touch GregTech APIs and fields directly, so a GT update can require changes in more than one integration class.

Low-level escape hatches accept test-local positions:

```java
gtnh.gtTile(pos);
gtnh.metaTileEntity(pos);
gtnh.multiBlockController(pos);
```

Prefer the typed facade when it covers the controller, then fall back to these methods for cases that need direct GregTech access.

## Javadoc

See [`GTNHGameTestHelper`](https://www.gtnewhorizons.com/Horizon-QA/javadoc/com/gtnewhorizons/horizonqa/api/gt/GTNHGameTestHelper.html) and [`Multiblock`](https://www.gtnewhorizons.com/Horizon-QA/javadoc/com/gtnewhorizons/horizonqa/api/gt/Multiblock.html).
