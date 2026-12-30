---
title: Manual laboratories
description: Launch a prepared scratch world, inspect labeled fixtures with player controls and release the session.
---

# Manual laboratories

A manual lab sets up an integrated server for a person to explore. You keep physical control of the game. There is no automatic verdict or execution timeout. Use [client tests](client-tests.md) when you need repeatable input and reports.

## Try the chicken lab

From the HQA repository, launch the example with a working graphics environment.

```sh
./gradlew :examples:runClient \
    --mcJvmArgs=-Dhorizonqa.manualSession=horizonqaexamples:ChickenLab.prepare
```

1. Wait for the player and chicken fixture to appear.
2. Run `/qa labels list` to see positions and `/qa pos` to inspect your location.
3. Run `/qa close`. The fixture is cleared, but the world remains open. Leave the world to restore normal pausing, focus handling and configured audio in subsequent saves.

## Define and launch a laboratory

Declare a public static setup method in a `@GameTestHolder`. The holder's namespace and method determine the selector, using the same identity rules as test discovery.

```java
@GameTestHolder(value = "mymod", clientOnly = true)
public final class WorkshopLab {
    @ManualSession.Setup
    public static void prepare(ManualSession session) {
        PlacedStructure fixture = session.placeStructure("mymod:workshop");
        TestPos controller = fixture.absolute("controller");
        session.player().setPositionAndUpdate(controller.x() + 0.5, controller.y() + 2, controller.z() + 0.5);
    }
}
```

Import `ManualSession`, `PlacedStructure` and `TestPos` from `com.gtnewhorizons.horizonqa.api` and `GameTestHolder` from `com.gtnewhorizons.horizonqa.api.annotation`. Pass the selector through the mod’s direct RFG client task.

```sh
./gradlew runClient --mcJvmArgs=-Dhorizonqa.manualSession=mymod:WorkshopLab.prepare
```

The examples project uses `-Dhorizonqaexamples.checkLab=true` only for its disposable CI launch of ChickenLab. That check closes the lab, verifies the saved music setting, loads a second world and checks normal pause behavior before exiting.

A lab creates a fresh flat creative scratch world and waits for the player and the first rendered world frame before setup. Startup still has a readiness deadline. The completed setup itself does not start a timed automated run.

Do not launch labs through `runClientTests`, which owns a finite automated CI run and its deadline. `--keep-runtime-files` preserves files and does not enable manual control. Direct lab launches and their scratch saves are caller-managed.

## Session ownership and cleanup

The launcher opens the session for the selected setup. `ManualSession.open` rejects a world outside the active laboratory's scratch save or a player in another world before it runs setup. Mob rule changes and cleanup affect only dimensions of that scratch save.

Setup, `onTick` callbacks and `onClose` callbacks run on the server thread. `world()` and `player()` expose real server objects. Queue client work through the consumer's client-thread mechanism instead of touching client state on the server thread. Automated `ClientTest` sessions cannot attach in lab mode.

Register `onClose` before changing a fixture or global state. A lab does not automatically snapshot and restore arbitrary mutations. Callbacks run in reverse registration order, including after failed setup, and all callbacks are attempted even if one fails. During world exit the server logs nonfatal cleanup failures, including suppressed exceptions, and finishes shutdown. Explicit closure still propagates cleanup failures. Keep shared registries and player data recoverable.

Use `placeStructure(template[, rotation])` for fixtures on the HQA grid. Templates use the same JSON, optional NBT and labels as automated tests. Rotation accepts 0 to 3 clockwise quarter turns. The lab keeps the footprint loaded until closure, then clears its blocks and non-player entities still inside it. Changes outside it remain the author's responsibility. Use `/qa tp <namespace:template>` to visit a fixture and `/qa pos` to see your coordinates relative to it. `/qa labels list` shows the same fixture's labels and their rotated world coordinates, without a wand. Each template name can be placed once per lab.

Use `onTick` for continuing supply after each real world tick, such as replenishing energy. Production machines retain their processing and validation. Supply callbacks stop when the session closes.

`/qa close`, leaving the world and server shutdown release the session and run cleanup. `/qa close` confirms cleanup and leaves the world open. A second call reports that no lab is open. A client launched as a manual lab offers only `/qa close`, `/qa pos`, `/qa tp` and `/qa labels list`, even after closure. Launch a separate test client to run automated tests.

## Audio and gameplay settings

Labs use the following effective playback levels:

| Category | Volume |
|---|---:|
| Music | 0% |
| Weather | 0% |
| Hostile mobs | 0% |
| Friendly mobs | 0% |
| Master | 50% |
| Blocks | 50% |
| Other categories | Configured level |

Master also scales category playback, so master and blocks at 50% produce 25% of full block volume. Saving options preserves the user's configured levels. The profile ends when the lab client runtime ends. `horizonqa.client.sound` only controls automated tests.

The lab keeps the user's GUI scale, field of view and cloud settings. Like the integrated test client, the lab keeps world ticks running while a GUI is open or the window is inactive.

Template mobs are admitted by default. Call `session.mobs(true)` before direct spawns or using spawn eggs in the lab. Call `session.mobs(false)` to remove mobs and disable spawning again. Closing the lab also restores the mob-free default. The lab audio profile still mutes mob sounds when spawning is enabled.
