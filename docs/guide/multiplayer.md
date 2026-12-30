---
title: Multiplayer tests
description: Verify synchronization between two Minecraft clients on a dedicated server and identify which side failed.
---

# Multiplayer tests

Use a multiplayer test when one player's action must reach another player's client. A server inventory assertion can show that a transfer happened. Checking a second player's open chest also exercises synchronization over a real connection.

## Run the chest example

Use an HQA checkout with the [portable tool prerequisites](client-tools.md#launch-from-a-consumer-project) and enough memory and graphics capacity for two game clients. The launcher starts a dedicated server bound to loopback. Pass `--accept-eula` only if you accept the [Minecraft EULA](https://www.minecraft.net/eula).

```sh
./gradlew -p scripts/client-tests runMultiplayerTests \
    --project-root "$PWD" --accept-eula --players Alice,Bob \
    --server-task :examples:runServer --client-task :examples:runClient \
    --selection-mode exact \
    --tests horizonqaexamples:MultiplayerChestTests.chestUpdateReachesSecondClient
```

The launcher starts Alice and Bob in separate game directories. After both clients render the world, the server starts the test. Expect one passed case and `exitCode` of `0` in `launch-result.json`. The same test on an ordinary server intentionally skips because no supervised players are available.

## Adapt the scenario to your mod

1. **Declare the test in a common holder.** [MultiplayerChestTests](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/MultiplayerChestTests.java) checks `MultiplayerTest.isEnabled()` with `helper.assumeTrue`, then starts `MultiplayerTest.scenario(helper)`. The dedicated server must be able to load this class.
2. **Register actions on the client.** Define namespaced action IDs in common code. Register handlers from the client proxy as in [MultiplayerChestActions](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/MultiplayerChestActions.java). Use `registerSync` for an immediate check and `register` for an operation returning a completion stage.
3. **Prepare the players.** Resolve `scenario.client(0)` and `scenario.client(1)` in launcher order. Register cleanup for position, facing and inventory before changing them. Place the players within reach of the labeled chest and give the writer an apple.
4. **Establish the starting state.** Both clients open the same chest and observe it empty. Use `act` for each action and `await` for a retryable observation.
5. **Observe both sides of the transfer.** The final steps below use the example's registered action IDs, player references and `chest` label.

```java
scenario.act(writer, DEPOSIT_APPLE)
    .awaitServer("server receives apple",
        () -> helper.assertInventoryContains("chest", new ItemStack(Items.apple)))
    .await(reader, SEES_APPLE)
    .succeed();
```

If the server check fails, inspect the writer action and inventory. If only the reader check fails, inspect synchronization and the reader's view. See the [multiplayer API](../reference/client-api.md#dedicated-server-multiplayer) for action arguments, deadlines and asynchronous checks.

## Diagnose the launch

The server owns the JUnit and status reports. The launcher also checks the clients. A passing server case can still yield launch code `2` if a client disconnects or exits unexpectedly.

| Evidence | What to check |
|---|---|
| `launch-result.json` | `clientExitCodes`, `clientFailure` and the overall launch verdict |
| `clients/player-<name>/launch.log` | Startup, login or shutdown on one client |
| `multiplayer/player-<name>/` | Action files and captures from that player's perspective |
| `horizonqa-result.json` | Failed step, side, timing and original cause |

See [isolated multiplayer runs](client-tools.md#isolated-multiplayer-runs) for custom launch tasks, shared preparation and deadlines.
