---
title: Repeat a local server test
description: Keep a dedicated server open for short debugging sessions, verify each manual batch and know when a fresh launch is necessary.
---

# Repeat a local server test

For a quick repeat of one server test, [start a manual reported batch](../getting-started/enable-and-run.md#start-reported-batches-manually), run `qa run <id>` in the console and [save both reports](#verify-each-command) before issuing it again. Each batch runs the hooks. The server keeps its world, loaded classes and memory.

On the [GTNH 2.9.3 server we measured](#measurements), three attempts took 87 seconds with one server and 236 seconds with three fresh servers. The savings came mainly from starting the pack once. Keep the server open only while actively debugging the same mods, settings and fixture.

Use a fresh [isolated launch](client-tools.md#use-the-hqa-command) for CI, a final regression check, client or multiplayer behavior, and any case with uncertain cleanup. If you're checking several compatible IDs once, group them in one exact launch.

## Start a disposable examples server

The commands below use Bash in the HQA checkout. Use a disposable world. A server waiting for commands can accept connections, so bind it to loopback before starting in offline mode. Only set `eula=true` if you accept the [Minecraft EULA](https://www.minecraft.net/eula).

Create a new directory per JVM. This temporary Gradle init script points the examples task at that directory and prints a marker when Gradle has finished preparing the game.

```bash
mkdir -p build
session=$(mktemp -d "$PWD/build/repeat.XXXXXX")
echo "$session"
mkdir "$session/game"
printf '%s\n' eula=true > "$session/game/eula.txt"
printf '%s\n' online-mode=false server-ip=127.0.0.1 server-port=0 \
  enable-query=false enable-rcon=false white-list=true snooper-enabled=false \
  level-name=bench level-seed=288 > "$session/game/server.properties"
cat > "$session/dev.gradle" <<'GRADLE'
gradle.projectsEvaluated {
    def task = gradle.rootProject.tasks.getByPath(':examples:runServer17')
    task.workingDir = new File(gradle.startParameter.projectProperties.repeatGame)
    task.doFirst { println "GAME_START " + task.javaLauncher.get().executablePath }
}
GRADLE
```

With a populated Gradle cache, launch the server below. Omit `--offline` if you still need dependencies.

```bash
JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=4 ./gradlew \
  --no-daemon --build-cache --offline --console=plain --max-workers=2 \
  -I "$session/dev.gradle" -PrepeatGame="$session/game" :examples:runServer17 \
  --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.autoRun=false \
  --mcJvmArgs=-Dhorizonqa.stopServer=false \
  --mcJvmArgs=-Dhorizonqa.world=void \
  --mcJvmArgs=-Dhorizonqa.turbo=1 \
  --mcJvmArgs="-Dhorizonqa.reportDir=$session/live" \
  --mcJvmArgs="-Dhorizonqa.launchId=${session##*/}"
```

After `Done`, enter `say HQA_READY` at the **server console**. Wait for the server to echo it. Forge can still be starting mods after `Done`. Then run the [hopper example](https://github.com/GTNewHorizons/Horizon-QA/blob/master/examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/SequencePhaseTests.java).

```text
qa run horizonqaexamples:SequencePhaseTests.waitsForTrueCondition
```

## Verify each command

Wait for the JUnit and status JSON write messages. In a second terminal at the checkout root, set `session` to the absolute path printed above. Check the reports **before moving them** because the verifier checks their recorded paths.

```bash
id=horizonqaexamples:SequencePhaseTests.waitsForTrueCondition
python3 tools/verify-client-reports.py "$session/live" \
  --selection-mode manual --tests "$id" --launch-id "${session##*/}"
```

Expect one passed case. The verifier checks the full case IDs and both reports' selection modes. `configuration.tests` records JVM startup flags and can be empty even when a command ran a test. Read the [case status](../reference/reports.md#case-outcomes) as well as the exit code.

Archive the directory even after a required assertion failure (exit 1). Use a new destination for every command. Stop on missing or inconsistent evidence, cleanup errors or exit 2.

```bash
test ! -e "$session/run-1" && mv "$session/live" "$session/run-1"
```

Confirm `live` is absent, repeat the console command, verify again and archive as `run-2`, then `run-3`. HQA recreates the directory. All three commands share a launch ID. An unknown ID, a rejected command or `qa runfailed` with no failures can leave old files untouched. An empty destination before the command prevents mistaking those files for a new verdict. Finish with `stop`.

If you script the loop, record the Unix timestamp in seconds immediately before sending **each** command. Pass that value to the verifier with `--earliest` to reject either report if it predates the command.

## Check an assertion edit

Use a debugger that supports [class redefinition](https://docs.oracle.com/en/java/javase/17/docs/api/jdk.jdi/com/sun/jdi/VirtualMachine.html#redefineClasses(java.util.Map)). For a local Java 17 game, append `--mcJvmArgs="-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:0"` to the examples command. Attach to the port in `Listening for transport dt_socket`. Wait until the batch finishes before reloading.

1. Change the final `assertInventoryCount("chest", apple, 1)` to expect `2`. Leave the one-apple input unchanged.
2. Recompile the holder with `./gradlew :examples:classes` or the IDE compiler. Compiling alone leaves the loaded method unchanged. Use the debugger's **Reload Changed Classes** action and confirm it accepted the class.
3. Repeat the command. Expect a required failure with two apples expected and one found in both reports. Archive the failure, restore `1`, recompile and reload. Run `qa runfailed` to check the fix. After it passes, another `qa runfailed` should report no failures and produce no files.

HotSwap can apply a compatible method-body edit. It preserves static data and existing objects. Restart after changing a test ID, annotation, method source, class layout, fixture, mod, configuration or mixin, or if the debugger rejects the edit. Use matching runtime mappings for a packaged server. A rebuilt JAR alone cannot replace a loaded class.

We tested this separately from the timings in both environments. We recompiled the development class while the server was running and prepared two reobfuscated classes for GTNH. A loopback debugger used `VirtualMachine.redefineClasses` to replace the loaded method. Both servers produced the same sequence of new JSON and JUnit reports.

| Action | Reported outcome |
|---|---|
| Run the original test, then run again before loading the edit | Two passes |
| Load the assertion expecting two apples and run, then use `qa runfailed` | Two required failures, each reporting two expected and one found |
| Restore the original class, use `qa runfailed`, then run by ID again | Two passes |

With the report directory moved aside, `qa runfailed` after a pass reported no failures and wrote no files.

## What survives between batches

Reported runs perform case cleanup and after-hooks, then release chunk tickets. The next batch clears the cells it reserves before placing fixtures. Other cells, global data and side effects outside the test area can survive. [Register cleanup](../concepts/fixtures-and-isolation.md#cleanup-ownership) before changing any shared state. Stop the server after a crash, an interrupted run or suspicious state.

After **both success and failure**, console block checks and saved chunk NBT showed the empty hopper above a chest containing one apple. At the start of every new invocation the hopper position was air and the chest was empty. To check callbacks, we tagged each invocation with a unique ID in a temporary copy of the test. Each ID logged one `onEachTick` callback and one `afterTest` cleanup. No earlier callback fired again.

The [interactive commands](../reference/commands.md) use a different session. They stop active tests before clearing or reusing their cells and bypass batch hooks. `qa clearall` cannot reset a reported server.

## Measurements

All 12 commands passed the same one-tick transfer. All eight servers exited cleanly. Keeping one JVM saved **72 seconds in development** and **149 seconds in GTNH** over three attempts. Avoiding two game startups accounted for 53 and 142 seconds respectively. The development task also avoided two Gradle invocations.

| Setup | Servers | Seconds to each result, in order | Median (s) | Total through shutdown (s) | CPU (s) | Peak RSS (GiB) |
|---|---|---|---:|---:|---:|---:|
| Examples | Three fresh | 35.094, 35.710, 34.350 | 35.094 | 108.84 | 291 | 2.59 |
| Examples | One reused | 35.337, 0.199, 0.199 | 0.199 | 36.95 | 96 | 2.55 |
| GTNH | Three fresh | 83.361, 70.791, 75.682 | 75.682 | 235.88 | 511 | 6.37 |
| GTNH | One reused | 83.781, 0.025, 0.006 | 0.025 | 87.19 | 183 | 6.32 |

Time to result includes preparation and startup when needed. Totals also include verifying and archiving each pair and stopping each process. CPU time and peak summed resident memory were sampled every 200 ms across the examples Gradle process tree or the full-pack game JVM. The separate pack build counts toward elapsed time only. Shared pages can be counted more than once. Reuse cut CPU work but kept almost the same peak memory.

During a separate 20-second idle sample after the first pass with debugging enabled, the development process tree averaged 2.46 GiB resident and GTNH averaged 6.47 GiB. The game JVMs used 3.4% and 8.9% of one CPU core respectively. Stop the server between debugging sessions to free that memory.

### Where the time went

Build covers the wrapper through `GAME_START` in development or one incremental JAR build per GTNH series. Setup covers creating the game directory, including unpacking the full server and installing the JARs. Development setup took under 1 ms. Startup ends at the console acknowledgment, which arrived **13–15 seconds after `Done`** on GTNH.

Report measures the command through the status JSON write message. Case execution and cleanup are [wall times](../reference/reports.md#wall-time-measurement-and-progress) **within** that interval. Stop measures `stop` through process exit. A dash means the phase was unnecessary. The commands ran back to back with turbo 1. Console buffering and tick scheduling affect short timings, so compare fresh and reused runs within each setup.

| Setup and attempt | Build (s) | Setup (s) | Startup (s) | Report (ms) | Execution (ms) | Cleanup (ms) | Stop (s) |
|---|---:|---:|---:|---:|---:|---:|---:|
| Examples fresh 1 | 8.29 | <0.001 | 26.60 | 199.2 | 25.47 | 1.61 | 1.25 |
| Examples fresh 2 | 8.41 | <0.001 | 27.10 | 199.5 | 17.35 | 1.39 | 1.21 |
| Examples fresh 3 | 8.55 | <0.001 | 25.50 | 299.0 | 35.94 | 1.98 | 1.21 |
| Examples reused 1 | 8.54 | <0.001 | 26.60 | 199.3 | 17.60 | 1.54 | — |
| Examples reused 2 | — | — | — | 198.9 | 1.12 | 0.11 | — |
| Examples reused 3 | — | — | — | 198.8 | 1.13 | 0.13 | 1.21 |
| GTNH fresh 1 | 6.94 | 1.26 | 74.85 | 303.7 | 31.62 | 2.62 | 2.14 |
| GTNH fresh 2 | — | 1.26 | 69.27 | 261.8 | 29.58 | 2.07 | 1.94 |
| GTNH fresh 3 | — | 1.45 | 73.94 | 291.7 | 34.86 | 2.29 | 1.97 |
| GTNH reused 1 | 6.59 | 1.21 | 75.64 | 346.8 | 40.66 | 2.54 | — |
| GTNH reused 2 | — | — | — | 25.3 | 2.87 | 0.16 | — |
| GTNH reused 3 | — | — | — | 6.3 | 1.91 | 0.10 | 3.37 |

These are local observations from three attempts per approach. One additional full-pack attempt had no recorded process exit code. It was excluded and repeated with the same JARs.

### Reproduce the full pack run

The comparison used Minecraft 1.7.10, Forge 10.13.4.1614, Gradle 9.7.1 on Java 25.0.3 and JetBrains Runtime 17.0.14+1-b1367.22 for **every** game. HQA and the examples were built locally on [`1147cb1b`](https://github.com/GTNewHorizons/Horizon-QA/commit/1147cb1b) with the labeled hopper check above. The host ran Linux on a Ryzen 9 5900X. The JVM saw four processors and Gradle used two workers. Dependencies were cached. Only one server ran at a time.

- Development used the examples task above with GT5-Unofficial 5.09.55.115, 92 loaded mods and a 1–4 GiB game heap.
- The GTNH 2.9.3 Java 17–26 dedicated server had GT5-Unofficial 5.09.54.279, 299 loaded mods including HQA and the examples, and a 6 GiB heap.

For each full-pack series, build once in the checkout. Use the same two production JARs throughout the series.

```bash
JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=4 ./gradlew \
  --no-daemon --build-cache --offline --console=plain --max-workers=2 \
  :reobfJar :examples:reobfJar
```

For each process, create a new `session` as above and unpack a clean server archive into its `game` directory. Copy the new JARs from `build/libs` and `examples/build/libs` into `game/mods`. Exclude `-dev` and `-sources` JARs. Apply the same EULA, network and world settings as above, preserving other pack properties. Set `JDK17` to the game JDK directory printed by `GAME_START`. Start the server directly so it exits on `stop`.

```bash
cd "$session/game"
"$JDK17/bin/java" -XX:ActiveProcessorCount=4 -Xms6G -Xmx6G \
  -Dfml.readTimeout=180 -Duser.language=en @java9args.txt \
  -Dhorizonqa.mode=ci -Dhorizonqa.autoRun=false -Dhorizonqa.stopServer=false \
  -Dhorizonqa.world=void -Dhorizonqa.turbo=1 \
  "-Dhorizonqa.reportDir=$session/live" "-Dhorizonqa.launchId=${session##*/}" \
  -jar lwjgl3ify-forgePatches.jar nogui
```

For each setup, run the same ID three times on one server and once on each of three fresh servers. Verify and archive a new pair each time. Use a monotonic clock at the process, console and report boundaries. Keep debugger checks and world saves out of the timed runs.
