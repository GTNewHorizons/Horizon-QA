---
title: Sequences and timing
description: GameTestSequence for ordered steps, delays, and bounded waits without real-time sleeps.
---

# Sequences and timing

Use `GameTestSequence` when an action must happen before the world ticks, or when the next step depends on a change that takes time. Put the action in a one-shot step and the observation in a retryable wait.

## Basic usage

This method assumes a `transfer` template with a working transport path between two labeled inventories. Both start empty. The test should pass as soon as the diamond arrives.

```java
@GameTest(template = "transfer", timeoutTicks = 100)
public static void deliversDiamond(GameTestHelper helper) {
    ItemStack diamond = new ItemStack(Items.diamond);
    helper.assertInventoryCount("destination", diamond, 0);
    helper.startSequence()
        .thenExecuteAtStart(() -> helper.insertItem("source", diamond.copy()))
        .thenWaitUntil("diamond reaches destination", 80,
            () -> helper.assertInventoryCount("destination", diamond, 1))
        .thenSucceed();
}
```

The source receives the item once. Only the destination assertion is retried. Moving the insertion inside the wait could insert another diamond each tick.

### Upgrading older test mods

Tests compiled when `startSequence()` returned `com.gtnewhorizons.horizonqa.internal.GameTestSequence` can still use their existing fluent chains in Minecraft. HQA adds the old method signature at game launch and forwards those steps to the current scheduler. You can update HQA before rebuilding those mods. Both entry points share the same sequence limit, timing and diagnostics.

When recompiling, use `com.gtnewhorizons.horizonqa.api.GameTestSequence` for explicitly typed variables and method parameters. Calls that chain directly from `helper.startSequence()` need no import change. The bridge covers the fluent test API. It does not restore internal runner types or add the old signature to a plain JVM without Mixins.

## Fluent client scenarios

For a client test, `ClientTest.scenario(helper)` creates the test’s single sequence. Use [client and server steps](client-tests.md#server-and-client-operations) to coordinate both threads. See [scoped acceleration](client-tests.md#accelerating-server-state-waits) for long server operations.

## Methods

| Method                                     | Phase | What it does                                  |
|--------------------------------------------|-------|-----------------------------------------------|
| `thenIdle(n)`, `thenIdle(label, n)`         |       | Advance by `n` ticks, optionally naming the interval in reports |
| `thenExecute(Runnable)`                    | END   | Run once at scheduled tick                    |
| `thenExecuteAtStart(Runnable)`             | START | Run once at scheduled tick, before world tick |
| `thenExecuteAtEnd(Runnable)`               | END   | Alias of `thenExecute`                        |
| `thenExecuteFor(n, Runnable)`              | END   | Run every tick for `n` ticks                  |
| `thenExecuteForAtStart(n, Runnable)`       | START | Same, before world tick                       |
| `thenExecuteForAtEnd(n, Runnable)`         | END   | Alias of `thenExecuteFor`                     |
| `thenWaitUntil(Runnable)`                  | END   | Retry while the callback throws `AssertionError` |
| `thenWaitUntil(BooleanSupplier)`           | END   | Retry while the callback returns `false`. The other `Runnable` waits accept this form too |
| `thenWaitUntilAtStart(Runnable)`           | START | Same, before world tick                       |
| `thenWaitUntilAtEnd(Runnable)`             | END   | Alias of `thenWaitUntil`                      |
| `thenWaitUntil(maxTicks, Runnable)`        | END   | Retry assertion failures for at most `maxTicks` |
| `thenWaitUntilAccelerated(label, maxTicks, multiplier, Runnable)` | END | Bounded server-state wait requesting a scoped tick multiplier in CI |
| `thenWaitUntilAtStart(maxTicks, Runnable)` | START | Same, before world tick                       |
| `thenWaitUntilAtEnd(maxTicks, Runnable)`   | END   | Alias of bounded `thenWaitUntil`              |
| `thenSucceed()`                            | END   | Pass the test                                 |
| `thenFail(msg)`                            | END   | Fail the test                                 |

`thenExecuteAsync(label, maxTicks, supplier)` invokes a supplier of `CompletionStage<?>` once at END and waits without blocking. `thenWaitUntilAsync(label, maxTicks, supplier)` retries assertion failures and stages that complete with `false`, keeping at most one operation in flight. Unexpected exceptions preserve their original cause. The budget includes time in flight, and the next step starts only after completion is consumed on the server thread. See [Automated client tests](client-tests.md) for their fluent client authoring surface and advanced use.

## Tick phases

Use `thenExecuteAtStart` to deliver an input before Minecraft processes the world. The default `thenExecute` runs at END, so its assertion sees the result of that same tick.

```mermaid
flowchart TD
    accTitle: START, world, and END phase order
    accDescr: The test registers work before tick one. Each tick runs START actions, world logic, END actions, and then the timeout check.
    Setup["Test body<br/>Before the first tick"] --> Before["START<br/>Advance the clock and<br/>run scheduled actions"]
    Before --> World["World tick<br/>Update blocks and machines"]
    World --> After["END<br/>Run callbacks, polls and sequence steps"]
    After --> Limit["Check the timeout last"]
    Limit -->|Still running| Before
```

For example, a test can put a cell in slot 0 of a machine’s `ioport` and verify that it reaches slot 6 in the same tick.

```java hl_lines="2 3"
helper.startSequence()
    .thenExecuteAtStart(() -> ioport.setInventorySlotContents(0, cell.copy()))
    .thenExecute(() -> {
        helper.assertNull(ioport.getStackInSlot(0));
        helper.assertTrue(ItemStack.areItemStacksEqual(ioport.getStackInSlot(6), cell));
    })
    .thenSucceed();
```

### Phase ordering

Within one scheduled tick, START must come before END. The builder throws `IllegalStateException` if you try to go the other way:

```java
helper.startSequence()
    .thenExecute(assertion)
    .thenExecuteAtStart(stimulus);  // throws: START cannot follow END in the same tick
```

Use `thenIdle(1)` to push the START event to the next tick:

```java
helper.startSequence()
    .thenExecute(assertion)
    .thenIdle(1)
    .thenExecuteAtStart(nextStimulus);
```

## Setup code and `startSequence`

The test body runs immediately when the test starts, before the first counted tick. If an interactive command starts the test midway through a server tick, callbacks and sequences wait for the next full tick. A leading `thenExecuteAtStart` runs at START of tick 1, and a leading `thenExecute` runs at END of tick 1. Structural setup usually belongs before `startSequence()` so the sequence can focus on stimulus and assertions:

```java
@GameTest(template = "stone_platform")
public static void example(GameTestHelper helper) {
    helper.setBlock(0, 1, 0, Blocks.chest);
    helper.startSequence()
        .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.chest, 0, 1, 0))
        .thenSucceed();
}
```

## `thenIdle` counts ticks, not gaps

Ticks are author-facing and 1-based. `thenIdle(1)` advances one counted tick from the current sequence point; between two events, that means the next event lands on the next tick.

END-phase sequence actions scheduled on the timeout boundary are evaluated before the test is marked timed out. For example, `thenIdle(40).thenSucceed()` passes at END of tick 40 with `timeoutTicks = 40`.

START-phase actions after an initial idle run before the next world tick after that many ticks have elapsed. For example, `thenIdle(40).thenExecuteAtStart(...)` targets START of tick 41, so it is outside a `timeoutTicks = 40` window.

## Assertions inside thenExecute

Throw any `AssertionError` subclass. It propagates through the sequence and fails the test with the usual
position and throwable type. Reports add the active step number, label, kind, phase, and declaration
source without wrapping or replacing that original failure.

## Prefer state polling over fixed delays

```java
.thenWaitUntil(500, () -> gtnh.assertMachineFormed(controller))
```

is more reliable than `thenIdle(fixedRecipeLength)`. See [Design principle 4](../contributing/principles.md).

A wait also accepts a true/false condition and continues once it returns `true`. Prefer an assertion when the failure needs explaining, because a timeout reports the last assertion message.

```java
.thenWaitUntil("machine starts", 40, () -> ebf.isProcessing())
```

A one-line lambda that returns a boolean is such a condition. `() -> list.remove(item)` waits until something is removed. Use a block, `() -> { list.remove(item); }`, to ignore the result. Try `horizonqaexamples:SequencePhaseTests.waitsForTrueCondition`.

Wait steps retry only `AssertionError`, which includes Horizon-QA assertion failures. A runtime exception or another error fails the test immediately instead of being treated as a condition that may become true later.

Bounded waits attempt their condition once per matching phase, including both their first and final scheduled ticks. If the final attempt still throws an assertion, the test fails immediately with the step number, declaration callsite, attempt count, and latest assertion message. When the condition succeeds, the sequence continues immediately at the next legal phase. Add an explicit `thenIdle(...)` when a test intentionally needs fixed spacing or a minimum observation period; an idle following a wait is measured from the tick when that wait actually completes.

Optional labels make failure output easier to scan:

```java
helper.startSequence()
    .thenWaitUntil("network becomes active", 100, () -> assertNetworkActive(controller))
    .thenExecute("install encoded pattern", () -> installPattern(pattern))
    .thenWaitUntil("crafted output reaches storage", 260, () -> assertStored(output))
    .thenSucceed();
```

Unlabeled steps are still identified automatically by their sequence index and source file line.

## Step events and failure context

The [timing reports](../reference/reports.md#wall-time-measurement-and-progress) measure every declared step, including `thenIdle` and time spent waiting for queued work. Timing begins when a step becomes active.

With event recording enabled, a step emits one `SequenceStepStarted` event when it becomes active and one
`SequenceStepFinished` event when it completes, fails or is interrupted. A wait that retries for many ticks still emits
only that single pair. Its finish event retains the total attempt count and elapsed outer-test ticks as
structured fields, while its human-readable summary omits timing for immediate steps and shows only the
elapsed ticks when the counts are equal. Pending steps that never start do not emit a start event.

Use labels for stable, readable automation output. An unlabeled event falls back to its declaration
source. Event lines are included in JUnit `<system-out>`, each status JSON test's optional `output` array,
and failed-case console tails when event recording is enabled. Horizon-QA deliberately does not emit an
event for every wait attempt.

The examples mod's optional
[`simpleFail`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/BasicTests.java)
case is a runnable demonstration of labelled sequence failure output.

## Interaction with warp

`runRecipe` and `fastForwardTicks` advance the event recorder clock, not the sequence scheduler. The two clocks are independent. When reading timing logs, check which clock an event came from before drawing conclusions.

## Choosing the right tool

|                    | Use when                                                   |
|--------------------|------------------------------------------------------------|
| `onEachTick`       | Something must hold true on every tick or during a scoped window |
| `GameTestSequence` | Server steps need to happen in order with bounded waits or phase-specific actions |
| `ClientScenario` | Client input and assertions need to be mixed with server steps on the same sequence |
| `succeedWhen`      | Waiting for a single condition to become true              |
