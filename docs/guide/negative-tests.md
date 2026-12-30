---
title: Negative assertions
description: Detect forbidden states throughout a test or during one phase of a longer sequence.
---

# Negative assertions

A machine can form for a tick and break again before the final assertion. To catch that regression, check the forbidden state at every END phase in a bounded window. A change that occurs and reverses between observations requires a more specific signal, such as a [recorded event](../reference/events.md).

## Check every tick with `assertNeverForms` { #core-pattern }

Run this method with the [examples furnace fixture](../contributing/examples-mod.md#run-a-server-example).

```java title="GTNHExampleTests.java" hl_lines="4"
@GameTest(template = "ebf_no_coils", timeoutTicks = 60)
public static void doesNotFormWithoutCoils(GameTestHelper helper) {
    Multiblock ebf = helper.gtnh().multiblock(helper.pos("controller"));
    ebf.assertNeverForms("EBF formed without coils");
}
```

`assertNeverForms` forces a structure check immediately. This refreshes the controller’s `mMachine` flag, which can still reflect a previously valid exported layout. HQA then checks the controller at every END phase and succeeds only after the final check.

The equivalent explicit pattern starts with the same forced check.

```java
ebf.assertNotFormed("EBF formed without coils");
helper.onEachTick("EBF remains unformed", () ->
    helper.assertFalse(ebf.isFormed(), "EBF formed without coils"));
helper.succeedAtTimeout();
```

| Call                               | Role                                                                     |
|------------------------------------|--------------------------------------------------------------------------|
| `onEachTick(String, Runnable)`     | Registers a named, enabled callback and returns its `TickCallbackHandle` |
| `assertFalse(ebf.isFormed(), ...)` | Fails immediately on the tick where the machine forms                    |
| `succeedAtTimeout()`               | Passes at the END of the final allowed tick if nothing failed            |

A transient formation fails on the first tick that observes it, including the final allowed tick.

## When to use `succeedWhen` instead

Use `succeedWhen` to finish as soon as a condition becomes true. This example waits for a redstone block at the `signal` label.

```java
TestPos signal = helper.absolute("signal");
helper.succeedWhen(() ->
    helper.getWorld().getBlock(signal.x(), signal.y(), signal.z()) == Blocks.redstone_block);
```

A single successful observation ends this test. Use `onEachTick` with `succeedAtTimeout` when the condition must hold throughout the window.

## Continuous invariants

Combine checks in one callback when they share an observation window.

```java
helper.onEachTick("EBF remains idle and unformed", () -> {
    helper.assertFalse(ebf.isFormed(), "Incomplete EBF formed");
    helper.assertFalse(ebf.isProcessing(), "Incomplete EBF started processing");
});
helper.succeedAtTimeout();
```

## Scoped sequence windows

Use `onEachTickDisabled` when an invariant applies to only part of a sequence and its observation window
begins later. This example assumes the mod supplies `ioport`, `targetCell` and `assertActive`. The one-tick boundary lets a START action follow an END wait.

```java
TickCallbackHandle emptyNetworkKeepsCell = helper.onEachTickDisabled(
    "empty network keeps cell in input",
    () -> {
        helper.assertNotNull(ioport.getStackInSlot(0), "Cell should stay in input");
        helper.assertNull(ioport.getStackInSlot(6), "Cell should not move to output");
    });

helper.startSequence()
    .thenWaitUntilAtEnd("IO port network activates", () -> assertActive(ioport))
    .thenIdle(1)
    .thenExecuteAtStart(() -> {
        ioport.setInventorySlotContents(0, targetCell);
        emptyNetworkKeepsCell.enable();
    })
    .thenIdle(5)
    .thenExecute("finish empty-network observation window", emptyNetworkKeepsCell::remove)
    .thenSucceed();
```

`disable()` pauses the callback and `enable()` resumes it. `remove()` is permanent; later enable or
disable calls have no effect. All three operations are safe to call repeatedly or from a per-tick
callback itself. Registration and actual state changes are event-log entries; repeated no-op calls do
not add entries. If the callback throws, failure output includes its name without replacing the original
exception or assertion position.

Per-tick callbacks run at END before END-phase sequence actions. An enable or disable from a START
action therefore affects the callback later in that same tick. An END action that disables or removes
the handle runs after that tick's callback and affects subsequent ticks.

## Sequences vs. polling

For staged scenarios such as "insert items, then assert no recipe for 40 ticks, then supply EU", combine
a scoped tick callback with [Sequences and timing](sequences.md) instead of maintaining manual tick
counters inside `onEachTick`. Sequences make the ordering and timeout behavior explicit.

## Design alignment

Negative tests implement [Design principle 5, "Negative tests are load-bearing"](../contributing/principles.md). Also see [Principle 4, "Wait on state, not ticks"](../contributing/principles.md): tick counts on `@GameTest` are **timeouts**, never recipe-duration proxies.
