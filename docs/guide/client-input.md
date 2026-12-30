---
title: Client input and rendering
description: Resolve moving GUI targets, send clicks, keys, drags and scroll events, resize a window and capture completed frames.
---

# Client input and rendering

Start with a [working client scenario](client-tests.md). These examples use `scenario` for a `ClientScenario` and assume your mod supplies the screen types and lookup methods. Dispatch an action once, then wait for its effect. Retrying an action can undo a successful first attempt.

## Targets that follow the live GUI

Use `.hover(target)` to move the pointer and wait for the rendered hit test without clicking. For example, follow it with `.capture("tooltip")` to inspect a tooltip.

Define a reusable `ClientTarget` when an element can appear later or move during rendering. The resolver runs on each client tick until the click can be dispatched. It returns a `ClickTarget` from `com.gtnewhorizons.horizonqa.api.client`, or `null` while the element is absent, hidden or disabled. Throw an exception when the lookup is ambiguous or invalid. Exceptions from discovery and hit testing fail immediately with their original cause.

```java
ClientTarget saveTarget = ClientTarget.of("recipe-editor.save", window -> {
    if (!(window.screen() instanceof RecipeScreen)) return null;
    RecipeScreen screen = (RecipeScreen) window.screen();
    // These lookup and hit-test methods belong to the consumer's GUI integration
    Control save = screen.findUniqueControl("recipe-editor.save");
    if (save == null || !save.isVisible() || !save.isEnabled()) return null;
    return new ClickTarget(save, save.visibleBounds(), () -> screen.isActualMouseTarget(save));
});
scenario.click(saveTarget);
```

The description identifies the pending target in failure diagnostics. Discovery uses stable widget names or domain keys, scoped to the correct panel, instead of translated labels or list indices. For example, two panels may both contain a Save button. The resolver must distinguish them and reject multiple matches within its scope.

If a target ID comes from a fixture created during execution, compute that ID inside the resolver too. For example, use `ClientTarget.of("created asset action", c -> findAction(createdAssetId()))` rather than calling `createdAssetId()` while building the scenario. Java evaluates ordinary method arguments immediately, even when the called helper returns a deferred target. Wait for the fixture ID to be available and safely publish it before the client reads it. The target description can remain a stable label.

`ClickTarget(identity, visibleBounds, ready)` represents one current observation:

- `identity` is a live widget or a stable domain key compared with `Objects.equals`. Do not create a fresh identity object on every lookup.
- `visibleBounds` is a `java.awt.Rectangle` in the current `GuiScreen` coordinate system. Apply parent clipping before returning it. HQA copies it and intersects it with the screen. Empty or off-screen areas keep waiting.
- `ready` checks the GUI's actual hit test for that element at the positioned pointer. It runs on the client thread after a normal rendered frame. Check overlap and cached hover state here. It must not invoke the element's action.

For a self-scaled GUI, convert widget bounds to the active `GuiScreen.width` and `height` first, with the origin at top left. For a GUI point `(x, y)`, HQA computes the LWJGL pixel as `ceil(x * displayWidth / screen.width)` and `ceil((screen.height - 1 - y) * displayHeight / screen.height)`. Do not supply framebuffer pixels as GUI coordinates.

On SDL, HQA converts that pixel to fractional window coordinates using the display's pixel density. The same target works on HiDPI displays without rounding to whole window units.

HQA positions the pointer at the center of the visible area, awaits a normal completed frame, and resolves the target again before dispatch. A changed screen, screen dimensions, identity, or area that no longer contains the pointer causes repositioning and another frame. A continuously moving target can still be clicked if the current area contains the pointer and the real hit test accepts it. Resolvers and readiness checks observe GUI state and must not change the active screen or perform input.

The existing sequence budget bounds absence, clipping, motion and hit-test readiness together. Timeout diagnostics retain the target description and last wait reason. HQA does not automatically scroll or open menus. Express those navigation actions explicitly before targeting an element outside the current view.

For a point rather than a widget, use `ClientTarget.point("center", w -> new Point(w.screen().width / 2, w.screen().height / 2), w -> true)`. The callback runs on the client thread and follows resizes.

GUI libraries can update hit-test caches on a clock separate from rendering. For those controls, pass a `ready` predicate based on the library's public observable state. For example, a ModularUI consumer can check whether its panel considers the uniquely located target widget below the mouse. False keeps the click pending without dispatching input. A thrown exception fails immediately. The enclosing sequence's tick budget bounds this readiness wait, and diagnostics retain the pending point. No extra frame count or fixed delay is required.

## Click a control

On LWJGL 2.9, HQA isolates native polling and writes synthetic events to the LWJGL input buffers. On lwjgl3ify 3.0.33, HQA filters physical input and dispatches synthetic events through SDL. HQA supplies both queued events and polled button/key state, plus event and polled cursor coordinates. Normal `GuiScreen.handleInput` dispatch invokes the screen lifecycle. There is no OS mouse automation and no direct widget business callback. Unsupported LWJGL layouts fail explicitly. Complete clicks, Shift-clicks, scrolling, straight drags and individual keys with typed characters are supported. Use `key` with an open screen. It does not activate arbitrary in-world key bindings. Shift-click is supported, but Ctrl/Alt chords, holding and releasing a key across steps, and grabbed-pointer deltas for camera movement are not.

A click waits for the screen to draw at the target before pressing so the GUI can update its hover state. It then holds the button at the same point through another draw so controls such as `GuiSlot` can detect the press. Shift-click keeps Shift down through mouse release. Since pressing Shift can change the layout or request a native resize, HQA resolves the target again and waits for its rendered hit test with Shift held before pressing the mouse button.

Some widgets impose a time limit on taps. For example, ModularUI2 can receive both the press and release but skip `onMouseTapped` if a slow frame stretches the hold beyond 200 ms. Each `click` waits for its own draws, so two consecutive calls can fall outside a widget's double-click interval. Assert the resulting GUI or server state after the click.

### Screen changes and cancellation

Display updates that skip GUI rendering do not advance a gesture. Once HQA sees the current screen draw through Minecraft's normal `drawScreen` call, it waits for that call to finish again. Cancelling a draw in Forge's `DrawScreenEvent.Pre` then leaves the click pending.

Some GUI libraries, including ModularUI2, render entirely in `Pre` and cancel the normal call. For these screens HQA uses `DrawScreenEvent.Post` as the frame boundary. Forge also fires `Post` when a listener cancels `Pre` without drawing. A target can pass its readiness check before the press and still miss the held button. Check the target with a live readiness predicate, then assert the selected row or resulting inventory state after the click.

If the screen closes or changes after a press, HQA ends the gesture. It sends no pending mouse or key events to the replacement or to the original screen if it reopens. This also applies if Shift alone opens another screen before mouse-down. A cancelled `GuiOpenEvent` leaves the gesture on the original screen.

If the same screen resizes after mouse-down, HQA keeps the pointer stationary, waits for a draw with the button held, then sends the release to that screen. A widget rebuilt or moved away from the pointer during the resize can miss the click. To click a row in the new layout, await `resizeWindow` before clicking and assert the selected row afterward.

The step budget covers all required draws. Teardown clears held input if the step times out. If you cancel a pending click future and continue the scenario, the client clears held input before the next queued operation. The original screen receives the release if it is still open. Cancellation cannot undo an action the screen has already taken.

## Sending a single key

Use `.key(Keyboard.KEY_SPACE, ' ')` for a Space shortcut or `.key(Keyboard.KEY_B, 'b')` to type a character in a scenario:

```java
scenario.key(Keyboard.KEY_SPACE, ' ')
    .click(searchField)
    .key(Keyboard.KEY_B, 'b')
    .client("search contains b", c -> assertSearchText(c, "b"));
```

The keycode is a nonzero LWJGL key constant. Pass `'\0'` for non-text keys. HQA delivers the press with its character, then releases the key and clears held input even if a handler fails or closes the screen. An active GUI is required. The consumer selects focus through its own GUI interactions, such as clicking a text field, and separately asserts the result. This operation does not type whole strings or choose a focused widget. The scenario's `escape()` schedules the same dispatch path on the client thread. World interactions still use `useHeldItem()` and the configured use binding.

## Dragging from a live target

`drag(target).to(endpoint).overFrames(frames)` uses the same `ClientTarget` lookup and readiness as clicks for its start. The endpoint resolver returns a `java.awt.Point` in the active screen's coordinates and runs once immediately before the press. It can identify empty space and does not need a clickable widget. The positive `frames` argument controls the number of movement frames along a straight path. Each position is rendered with the button held before HQA dispatches its motion event through normal screen input handling.

```java
ClientTarget handle = ClientTarget.of("toolbar handle", window -> findToolbarHandle(window));
scenario.drag(handle)
    .to(window -> new Point(window.screen().width / 2, window.screen().height / 2))
    .overFrames(6);
```

`findToolbarHandle` belongs to the consumer and returns a live `ClickTarget`. The drag defaults to the left button. Use `.button(index)` to select another LWJGL mouse button or `.to(x, y)` for a fixed GUI-coordinate endpoint. `overFrames` registers the gesture and returns the scenario. Complete the drag with `overFrames` before registering another step or calling `succeed()`. The next step waits for the drag to finish. Assert the resulting state in a separate step. Completion confirms dispatch and release, not acceptance by the GUI. A replacement screen, resize or handler failure aborts the drag and clears held input. Test teardown also releases the gesture.

An immediate `requestWindowResize` aborts an active drag as soon as the request is made. HQA clears held input before any further movement or mouse-up can reach the old layout.

Cancelling a queued `ClientWindow.drag` future before the gesture starts prevents the press. If the drag is already underway, the client releases the button before the next queued operation.

## Scrolling a live target

Use `scenario.scroll(panel, -120)` to scroll a live `ClientTarget` through the view's normal mouse handler. It uses the same live target lookup, rendered frame and hit-test readiness as semantic clicks. The delta is in raw signed LWJGL units, conventionally `120` upward or `-120` downward per notch. HQA dispatches exactly one event with the supplied magnitude. Zero is rejected. The GUI decides what that event means, so wait for the resulting state in a separate sequence step. Completion confirms input dispatch and cleanup, not that the view moved.

On lwjgl3ify, synthetic wheel events bypass the user's scroll speed, inversion and discrete scrolling preferences for the duration of dispatch. The settings file is unchanged.

## Using an item from the world

Use `.useHeldItem()` in a scenario to enter a GUI or perform a world interaction through normal input. A fixture may equip the player and prepare their position and aim. The operation requires an active world and player, a held item and no active screen. Missing prerequisites fail with a diagnostic instead of silently closing a screen or choosing an item.

```java
scenario.awaitClient("map equipped on client", c -> assertMapEquipped())
    .useHeldItem()
    .awaitClient("map visible", c -> assertMapScreen(c.screen()));
```

The assertions in this example belong to the consumer.

HQA reads the current use-item keybinding, which may be a mouse button or keyboard key. It supplies a press before a normal client tick and a release before the next tick. Minecraft processes those events through its normal input loop, including Forge input hooks. HQA does not call the player controller, the item's use handler or a GUI factory to perform the action. Normal aiming still applies, so a block or entity under the crosshair may handle the interaction.

The future completes at client END after release processing. It proves that the input action finished, not that the item use was accepted. A mod may cancel input. Always assert the resulting state separately. These two input phases describe a press/release lifecycle, not a fixed wait for gameplay to finish.

Cleanup clears LWJGL state and Minecraft's cached keybinding state. A test failure invalidates pending work and releases input during client teardown before the next scenario. This action does not provide movement, arbitrary key gestures or continuous item use.

Core has no ModularUI, NEI, or consumer dependency. Resolve controls using the consumer's actual widget tree, visibility and clipping rules. Ambiguous controls must fail before clicking. The generic helper checks screen bounds but cannot infer widget identity or whether a library-specific rectangle is occluded.

## Resize the game window

Use `scenario.resizeWindow(width, height)` for a real window resize. Dimensions are positive pixels. The operation requires a created, resizable, windowed LWJGL Display without an AWT parent. It requests native resizing of the existing window and waits for both LWJGL and Minecraft to observe the dimensions, followed by a normal completed frame. Its time budget comes from the existing scenario step.

Do not use `Display.setDisplayMode` as a substitute. LWJGL 2 recreates the window for that call, and its Linux backend may never report a resize event when the new window already has the target dimensions. Horizon's narrow LWJGL adapter calls the backend's native `reshape` path under the library's display lock. It does not call `Minecraft.resize`, set resize flags or manually poll display events. On lwjgl3ify, SDL takes logical window units. HQA rejects framebuffer dimensions that cannot be represented exactly at the current pixel scale.

The first resize records the session's original dimensions. Client teardown restores them through the same native path and waits for Minecraft and a frame before releasing the session. This runs even when a later test step fails. Remove manual `setDisplayMode` cleanup for scenarios using this operation. Custom code can await `ClientTest.resizeWindow(width, height)` through `scenario.async`. Do not enqueue it from a cleanup callback because teardown already owns restoration and ordinary operation submission is closed.

### Resize during a pending click

For a race fixture that must resize during an already pending click, use `ClientTest.requestWindowResize(width, height)` from an active client-thread callback. It requests the same native resize immediately and retains automatic restoration, but does not wait for the event or a frame. A request during a click preserves the held button and modifiers so the screen can observe the press and receive its release. Calling it from the server thread or a closed session fails. The target resolver and readiness predicate must only observe state. Queueing `resizeWindow` from a resolver and waiting for its future deadlocks the FIFO queue because the active click stays ahead of the resize.

`ClientTest` has no separate render-callback registry. Register a one-shot `TickEvent.RenderTickEvent` listener on `FMLCommonHandler.instance().bus()` from a `scenario.client` setup action and unregister it with `c.afterTest(() -> bus.unregister(listener))`. At render END, observe that the target has been positioned, request the resize once, and let normal window events update the game. Keep click readiness false until that request has been sent and the new dimensions and actual hit test are ready. This exercises resize between positioning and dispatch without changing the queue's serial execution.

## Capture a frame

Use `scenario.capture("inventory")` for a named checkpoint. Find `inventory.png` in the case’s [artifact directory](writing-tests.md#keeping-files-from-a-test).

Frame capture reads the completed display framebuffer immediately before Minecraft's buffer swap. Pixel acquisition stays on the render thread. PNG encoding and file writes run asynchronously, and the future completes only after the file is written. Use an explicit checkpoint for screenshots of passing tests. When the case has already failed or timed out at the start of client teardown, HQA also saves `final.png` before restoring the screen if a completed frame is available. Errors first discovered during later cleanup do not retroactively capture the screen. HQA does not compare screenshots or prove texture correctness merely from screen presence.

See [failure and cleanup](client-tests.md#failure-and-cleanup) for render exceptions, outstanding writes and teardown deadlines.
