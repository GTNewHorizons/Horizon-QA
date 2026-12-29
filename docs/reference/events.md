---
title: Test event log
description: Emitted event types, trace timing, JUnit output, warp differ behavior, and programmatic access.
---

# Test event log

Every test owns an ordered log of typed events. Reported batches write that log to the test case's JUnit
`<system-out>` and to the test's optional status JSON `output` array. The CI console summary also prints
the last 20 trace lines for a failed case.

Interactive failures are logged immediately, but they do not print the same 20-line console tail. Use the in-world cell and `helper.getRecorder()` when investigating an interactive run.

Set `-Dhorizonqa.events=off` on the server JVM to disable recording. Event suppliers are not evaluated while recording is disabled, so payload work is skipped.

[Structured failure diagnostics](../guide/ci.md#failure-diagnostics) include up to eight recent event types and ticks at the assertion. Disabling recording omits this list and leaves the assertion facts and sequence step information available.

## Line format and clock

Reporters format each entry as:

```text
[t=  201] [recipe     ] Recipe finished at TestPos{x=256, y=64, z=256} (took 200t)
```

The clock is logical test time:

- Normal server test ticks advance it once at START.
- Every simulated time-warp tick also advances it once.
- Wall-clock time is not represented.

The sequence scheduler and time-warp use different loops, even though both contribute to the recorder clock.

## Representative trace

```text
[t=    0] [lifecycle  ] Placed template 'mymod:ebf' at TestPos{x=256, y=64, z=256} (5×4×5)
[t=    0] [lifecycle  ] Test mymod:EbfTests.smelt started at TestPos{x=256, y=64, z=256}
[t=    0] [structure  ] MTEElectricBlastFurnace formed at TestPos{x=258, y=64, z=258} (OBSERVED_ON_FIRST_POLL, 2ib/1ob/1eh)
[t=    0] [resource   ] Inserted 1× Nickel Dust into TestPos{x=257, y=64, z=258}
[t=    0] [energy     ] EU supply job: 1920 EU/t × 1 A for 900t into TestPos{x=259, y=64, z=258}
[t=    0] [lifecycle  ] Time-warp started (maxTicks=1500, watching 1 controller(s))
[t=    2] [recipe     ] Recipe started at TestPos{x=258, y=64, z=258} (1920 EU/t × 200t, 1p)
[t=  201] [recipe     ] Recipe finished at TestPos{x=258, y=64, z=258} (took 200t)
[t=  201] [lifecycle  ] Time-warp finished after 201 simulated tick(s) (predicate)
```

Read the trace in order from fixture setup and supply through processing and the result. A controller can be active at zero progress before `RecipeStarted` appears. For example, a one-tick warp can end with `started=true` and `last progress=0/200`.

## Event sources

Events come from three places:

1. **Author-facing helpers** record successful setup or assertion-related actions such as bus insertion, fluid filling, EU job registration, maintenance repair, and temporary recipe changes.
2. **The warp differ** snapshots watched controllers and emits formation, recipe, maintenance, and explosion transitions.
3. **Sequences and named per-tick callbacks** record step boundaries, callback registration, and actual callback state changes.
4. **Fixture preparation, the test instance, and runners** record successful structure placement, test start,
   failure, finish, and supported isolation failures.

`Multiblock.runRecipe` watches its controller automatically. `fastForwardTicks(n)` does not watch any controller unless the absolute positions are passed to its overload. Repeated positions count once in `WarpStarted.watchedControllers` and emit a single set of events. The differ reports controllers in the order they first appear in the list, even when a plant advances several recipes in one update. See `RunRecipeTests.duplicateWatchReportsEachFinishOnce` and `RunRecipeTests.watchPlantAndUnitInRequestOrder`.

## Emitted event catalog

This catalog lists event records with active emit sites in the current implementation. Other record classes may exist in the API package for future work, but tests should not expect them until they are listed here.

### Lifecycle

| Record | Emitted when |
|---|---|
| `StructurePlaced` | Fixture preparation places a template successfully |
| `TestStarted` | The test body is about to run |
| `WarpStarted` | A time-warp begins |
| `WarpFinished` | A time-warp ends |
| `TestFinished` | Cleanup has run and the final status is known |

`TestFinished.status` is one of `passed`, `skipped`, `failed`, `timed out`, or `error`. `skipped`
means a runtime assumption was not satisfied. Discovery-time required-mod skips do not start a test
instance, so they do not emit test events.

`WarpFinished.stopReason` is:

- `completed` when a fixed warp runs its full length.
- `predicate` when the stop condition is met, including on the final allowed tick.
- `timeout` when a conditional warp uses its entire budget without meeting the stop condition.

The stop reason describes the warp. A `predicate` stop can also mean `runRecipe` detected a lost controller or an aborted recipe and will throw.

### Sequences and per-tick callbacks

| Record | Emitted when |
|---|---|
| `SequenceStepStarted` | A step becomes active, including an explicit `thenIdle` interval |
| `SequenceStepFinished` | A step completes, fails or is interrupted |
| `TickCallbackStateChanged` | A named callback is registered or actually changes enabled/removed state |

Wait retries do not emit additional start events or one event per attempt. `SequenceStepFinished`
contains the final outcome, attempt count and inclusive elapsed outer-test ticks. Idle steps have zero attempts. Unlabeled
steps use their declaration source as the event label.

Callback state is one of `registered-enabled`, `registered-disabled`, `enabled`, `disabled`, or
`removed`. Idempotent state operations and attempts to change a removed handle emit nothing. Callback
failures retain their original throwable and assertion position while report messages add the callback
name. Successful per-tick invocations do not emit one event per tick.

### Structure and safety

| Record | Emitted when |
|---|---|
| `MachineFormed` | `assertFormed` succeeds or a watched controller becomes formed |
| `MachineDeformed` | A watched formed controller becomes unformed, including after an observed explosion |
| `MachineExploded` | A watched controller tile disappears, or `assertMachineExploded` succeeds |
| `StructureCheckRan` | The fluent facade calls `checkStructure(...)` |

`MachineFormed.cause` distinguishes a controller already formed at the first poll, a forced assertion check, and formation during a warp.

Explosion events currently use an `UNKNOWN` cause. Do not infer hatch-tier or cable behavior from that value.

### Recipe

| Record | Emitted when |
|---|---|
| `RecipeStarted` | The differ first observes positive progress for a cycle |
| `RecipeProgressed` | Watched progress crosses 25%, 50%, or 75% |
| `RecipeFinished` | The differ observes a completed cycle return to idle or restart |
| `RecipeAborted` | GregTech reports an abort or the watched recipe stops prematurely |
| `TestRecipeInjected` | `withTestRecipe` adds a temporary recipe |
| `TestRecipeRemoved` | Cleanup removes that temporary recipe |

`RecipeAborted.reason` gives the GregTech shutdown key, such as `power_loss`. When the differ infers a premature stop without a shutdown, it reports the observed `CheckRecipeResult` ID or `unknown`.

### Resources and energy

| Record | Emitted when |
|---|---|
| `BusInserted` | A fluent bus insert succeeds |
| `HatchFilled` | A fluent or imperative fluid fill succeeds |
| `ProgrammedCircuitSet` | A circuit is written through a helper |
| `EUSupplyJobRegistered` | Virtual EU supply is scheduled |
| `EUBufferOverflow` | A scheduled job attempts another push while the hatch buffer is already at capacity |

Virtual EU supply directly fills the buffer during simulated ticks. It does not model packet-tier rejection, cable loss, or hatch explosions.

### Maintenance and diagnostics

| Record | Emitted when |
|---|---|
| `MaintenanceIssueAppeared` | A watched controller gains a new maintenance issue during a warp |
| `MaintenanceFixed` | A maintenance helper repairs a controller |
| `PollutionEmitted` | `assertPollutionEmitted` succeeds and records the measured amount |
| `CleanroomEfficiencyChanged` | `assertCleanroomStatus` succeeds and records the observed efficiency |
| `EventOverflow` | The per-test event cap is reached |

An issue that already exists in the pre-warp snapshot does not emit `MaintenanceIssueAppeared`; the event represents a transition.

### Failure

| Record | Emitted when |
|---|---|
| `AssertionFailed` | A started test instance fails from an assertion, exception, or in-test infrastructure failure |
| `IsolationViolation` | Cleanup finds a GregTech tile entity in the protected outer cell margin |

The isolation scanner also adds warnings for non-air blocks outside a placed template's footprint. It does not inspect arbitrary entities, fluids, fake players, world rules, or global registries.

## Differ behavior

The warp differ checks each watched controller immediately before and after the update that advances its recipe. It emits recipe events at the end of the simulated tick if the same controller is still present. This preserves an observed abort even when another tile re-enables the controller later that tick. See `RunRecipeTests.reenableAfterLastTickPowerLoss`.

If a controller disappears or is replaced before the tick ends, the trace omits its recipe events for that tick, including any finish or abort. `runRecipe` fails on controller loss in either case.

- A recipe that begins and finishes between observable snapshots may emit `RecipeFinished` without a preceding `RecipeStarted`.
- A shutdown indicating failure takes precedence over progress, even on the last tick. `GTAdapter.getRecipeShutdownReason` treats a `NONE` shutdown as normal if the completion count advanced since the last active observation.
- If an earlier tile interrupts processing and the controller picks up another recipe during its update, the interruption still records `RecipeAborted`. A progress drop alone does not establish an abort.
- When progress visibly resets for a new cycle and another tile immediately stops it, the trace records `RecipeFinished` followed by `RecipeAborted` at zero progress. Consecutive one-tick recipes have no visible reset, so interrupting the second records only `RecipeAborted`.
- If GregTech counts a one-tick recipe and immediately starts a longer recipe, progress can stay at zero. The change in duration and the increased completion count identify the first finish. In `RunRecipeTests.oneTickThenLongRecipe`, the trace records durations of 1 and 200 ticks in order. `runRecipe` keeps waiting until the second recipe finishes.
- A controller such as the Purification Plant can restart at zero progress on the expected last tick without incrementing its recipe counter. This records a finish for the previous cycle while `runRecipe` keeps waiting for idle.
- Generators such as the Large Steam Turbine can count a cycle every tick with progress staying at zero. The differ records one finish when the machine returns to idle. See `RunRecipeTests.turbineReportsOneFinishWhenIdle`.
- `GTAdapter.reachedRecipeEnd` can infer a finish for uncounted work only across the expected final update. A stop at 199/200 outside that update is an abort unless GregTech counts a completed cycle. See `RunRecipeTests.stopBeforeFinalTick`.
- `GTAdapter.forEachRecipeController` checks a Purification Plant's live links before and after each update. `GTAdapter.isFinalRecipeTick` uses the current plant's progress. A plant one tick ahead can finish a newly linked unit that still shows 2398/2400. The trace records the finish at the unit's position. See `RunRecipeTests.relinkToPlantOneTickAhead`.
- When a unit switches plants between their updates, the trace keeps both observations in order. Two cycles can finish on the same simulated tick, even if a third starts at zero progress. See `RunRecipeTests.relinkBetweenPlantUpdates`, `RunRecipeTests.twoPlantsFinishInOneTick` and `RunRecipeTests.relinkStartsThirdCycleAtZero`.
- If another tile stops and re-enables the plant while the unit stays active, the unit can lose a cycle without an observable abort. Check the [total output](../guide/gtnh-api.md#time-warp) separately.
- Multiple newly broken maintenance flags in one tick produce multiple events in fixed tool order.
- If a watched controller tile disappears, the differ emits `MachineExploded` and, if it was formed, `MachineDeformed`.
- If a different GregTech meta tile replaces the controller during a warp, the differ stops watching that position without emitting a replacement event. `fastForwardTicks` continues. See `RunRecipeTests.replaceControllerDuringWarp`.

## Programmatic access

Use the typed log when an assertion is naturally about history:

```java
@GameTest(template = "ebf")
public static void exactlyOneRecipeFinished(GameTestHelper helper) {
    helper.gtnh()
        .multiblock(helper.pos("controller"))
        .runRecipe();

    long finished = helper.getRecorder()
        .snapshot()
        .stream()
        .filter(RecipeFinished.class::isInstance)
        .count();

    helper.assertEquals(1L, finished);
    helper.succeed();
}
```

`snapshot()` returns an unmodifiable list in emission order. Pattern-match or cast to a concrete record type to read its payload.

## Cost and limits

With recording disabled, `record(...)` returns without evaluating the supplied event factory.

With recording enabled, watched warps pay for controller snapshots and comparisons on each simulated tick. Event objects are created only when a helper emits one or the differ detects a transition.

The cap is 10,000 events per test. The final slot becomes one `EventOverflow` record and later events are dropped.

Compatibility-sensitive warp snapshots are read through `GT5UnofficialAdapter`. Other facade and recipe-scope code also accesses GregTech APIs directly, so GT updates can affect more than the adapter alone.
