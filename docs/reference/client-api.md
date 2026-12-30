---
title: Client API
description: Look up scenario, live-target, window and low-level client contracts.
---

# Client API

Client types live in `com.gtnewhorizons.horizonqa.api.client`. Use the [client test guide](../guide/client-tests.md) for examples and [portable tools](../guide/client-tools.md) for launch and verification. Javadoc contains every overload.

## Sessions and target observations

These sessions require automated client mode. For physical keyboard and mouse control, use the separate [manual laboratory API](../guide/manual-labs.md).

| Entry point | Contract |
| --- | --- |
| `ClientTest.scenario(helper)` | Start the test’s single sequence and attach one client session |
| `ClientTarget.of(description, resolver)` | Store a stable description and lazy `Function<ClientWindow, ClickTarget>` observation |
| `ClientTarget.point(description, location, ready)` | Resolve a single screen coordinate and check readiness after its rendered frame |
| `ClickTarget(identity, visibleBounds, ready)` | Describe a live widget/domain identity, its clipped GUI rectangle and actual hit-test readiness |
| `ClientTest.mainWindow()` | Access the session's main window |

Create one scenario per test. It owns the session passed to callbacks and schedules all steps on the same sequence. Register client restoration through the scenario or inside a client setup callback. Other asynchronous teardown may coexist with the session. Ordinary `helper.afterTest` callbacks run on the server thread after all asynchronous teardown.

A `ClientTarget` resolver receives the window currently being observed and runs on the client thread. Return `null` while unavailable and throw for ambiguous or invalid lookup. Resolvers and readiness predicates only observe state. Targets can be reused across steps as the main GUI changes. See [live-target rules](../guide/client-input.md#targets-that-follow-the-live-gui).

## Scenario methods

| Scenario method | Contract |
|---|---|
| `sound(enabled)` | Override effective playback on the client thread, restore the run default at teardown, and leave saved volumes intact |
| `mobs(enabled)` | Allow or block living mobs except template and helper spawns across scratch-world dimensions on the server thread, remove existing mobs when disabling, and disable again at teardown |
| `useHeldItem()` | Use the equipped item through its configured world-input binding |
| `awaitScreen(type)` | Wait until the active screen has the requested type |
| `hover(target)` | Move to a live target and wait for its rendered hit test without pressing a button |
| `click(target)`, `rightClick(target)`, `shiftClick(target)` | Resolve a live target and hold a left, right or Shift-left press through a rendered frame before release |
| `scroll(target, delta)` | Dispatch one signed native wheel event at a live target |
| `drag(target).to(endpoint).overFrames(n)` | Hold the mouse through rendered movement frames and release at the endpoint |
| `key(code, character)`, `escape()` | Dispatch native key input through the active screen |
| `capture(checkpoint)` | Wait for a rendered PNG checkpoint to be written |
| `resizeWindow(width, height)` | Resize the existing OS window, await normal game resize handling and a rendered frame |
| `client(label, action)`, `server(label, action)` | Run a custom action once on the indicated thread |
| `waitTicks(n)` | Delay the next step by a positive number of integrated-server ticks. Accepts `step(label)` and rejects `withinTicks(n)` |
| `awaitClient(label, assertion)`, `awaitServer(label, assertion)` | Retry assertions on the indicated thread. `awaitServer` also accepts a true/false condition. `awaitClient` ignores a returned value, so its callback must assert |
| `awaitServerAccelerated(label, multiplier, assertion)` | Retry server assertions while requesting accelerated full server ticks |
| `async(label, action)`, `awaitAsync(label, assertion)` | Await custom asynchronous work once, or retry it after an assertion failure or a `false` result |
| `afterTest(cleanup)` | Register client cleanup when this step executes |
| `succeed()` | Append the success step and finish authoring |

| Step option | Contract |
| --- | --- |
| `step(label)` | Override the next step description |
| `withinTicks(n)` | Override the next bounded step budget |
| `defaultTimeoutTicks(n)` | Change subsequent bounded-step defaults, initially 100 ticks |
| `drag(target).button(index)` | Select the mouse button for the pending drag |

Scenario target gestures operate on the session's main window. `client` actions run at client END, and `server` actions run at server END. `async` and `awaitAsync` callbacks begin on the server thread and return a completion stage. Their report entries (`ASYNC_ACTION` and `ASYNC_WAIT`) record that starting side, even when the future finishes on another thread. Do not read Minecraft client state directly there or block either game thread. See [budget rules](../guide/client-tests.md#budgets-and-step-descriptions).

## Window operations

| Window operation | Contract |
| --- | --- |
| `run(w -> ...)` | Observe this window's screen inside its GUI context on the client thread |
| `screen()` / `screen(ScreenType.class)` | Read or assert the bound window's screen inside a client operation |
| `hover`, `click`, `shiftClick`, `scroll`, `drag`, `key` | Target this window through its input backend, using its GUI coordinate system |
| `hover(target)` | Wait for the pointer to render over the named target and pass its hit test without clicking |
| `click(button, target)`, `shiftClick(button, target)` | Wait for the target to render, repeat the target check with Shift held for a Shift-click, then hold the button through another draw. Changing screens ends the gesture. Cancellation clears held input before the next queued operation |
| `scroll(delta, target)` | Send one signed wheel event at a named target in this window |
| `drag(button, target, endpoint, frames)` | Resolve a named start target and a `Function<ClientWindow, Point>` endpoint in this window. Cancellation clears held input before the next queued operation |
| `resize(width, height)` | Request native resize and await the bound window's own completed frame |
| `capture(checkpoint)` | Save a completed frame of this window and await the PNG write |
| `isOpen()` | Observe whether the original bound window still exists |

Named-target click, Shift-click, scroll and drag conveniences accept a `ClientTarget` and resolve it against the bound `ClientWindow`. Queue an assertion with that window after input to verify its effect. The [input and rendering guide](../guide/client-input.md) defines native resize and capture behavior.

## Low-level main-window operations

Use `ClientTest` for the session and `client.mainWindow()` for gestures. Return the gesture future from `scenario.async(...)` so the sequence waits for input before continuing.

| Client method | Contract |
|---|---|
| `screen()` | Real current screen, possibly null, inside a client action |
| `screen(Class<T>)` | Assert and return its type, with the observed class in failure output |
| `requestWindowResize(width, height)` | Request a native resize immediately on the client thread. An active click keeps its held input. An active drag aborts immediately. Observe the new dimensions separately |
| `useHeldItem()` | Press the configured use-item control through normal world input, release it on the next client tick, and complete after processing |
| `afterTest(Runnable)` | Register client cleanup inside a client action |
| `capture(checkpoint)` | Await a rendered PNG and obtain its `File` path |

`run(Consumer<ClientTest>)` queues work at client END and returns `CompletableFuture<Void>`. A semantic target repeatedly resolves its current rectangle and hit test. A point target tracks its current screen coordinate with the same rendered-frame and readiness rules. Neither form proves the GUI accepted the action. Assert resulting client and server state separately.

Return asynchronous operations from the callback so that the scenario waits for them before the next step.

## Dedicated server multiplayer

Import `MultiplayerTest` and `MultiplayerScenario` from `com.gtnewhorizons.horizonqa.api`. Register `com.gtnewhorizons.horizonqa.api.client.MultiplayerClient` handlers on the client only. See the [two-player walkthrough](../guide/multiplayer.md).

Use `MultiplayerTest.scenario(helper)` to build one server-owned sequence. Select clients by launcher username or by position in `--players` (starting at zero). In this example the launcher supplies Alice and Bob, and the fixture has already placed them where they can see one another:

```java
helper.assumeTrue(MultiplayerTest.isEnabled(), "Requires a multiplayer run");
MultiplayerScenario scenario = MultiplayerTest.scenario(helper);
EntityPlayerMP alice = scenario.client("Alice");
EntityPlayerMP bob = scenario.client("Bob");
scenario.await(alice, SEES_PLAYER, "Bob")
    .await(bob, SEES_PLAYER, "Alice")
    .succeed();
```

Declare the action ID (for example, `SEES_PLAYER = "mymod:seesPlayer"`) in a class that both sides can load. Register its handler from the client proxy so the dedicated server never needs the GUI classes:

```java
MultiplayerClient.registerSync(SEES_PLAYER, (client, name) -> {
    if (Minecraft.getMinecraft().theWorld.getPlayerEntityByName(name) == null)
        throw new AssertionError("Waiting for " + name);
});
```

Use `act(player, id)` for a click or other change that must happen once. Use `await(player, id)` for a check. Only an `AssertionError` is retried, with at most one attempt in flight. Both accept an optional string argument and use a 100-server-tick budget. To override one step, pass the argument and tick count, for example `await(alice, SEES_PLAYER, "Bob", 150)`. Use `register` instead of `registerSync` when client work returns a completion stage, such as a queued click or screenshot.

Client actions preserve the same verdicts as server steps, including when a completion stage fails. A `GameTestAssumptionException` skips the case. A `GameTestInfrastructureException` reports its original `kind` and sets exit code 2 even for an optional case. Other exceptions fail the step immediately.

Use `server(label, action)` for fixture setup and `awaitServer(label, assertion)` for checks on the server. Each scenario positions its own players. Register restoration of positions, rotations and inventory before changing them. The scenario registers cleanup for the participating clients.

The server withdraws unread actions as soon as the sequence ends, including on timeout, before any asynchronous cleanup starts. A client that has already claimed an action closes its operation queue and waits for both the returned stage and session teardown before acknowledging cleanup. Return a stage that covers all of the work. An outstanding stage or missing acknowledgement after 200 server ticks aborts the run before the next case.

For a failed or timed-out case, inspect JUnit output for each player's last screen, action, pending request and final capture path when a frame is available.

Action IDs must be namespaced and arguments must be non-null. The builder checks these when you schedule the step.

Use `async(label, action)` to start work once or `awaitAsync(label, assertion)` to retry an asynchronous assertion. Both callbacks start on the server thread. Return a stage covering all work in the step. Only one action may be pending per client. For example, to check both views in the same attempt, replace the two sequential waits above with:

```java
scenario.awaitAsync("players see each other", 150, session ->
    session.action("Alice", SEES_PLAYER, "Bob")
        .thenCombine(session.action("Bob", SEES_PLAYER, "Alice"), (first, second) -> null))
    .succeed();
```

`awaitServer`, `async` and `awaitAsync` each allow 100 server ticks by default. Pass a positive tick count between the label and callback to override it for one step. The overall test deadline still applies. Keep retryable callbacks free of side effects, as an assertion failure repeats the entire attempt.

In the examples mod, `MultiplayerChestTests` declares `DEPOSIT_APPLE` and schedules it on the writer. `MultiplayerChestActions` registers the handler that clicks the inventory slot on that client. [Run the chest example](../guide/client-tools.md#isolated-multiplayer-runs) to see the reader observe the change.
