---
title: Core helper API
description: Task-oriented map of GameTestHelper coordinates, completion, assertions, world fixtures, inventories, entities, and diagnostics.
---

# Core helper API

`GameTestHelper` is passed to every `@GameTest` method. This page maps common tasks to method families. It is intentionally shorter than the generated [Javadoc](https://www.gtnewhorizons.com/Horizon-QA/javadoc/com/gtnewhorizons/horizonqa/api/GameTestHelper.html), which remains the source for every overload and parameter.

## Coordinates

| Method | Result |
|---|---|
| `pos(String label)` | Rotation-aware, test-local position from the structure template |
| `absolute(int x, int y, int z)` | World position for a raw test-local coordinate |
| `absolute(TestPos pos)` | World position for a test-local `TestPos` |
| `absolute(String label)` | World position for a rotation-aware template label |
| `getOriginX/Y/Z()` | Absolute origin of the current test cell |

Coordinate-based helper methods consistently accept raw test-local coordinates, a test-local `TestPos`, or a structure label. Range-based entity helpers accept either two `TestPos` values or two labels. Label overloads resolve rotation before delegating, so assertion failures retain the same world position as their raw-coordinate counterparts.

Use `pos("label")` when a position must be stored or passed to another API. Use `absolute(...)` only when calling a Minecraft or mod API that explicitly expects world coordinates.

## Completion and scheduling

| Method | Use |
|---|---|
| `succeed()` | Pass immediately after synchronous assertions |
| `succeedWhen(BooleanSupplier)` | Poll at END. A predicate still false at the deadline fails the case |
| `succeedAtTimeout()` | Pass only after the full timeout window, usually for negative invariants |
| `assumeTrue(boolean, String)` | Skip immediately when a runtime precondition is false |
| `assumeFalse(boolean, String)` | Skip immediately when a runtime precondition is true |
| `TickCallbackHandle onEachTick(String, Runnable)` | Register a named, initially enabled invariant or observer |
| `TickCallbackHandle onEachTickDisabled(String, Runnable)` | Register a named callback for a later sequence window |
| `startSequence()` | Build one ordered sequence of START/END actions and waits. [Older compiled chains](../guide/sequences.md#upgrading-older-test-mods) use the same scheduler |
| `afterTest(Runnable)` | Register cleanup that runs on pass, skip, failure, timeout, or error, in reverse registration order |
| `afterTestAsync(int, Supplier<? extends CompletionStage<?>>)` | Register bounded asynchronous teardown before ordinary cleanup |
| `hasFailed()` | Check on the server thread if execution or a previous cleanup has failed or timed out |
| `getTestId()` | Obtain the selected test id including its parameter case suffix |
| `artifact(String)` | Get the path for a [file the test keeps](../guide/writing-tests.md#keeping-files-from-a-test) |
| `recordDiagnostic(String)` | Append a report line from the server test thread |

For [client scenarios](../guide/client-tests.md), `ClientTest.scenario(helper)` creates the sequence and attaches one session. Register client-thread cleanup with `scenario.afterTest(c -> ...)`. Independent `helper.afterTestAsync(...)` callbacks can coexist with that session.

Asynchronous callbacks run one at a time in reverse registration order. Each budget starts when its callback is invoked. Failure or timeout marks the case as an infrastructure error and the runner still attempts the remaining callbacks, then ordinary cleanup. A timeout ends only the wait, leaving the stage's lifetime to its owner. During shutdown the runner invokes remaining callbacks but cannot wait for new ticks.

See [Sequences and timing](../guide/sequences.md) for phase ordering and bounded waits.

A failed assumption aborts the current method or callback and records its message as the skip reason. Cleanup registered with `afterTest` still runs. Use holder-level `requiredMods` for optional class dependencies that must be checked before class loading; use assumptions for runtime state such as configuration, registrations, or capabilities that discovery cannot know.

`onEachTick` and `onEachTickDisabled` require a non-blank diagnostic name. Callback failures retain their original throwable and
position while reports identify the named callback. Call `disable()` to pause the callback, `enable()` to
resume it, or `remove()` to unregister it permanently. These operations are idempotent; enabling or
disabling a removed handle has no effect. Actual registration and state changes appear in the test event
log. See [Scoped sequence windows](../guide/negative-tests.md#scoped-sequence-windows).

## Client scenarios

Use `ClientTest.scenario(helper)` for an ordered client scenario backed by this helper's sequence and cleanup lifecycle.
See the [client API reference](client-api.md) for methods and observation contexts, and the [client test guide](../guide/client-tests.md) for authoring, input, windows and runnable examples.

## General assertions

The helper includes familiar assertion families:

- `assertTrue`, `assertFalse`, `assertNull`, and `assertNotNull`
- `assertEquals` and `assertNotEquals` for objects, integers, and floating-point values with a delta
- `assertItemEqual` for exact `ItemStack` equality, including item ID, damage, stack size, and NBT
- `assertSame`, `assertNotSame`, and `assertInstanceOf`
- `assertThrows`
- `assertIterableEquals`
- `assertLinesMatch` for exact lines, regular expressions, and skip directives
- `fail`

Prefer overloads with a useful message when the default output does not explain the expected and observed state.

Use `assertItemEqual(expected, actual)` when every part of an item stack matters. A mismatch prints the item registry ID, damage, stack size, and NBT for both stacks, or `null` when either value is absent:

```java
helper.assertItemEqual(expectedOutput, outputBus.getStackInSlot(0),
    "Crafting output mismatch");
```

The examples mod includes a focused [`itemStackEqualityIncludesNbt`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/HelperApiTests.java) runnable case.

## Blocks and tile entities

| Task | Methods |
|---|---|
| Place or remove blocks | `setBlock`, `destroyBlock` |
| Assert block and metadata | `assertBlockPresent`, `assertBlockAbsent` |
| Find a tile entity | `assertTileEntityPresent` |
| Read or update tile NBT | `getTileNBT`, `setTile`, `assertTileNBT`, `assertTileNBTPath` |

All coordinates in these methods are test-local.

## Inventories and fluids

| Task | Methods |
|---|---|
| Insert or extract an item | `insertItem`, `extractItem` |
| Count items | `countItems` |
| Set up or clear a specific slot | `setSlot`, `clearSlot` |
| Assert inventory contents | `assertInventoryContains`, `assertInventoryCount`, `assertInventoryEmpty`, `assertSlot` |
| Insert or inspect fluid | `insertFluid`, `assertFluidTank`, `assertFluidTankEmpty` |

`countItems` and `assertInventoryCount` sum matching item, damage, and NBT across every slot while ignoring the template stack size. Exact counts may be zero. `setSlot` and `clearSlot` bypass normal sided insertion and extraction rules for fixture setup and mark the inventory dirty after mutation.

On a mismatch, `assertInventoryCount` attaches a `FailureDiagnostic` to the `GameTestAssertException`. Pass the label directly to preserve it in [the JSON report](reports.md#exact-inventory-counts). The `TestPos` and coordinate overloads report the test-local position. A bounded sequence wait that times out exposes the last assertion's diagnostic. `GameTestAssertException.diagnostic()` and `CaseResult.diagnostic()` return `null` when the reported failure supplied no structured facts.

When a test already has an `IInventory`, the corresponding low-level operations are `InventoryHelper.count`, `InventoryHelper.setSlot`, and `InventoryHelper.clearSlot`.

`assertInventoryContains` honors the expected `ItemStack` size as a minimum. The fluent GregTech `Bus.assertContains(ItemStack)` and `BusGroup.assertContains(ItemStack)` match item, damage and NBT and treat the size as a minimum over all their slots. `Bus.assertNotContains(ItemStack)` ignores the size, so any amount fails. Use `ItemMatcher.of(stack).count(n)` for a minimum in one matching slot or `assertInventoryCount` for an exact inventory total.

## Entities and players

| Task | Methods |
|---|---|
| Query entities | `getEntities` |
| Assert presence, absence, or count | `assertEntityPresent`, `assertEntityAbsent`, `assertEntityCount` |
| Spawn an entity | `spawnEntity` |
| Inspect entity NBT | `getEntityNBT`, `assertEntityNBT`, `assertEntityNBTPath` |
| Simulate player interaction | `spawnFakePlayer`, `simulateRightClick`, `simulateLeftClick` |

Entity positions and bounding boxes are test-local. Each `spawnFakePlayer` call returns a new player with an empty inventory. Keep it within the test boundary.

## Redstone and world controls

- `setRedstoneInput`, `pulseRedstone`, and `assertRedstonePower`
- `disableRandomTicks` stops crop growth, leaf decay and other random block ticks. Scheduled block updates still run
- `fixWorldTime` sets the time and stops the daylight cycle
- `setWeather` changes `World.isRaining()` and `World.isThundering()` immediately
- `getWorld()` for an operation not covered by the helper

These three controls affect every test running at the same time, so [give such tests their own batch](../concepts/fixtures-and-isolation.md#spatial-separation-and-global-state). Cleanup restores the original state.

When using `getWorld()`, convert a local position exactly once with `helper.absolute(...)`.

## Diagnostics and GTNH

Elapsed time is measured automatically by the runner and sequence. No per-test stopwatch is needed. The JSON report includes total, execution, cleanup and step measurements. JUnit reports elapsed suite and case times. The client scenario records each operation and execution side automatically. See [timing reports](reports.md#wall-time-measurement-and-progress).

`getRecorder()` returns the typed per-test event log. Use it when an assertion naturally depends on history, such as the number of completed recipes.

`gtnh()` returns `GTNHGameTestHelper`, which adds multiblock, hatch, EU supply, time-warp, maintenance, and temporary recipe helpers. See [GTNH multiblock API](../guide/gtnh-api.md). Use `gtnh().construct(controller)` to [generate a GT fixture](../guide/gtnh-api.md#generate-a-gt-fixture) in an empty authoring test.
