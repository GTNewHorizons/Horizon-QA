---
title: Execution model
description: Interactive and reported execution, batch ordering, concurrency, server tick phases, and GregTech time-warp.
---

# Execution model

Horizon-QA has one test-instance model and two orchestration paths. Understanding the difference prevents local runs from accidentally exercising a different lifecycle than CI.

## Interactive and reported execution

| Path | Best for | Orchestration | Output |
|---|---|---|---|
| Interactive commands | Local authoring and visual inspection | Launch the selected tests directly | Cells, logs, and client overlays |
| Automatic execution | CI or unattended server runs | Select, group, and run a reported run after startup | JUnit XML, status JSON, console summary, optional process exit |
| Manually reported commands | Local or controlled reported runs | Start a reported run without startup autorun | The same reports, while the server normally remains available |

The [mode defaults and overrides](../reference/jvm-flags.md#horizonqamode) determine which paths are available. For example, `ci` with `autoRun=false` waits for a command but still uses reported execution. A startup run under `interactive` with `autoRun=true` also uses the reported path.

## Batches and concurrency

The `batch` attribute applies only to automatic and manually reported execution.

The reported runner groups cases by batch name and processes the names in lexicographic order. The empty default batch comes first. Within a batch, it sorts by base test ID and then by parameter row order.

1. Run matching `@BeforeBatch` hooks until setup completes or the first hook fails.
2. Reserve space for the batch. On an ordinary dedicated server, prepare the fixtures and start the cases together. They take turns on the same server thread. Integrated client and multiplayer runs prepare and execute one case at a time, waiting for cleanup before the next fixture.
3. Attempt every matching `@AfterBatch` hook once after the batch finishes or aborts, provided setup began. This includes failed setup and reported-run shutdown.

A failed before-hook blocks the batch. A failed after-hook produces an infrastructure issue and the runner still attempts later after-hooks.

Batch names are global across all discovered holders. Prefer a mod-prefixed value such as `mymod_assembler` when collisions are possible.

!!! important "Interactive commands bypass batch lifecycle"

    Normal interactive `/horizonqa run`, `runall`, and `runfailed` commands launch their selected tests directly. They do not group or order tests by `batch`, and they do not invoke batch hooks.

Use `-Dhorizonqa.mode=ci -Dhorizonqa.autoRun=false` and a command-started reported run when you need to reproduce batch ordering and hooks locally.

## Shared state during concurrent tests

Ordinary dedicated-server tests in one reported batch tick concurrently on the same server thread. Different cells separate their fixtures in space, but they do not separate world-wide or process-wide state.

The rules for shared mutations, batch separation, and cleanup are detailed in [Fixtures, coordinates, and isolation](fixtures-and-isolation.md#spatial-separation-and-global-state).

## Normal test ticks

A normal test tick has two framework phases around Minecraft world logic:

1. START callbacks and START sequence actions run.
2. Minecraft world logic runs.
3. END callbacks, polling, END sequence actions, and timeout checks run.

`GameTestSequence` methods default to END so assertions normally observe the world after it has ticked. START variants are useful when an input must be visible to a machine during that same world tick.

The test body itself runs before the first counted tick. Timeout is evaluated after the END phase of the final allowed tick, so END actions scheduled at `timeoutTicks` still run before timeout is reported.

In `ci` mode, `horizonqa.turbo` may increase how many complete server ticks run per normal wall-clock tick slot while a
reported run is active. It does not change the phase ordering or omit tick bodies. The normal cadence resumes when the
run finishes. See [JVM properties](../reference/jvm-flags.md#runtime-behavior-overrides) for its range and wall-clock
caveat.

See [Sequences and timing](../guide/sequences.md) for scheduling, bounded waits, and phase-ordering rules.

## GregTech time-warp

GregTech time-warp is a synchronous inner loop inside a test method. It force-ticks `IGregTechTileEntity` instances in a bounded region without waiting for normal 20 TPS progression.

Time-warp:

- processes registered virtual EU jobs,
- ticks matching GregTech tile entities in deterministic position order,
- optionally compares watched controller state after each simulated tick,
- advances the event recorder's logical clock.

It does not:

- advance global server time,
- tick normal entities or vanilla tile entities,
- advance the outer `GameTestSequence` scheduler,
- simulate cables, packet loss, or every Minecraft subsystem.

The sequence scheduler and time-warp therefore use different loops. A long warp can advance event timestamps by hundreds of logical ticks while the outer test remains on the same server tick.

Use [GTNH multiblock API](../guide/gtnh-api.md) for `runRecipe`, `runUntilMachineIdle`, watched controllers, virtual EU supply, and warp-range limits.

## Reading the clocks

A recipe can finish after 451 simulated warp ticks while the case reports `ticks: 0`. The warp ran inside the initial method, before the next server tick. The [event log](../reference/events.md#line-format-and-clock) includes the warp, the case tick count tracks the outer scheduler, and [wall time](../reference/reports.md#wall-time-measurement-and-progress) measures elapsed real time.

## Choosing the path

| Goal | Use |
|---|---|
| Iterate on one failing fixture with overlays | Interactive `run` or `runthis` |
| Inspect a namespace, holder, or subsystem visually | Interactive `runall <selector>` |
| Verify batch hooks or batch ordering locally | Manually reported execution |
| Produce CI artifacts and a stable exit code | Automatic `ci` execution |
