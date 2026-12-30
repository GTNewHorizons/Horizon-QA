---
title: Write a client test
description: Drive a real Minecraft client, wait for a screen, save a screenshot and verify the resulting state.
---

# Write a client test

Use an automated client when the assertion depends on a screen, player input or rendering. This example opens the creative inventory, saves a screenshot and verifies that Escape closes the screen.

For a person controlling the game, [open a manual lab](manual-labs.md). For two independent players, [run a multiplayer scenario](multiplayer.md).

## Before you start

- Set up a [development mod](../getting-started/mod-setup.md) with a working client task. The [portable launcher](client-tools.md) needs JDK 17+ and Python 3.9+ on Linux or Windows. Minecraft uses the Java version selected by its RFG task.
- Provide a working graphics context. Linux CI uses Xvfb, Mesa software OpenGL and `xrandr` from `x11-xserver-utils` for LWJGL 2 display detection. Keep the window rendering during the run.
- Put imports of Minecraft client classes in a `clientOnly = true` holder. Dedicated servers filter out that holder before class loading. Integrated runs can also select common tests by their original IDs.

## Write a client scenario

Save `InventoryClientTests.java` in the development sources and adapt `com.example.mymod` and `mymod` to your project.

```java title="InventoryClientTests.java" hl_lines="11 20-22"
package com.example.mymod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainerCreative;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;

@GameTestHolder(value = "mymod", clientOnly = true)
public final class InventoryClientTests {
    @GameTest(timeoutTicks = 400)
    public static void opensAndClosesInventory(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .client("open inventory", c -> {
                Minecraft mc = Minecraft.getMinecraft();
                mc.displayGuiScreen(new GuiContainerCreative(mc.thePlayer));
            })
            .awaitScreen(GuiContainerCreative.class)
            .capture("inventory")
            .escape()
            .awaitClient("inventory closed", c -> {
                if (c.screen() != null) throw new AssertionError("Screen is still open");
            })
            .succeed();
    }
}
```

This test needs no structure resource. Opening the vanilla screen directly makes a small framework smoke test. For a product scenario, enter your own screen through normal gameplay and assert the resulting state.

Scenario methods register deferred steps on the existing server-owned `GameTestSequence`. Building the chain does not perform input. Each test can start only one sequence. Calling `helper.startSequence()` again after creating a scenario throws immediately. Finish registration with `succeed()`.

## Run the scenario

From the Horizon-QA repository root, run the bundled example.

```sh
./gradlew -p scripts/client-tests runClientTests \
    --project-root "$PWD" --client-task :examples:runClient --selection-mode exact \
    --tests horizonqaexamples:InventoryClientTests.opensAndClosesInventory
```

From your own mod root, use the [unpacked tools](client-tools.md#launch-from-a-consumer-project) and a new report directory.

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runClientTests \
    --project-root "$PWD" --client-task :runClient --selection-mode exact \
    --tests mymod:InventoryClientTests.opensAndClosesInventory \
    --report-dir "$PWD/build/horizonqa/client-inventory"
```

For an SDL-based lwjgl3ify runtime, choose the corresponding task, such as `:runClient17`. The main window does not require Offscreen.

Look for `exitCode` of `0` in `launch-result.json`, a passed case in `horizonqa-result.json` and `inventory.png` in `artifacts/mymod_InventoryClientTests.opensAndClosesInventory/`. A crash before HQA starts can leave only the launch result and log. Choose a new directory before rerunning, or omit `--report-dir` for automatic allocation.

## Server and client operations

Build the chain in the server test method. Each callback runs later, on the thread that owns the state it reads.

| Step | Where it runs | Use it for |
|---|---|---|
| `server`, `awaitServer` | Server END | Set up a fixture or verify a change to the world |
| `client`, `awaitClient` | Client END | Open a screen or check a widget |
| `async`, `awaitAsync` | Begin on the server | Return a completion stage for queued work |
| `afterTest` on the scenario | Client | Restore state on the client thread |

The following pattern assumes your mod provides `MyScreen`, `DetailsScreen`, the target lookup and cleanup function. The fixture must include the `marker` label.

```java
@GameTestHolder(value = "mymod", clientOnly = true)
public final class ScreenTests {
    @GameTest(template = "screen_fixture", timeoutTicks = 400)
    public static void openAndReturn(GameTestHelper helper) {
        ClientTarget next = ClientTarget.of("details.next", window -> findNextButton(window));
        ClientTest.scenario(helper)
            .server("prepare server fixture", () -> {
                helper.setBlock("marker", Blocks.gold_block);
            })
            .afterTest(c -> removeTestOwnedClientState())
            .client("open fixture screen", c -> {
                Minecraft.getMinecraft().displayGuiScreen(new MyScreen());
            })
            .click(next)
            .awaitScreen(DetailsScreen.class)
            .capture("details")
            .escape()
            .server("verify server state", () -> {
                helper.assertBlockPresent(Blocks.gold_block, "marker");
            })
            .succeed();
    }
}
```

`ClientScenario`, `ClientTarget` and `ClientTest` live in `com.gtnewhorizons.horizonqa.api.client`. Custom `client` actions execute at client END, and completion is consumed at server END. `server` actions execute on the server at END. Do not capture live server worlds or tile entities in a client action. Pass immutable values between the two sides and perform server assertions in `server` or `awaitServer`.

See the [client API reference](../reference/client-api.md#scenario-methods) for these method contracts.

### Budgets and step descriptions

Client operations and assertion waits default to **100 test ticks per step**. The test's `@GameTest(timeoutTicks = ...)` still bounds the whole scenario. Native operations generate descriptions from the action and target name.

```java
ClientTest.scenario(helper)
    .defaultTimeoutTicks(80)
    .step("save the edited recipe")
    .withinTicks(160)
    .click(save)
    .awaitClient("confirmation is visible", c -> assertConfirmation(c))
    .succeed();
```

`step(label)` overrides only the next step's description, including an explicit custom label. `withinTicks(n)` overrides only the next bounded step's budget. In this example the click has 160 ticks, and the assertion returns to the 80-tick default. Budgets must be positive. A synchronous `server` action has no tick budget, so placing `withinTicks` before it is rejected. Consume pending options before `succeed()`.

### Waiting a fixed number of ticks

Use `waitTicks(n)` when the interval itself matters. For example, `ClientInputTests.probeStaysOpenAcrossServerTicks` checks the same screen before and after a measured interval.

```java
scenario.awaitScreen(Probe.class)
    .step("keep the probe open for five server ticks")
    .waitTicks(5)
    .client("check the probe", client -> client.screen(Probe.class))
    .succeed();
```

The [sequence](sequences.md) counts simulated server ticks from the preceding step's completion. The client continues rendering independently. The interval must be positive and counts toward the whole-test timeout. It has no separate step budget, so `withinTicks` before `waitTicks` is rejected.

If `waitTicks(5)` starts at tick 10, the next step can run at tick 15. The [report](../reference/reports.md#wall-time-measurement-and-progress) counts both endpoints in `simulationTicks`, so this interval appears as 6 ticks.

For readiness, use `awaitScreen`, `awaitClient` or `awaitServer` to check the actual state. A fixed interval cannot guarantee that a screen rendered or a machine finished.

### Accelerating server-state waits

Use an explicitly accelerated wait for long server-owned work such as construction or smelting:

```java
scenario.withinTicks(1200)
    .awaitServerAccelerated("construction completed", 10, () -> assertConstructionComplete())
    .awaitClient("completed module visible", c -> assertModuleVisible(c))
    .capture("completed");
```

The multiplier is between 1 and 100, bounded by `HorizonQAProperties.MAX_TURBO_MULTIPLIER`. It requests that many full server ticks per normal server-loop iteration while the assertion is pending. World simulation, mod lifecycle callbacks and server test callbacks all run normally for each tick. It does not skip construction, change world time directly or accelerate client rendering. Actual speed depends on server workload.

The assertion runs at server END and must only observe server state. Do not queue client operations or wait for client synchronization inside it. Follow it with a normal client wait to observe the result on screen. The step budget and whole-test timeout still count simulated server ticks, so size them for the real gameplay duration.

The request belongs to the currently running sequence step. Success, failure, timeout, cancellation and cleanup remove its effect. The server loop checks the effective rate after every full tick before continuing its burst. Subsequent input and render steps run at the normal rate. If multiple tests share a server, acceleration is limited by the slowest active test, including cleanup. Ordinary scenarios remain at 1x.

Scoped acceleration applies to CI batches. Keep the global `horizonqa.turbo=1` for client launches. Dedicated-server batches may still use global turbo, which takes precedence over individual step requests.

### Custom asynchronous operations

Use `client` and `awaitClient` for client observations and assertions. Use `async` when an operation already returns a completion stage or needs a specialized composition:

```java
scenario.async("verify a rejected input", c -> c.useHeldItem().handle((ignored, error) -> {
    assertExpectedRejection(error);
    return null;
}));
scenario.awaitAsync("external result is available", c -> checkExternalResultAsync());
```

The `async` and `awaitAsync` callbacks themselves begin on the **server thread**. Queue client work through the supplied `ClientTest`, such as `c.run(...)` or its input methods. Do not read Minecraft client state directly in these callbacks.

`run(Consumer<ClientTest>)` returns `CompletableFuture<Void>` and queues work at client END. Its completion is consumed by the sequence on server END.

See the [client API reference](../reference/client-api.md#low-level-main-window-operations) for these method contracts.

Click once, then wait for the resulting state in a separate step. Async waits retry only completed `AssertionError`s. An operation still in flight is never resubmitted. Unexpected exceptions fail with their original cause. Step budgets include time spent waiting for client work. Never block either game thread with `join`, `get`, sleeps, or manual polling loops. Completion callbacks run on their completing thread, so use another sequence step for server work.

## Input and rendering

[Resolve a live target](client-input.md#targets-that-follow-the-live-gui){ #targets-that-follow-the-live-gui }, dispatch the gesture once and wait for an observable result in a separate step. Choose the [input guide](client-input.md) section for your action.

- [Click a control](client-input.md#click-a-control) or [send a key](client-input.md#sending-a-single-key){ #sending-a-single-key }.
- [Drag from a live target](client-input.md#dragging-from-a-live-target){ #dragging-from-a-live-target } or [scroll it](client-input.md#scrolling-a-live-target){ #scrolling-a-live-target }.
- [Use a held item](client-input.md#using-an-item-from-the-world){ #using-an-item-from-the-world }.
- [Resize the game window](client-input.md#resize-the-game-window) or [capture a frame](client-input.md#capture-a-frame).

## Automated session behavior

### World and startup

The supervisor sets `horizonqa.client=true` and `horizonqa.mode=ci` on the client. A direct RFG launch needs a separate `--mcJvmArgs` for each property. An explicit void world, disabled autorun or shutdown, or global turbo other than 1 is rejected. An empty selection fails even with `allowNoTests=true`.

After Forge finishes loading, the client starts a fresh, flat creative save named `horizonqa-<UUID>` with seed 0 under the `normal` world profile. Bootstrap works with custom menus and leaves registered dimensions on their ordinary startup path. The first test starts after the first world frame renders. Scenarios run serially in the same world, with cleanup before the next fixture. Direct launches retain the save. The [supervisor](client-tools.md#storage-and-retention) normally removes it.

### Display and controls

HQA requests GUI scale 1 and restores the original scale on orderly shutdown. Use the actual screen dimensions for targets. World ticks continue in menus and while the window is inactive. HQA suppresses automatic focus-loss pause and native cursor grabbing. A minimized window can still stop rendering. For focus-sensitive widgets under Xvfb, check focus and the window manager.

Physical keyboard and mouse events are filtered from game input during automation. Synthetic events still use normal game handlers. Operating system shortcuts and window controls remain available.

### Audio and mobs

The isolated launcher sets master volume to 50% and music and weather to 0%. Automatic sessions mute effective playback from startup. Enable configured volumes with `--gradle-argument=--mcJvmArgs=-Dhorizonqa.client.sound=true` or, for a direct launch, `--mcJvmArgs=-Dhorizonqa.client.sound=true`. Scenario `sound(true)` and `sound(false)` override playback until teardown. Muting stops current sounds. Saved options retain configured levels.

By default, the scratch world blocks natural spawning and rejects living mobs from world generation, spawners, direct spawns and mods in all dimensions. Template entities and `helper.spawnEntity` still work, as do players, items and vehicles. Use `mobs(true)` to allow other sources. `mobs(false)` removes existing mobs in loaded dimensions and blocks new ones. Each integrated case restores that default after cleanup, even if it failed or never opened a client session.

## Failure and cleanup

Existing JUnit XML and status JSON include the scenario, labeled step, tick budget, original exception stack, last screen and artifact paths. A client update/render exception remains the primary failure. If no completed frame exists after that exception, capture is skipped with a diagnostic instead of presenting a partial frame as valid evidence.

### Unexpected menus and crashes

A request to open Minecraft's pause menu records the caller stack, previous screen, stored and reported pause state, display activity, logical game focus, focus-pause setting and GUI scale. These diagnostics are captured throughout the client-test run, including before a test attaches. They appear in the launch log and in the active case's output when a case exists. An intentional pause-menu test remains valid. An unexpected menu is diagnostic evidence and is not silently closed.

### Teardown

Ending a test invalidates queued client work before any asynchronous cleanup callback starts. An already claimed action may finish on the client thread. Client teardown releases input, runs registered client cleanup and closes the screen. It waits for outstanding PNG writes, including captures whose step timed out. Teardown failure or expiry of its 100-tick deadline makes the run an infrastructure failure and prevents subsequent client scenarios from starting.

Cleanup retains a fatal error independently of earlier ordinary cleanup failures. Available restoration and result finalization run before the original fatal error is rethrown. Later cleanup callbacks still get their restoration opportunity.

The session remains active until teardown and any pending capture complete. A render failure after `succeed()` but before teardown finishes changes the result to an infrastructure error and retains the original cause.

An integrated-server tick crash aborts the reported run with exit code `2`, retaining the original cause and the cases already observed. Unloading the test world also ends the client run as an infrastructure failure. These conditions stop further scenarios and close the test client without waiting for the launcher's external deadline. Ordinary assertion failures still follow the normal required/optional failure policy and allow the next test after successful cleanup.

`GameTestHelper.afterTestAsync(maxTicks, supplier)` can be used alongside the client session. These callbacks start on the server thread in reverse registration order, each with its own deadline. To restore client state on the client thread, register `scenario.afterTest(c -> ...)` or call `ClientTest.afterTest` inside the client action that captures the state. Ordinary `helper.afterTest` callbacks run after all asynchronous teardown.

### Shutdown

After the reported run ends, final client teardown has a separate five-second wall-clock budget. Expiry records `CLIENT_SHUTDOWN`, performs available client restoration and ends the pending teardown without awaiting more frames or screenshot encoding. The result remains an infrastructure error. Tick budgets cannot detect a frozen game loop. Use the bounded launcher for unattended runs and retain `launch-result.json`, `launch.log`, and any thread dump alongside the normal reports.

Client startup failures include the current screen, world/player/server availability and JVM thread stacks in the status JSON and JUnit XML.

## Manual laboratories

For physical control with no automated verdict, [launch a laboratory](manual-labs.md#define-and-launch-a-laboratory){ #define-and-launch-a-laboratory }. The guide covers [session cleanup](manual-labs.md#session-ownership-and-cleanup){ #session-ownership-and-cleanup } and [audio and gameplay settings](manual-labs.md#audio-and-gameplay-settings){ #audio-and-gameplay-settings }.
