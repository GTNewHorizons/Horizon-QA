---
title: Portable test tools
description: Launch isolated servers, integrated clients and multiplayer tests, verify reports and manage retained files.
---

# Portable test tools

The `tools` ZIP contains the `hqa` command, Gradle supervisor and Python report verifier. The supervisor creates an isolated game directory, limits launch time and checks both process exits and reports.

| What you need | Task | Consumer task options |
|---|---|---|
| [One client and its integrated server](#launch-from-a-consumer-project) | `runClientTests` | `--client-task :runClient` |
| [Dedicated server](#isolated-dedicated-server-runs) | `runServerTests` | `--server-task :runServer` |
| [Server and separate clients](#isolated-multiplayer-runs) | `runMultiplayerTests` | `--server-task :runServer --client-task :runClient --players Alice,Bob` |

## Get the tools

Download a pinned Maven artifact `com.github.GTNewHorizons:Horizon-QA:<version>:tools@zip` and unpack it.
No Horizon-QA source checkout is needed.
The consumer still supplies its Gradle wrapper, RFG runtime task, Horizon-QA dependency and test classes.

## Use the hqa command

Use the CLI and runtime from the same build. Run `python3 /path/to/unpacked/tools/hqa` from the consumer root, or put the unpacked `tools` directory on your PATH. On Windows use `python path\to\tools\hqa`. You need Python 3.9+, a JDK 17+ supported by the project wrapper and the game's own toolchain.

In the HQA checkout, try these commands before starting Minecraft.

```bash
python3 tools/hqa doctor
python3 tools/hqa run horizonqaexamples:StructureTests.singleStonePresent --exact --dry-run
```

`doctor` lists Python, Gradle, its JVM, declared HQA versions and the available RFG tasks. The `gameJvms` entries show each task's local Java toolchain and configured heap sizes. The probe disables automatic game JDK downloads. Run `./gradlew javaToolchains` to investigate a missing JDK.

A dry run checks task choices and shows the request and proposed report directory without creating a run. Both commands configure the consumer build. The launcher checks the actual reporter, report schema and support for the requested selection before Minecraft starts. An older HQA can interpret an exact ID as a prefix even with status schema 5. Use [matching JARs](#override-dependencies-for-a-run) if the check fails.

If several tasks fit, choose one with `--server-task :runServer` or `--client-task :runClient`. A project can set `horizonQaServerTask` and `horizonQaClientTask` in its root `gradle.properties`. HQA itself uses `:examples:runServer` and `:examples:runClient`. Supplying the tasks explicitly skips the separate discovery build on a real launch.

Some pack tasks support isolation without declaring a client or server side. `doctor` lists them separately under `explicitTasks`. Choose their role explicitly with a task option, including `--prepare-client-task` for [shared client preparation](#prepare-a-shared-client-launch).

The following example starts Minecraft once. Pass `--accept-eula` only if you accept the [Minecraft EULA](https://www.minecraft.net/eula). Expect a passed structure check and a deliberate optional failure for `simpleFail`, with exit code 0. Substitute the printed run ID for `RUN_ID`.

```bash
python3 tools/hqa run horizonqaexamples:StructureTests.singleStonePresent horizonqaexamples:BasicTests.simpleFail \
    --exact --server-task :examples:runServer --accept-eula --workers 2
python3 tools/hqa list
python3 tools/hqa describe horizonqaexamples:StructureTests.singleStonePresent
python3 tools/hqa result RUN_ID --json
python3 tools/hqa rerun --failed RUN_ID --dry-run
```

- `run` starts a fresh game under `build/horizonqa/<run-id>/`. Provide selectors or `--all`. Prefix matching is the default. Use `--exact` with complete IDs, quoting parameter rows. Group compatible IDs to share startup. The entire examples suite includes deliberate infrastructure errors.
- `list` and `describe <id>` read the latest matching saved catalog without Gradle. A supervised execution saves all discovered cases, even when you ran only one. Choose the same runtime, task and JAR overrides, or use `--from RUN_ID` alone for a specific saved execution or preview. Saved catalogs are provisional and never decide which tests run.
- For the first catalog or after changing tests or mods, run `python3 tools/hqa list --refresh --accept-eula` for a dedicated server, or `python3 tools/hqa list --refresh --runtime client` for an integrated client. A [live preview](../reference/jvm-flags.md#horizonqapreview) starts Minecraft without running test bodies. Previews have a separate retention limit under `build/horizonqa/catalogs/`.
- `result` checks the saved launch and reports again without Gradle. Use the run ID or a report directory from this project. Keep the run in its original location with its [retention metadata](#storage-and-retention).
- `rerun --failed` selects only failed and timed-out IDs, including optional failures. It keeps the runtime, tasks, players, client preparation and JAR paths. Remove `--dry-run` and supply EULA acceptance again for a server. A clean run launches nothing. A missing ID rejects the entire exact selection. Incomplete evidence or custom Gradle arguments that cannot be replayed safely prevent automatic retries.

For a client, use `--runtime client --client-task :examples:runClient`. For multiplayer, pass `--runtime multiplayer`, the server task, a client or [preparation task](#prepare-a-shared-client-launch) and optionally `--players Alice,Bob`. Discover multiplayer cases on the server. For advanced launcher options use the Gradle tasks below.

### Limit resource use

Use `--workers 2` to limit workers in each Gradle build and `--offline` once all Gradle dependencies are cached. These CLI options apply to the supervisor and each target build.

For small example selections, try `--game-heap 2g` to limit the Java heap of **each** game process. The CLI and the three Gradle launchers accept a positive size ending in `m` or `g`. A retry preserves this setting. By default the RFG task controls heap size. Leave room for its initial heap, native memory, graphics and Gradle. A two-player run starts three game JVMs. A smaller heap can increase garbage collection or exhaust memory in a larger modpack. See [local checks](../contributing/index.md#keep-local-checks-small) for ways to avoid game launches.

On the [development machine used for the repeat measurements](repeating-tests.md#reproduce-the-full-pack-run), one isolated Java 17 server running seven examples peaked at 2.8 GiB with this limit. The [two-player chest example](multiplayer.md) with direct Java 8 clients and software rendering peaked at 10.2 GiB with the same limit. These are sampled sums of resident memory across all processes, including Gradle. Shared pages may count more than once.

### Machine-readable output

Add `--json` to any command for one JSON object on stdout. Gradle logs go to stderr. CLI schema 1 always includes `schemaVersion` and `exitCode`. The CLI's `runId` is the supervisor's `launchId`. Results include `reportDir`, `runtime` and, when available, `selectedIds`, `tests`, `issues`, `firstFailure` and `artifacts`. A dry run describes the requested selection in `request`. Only the game confirms which IDs exist.

The [exit codes](../reference/reports.md#exit-codes) are 0 for success, 1 for required failures and 2 for setup, launch or evidence errors. Check each test's status and required flag even on exit 0. A failed client shutdown overrides a passing server verdict.

## Launch from a consumer project

Supervision needs JDK 17+ and Python 3.9+ on Windows or Linux.
Minecraft uses the Java runtime selected by the consumer's RFG task.
Client launches on Linux also need the graphics environment described in [Client testing](client-tests.md). Dedicated servers do not.

Run the consumer's wrapper from its project directory:

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runClientTests \
    --project-root "$PWD" --client-task :runClient --tests mymod:ScreenTests
```

On Windows use `gradlew.bat` and pass the consumer's absolute directory to `--project-root`.
The task isolates the game and build outputs during launch, then removes the game and classpath by default. See [retention](#storage-and-retention) before relying on any saved files.
The same [launch options and result policy](#one-unattended-command) apply to source and archive use.

Python defaults to `python` on Windows and `python3` elsewhere.
Use `--python /absolute/path/to/python` or `-PhorizonQaPython=/absolute/path/to/python` to select an interpreter.
An unavailable interpreter produces an infrastructure failure. No interpreter fallback is attempted.

## One unattended command

From an HQA source checkout, select a test in the consumer project (`gradlew.bat` on Windows):

```sh
./gradlew -p scripts/client-tests runClientTests \
    --project-root /path/to/consumer --client-task :runClient --tests mymod:ScreenTests
```

The task creates a fresh report directory, starts the selected client task at 1280 by 720, selects the named tests, and enforces a 600-second wall-clock deadline. It writes `launch-result.json` with the existing exit codes: `0` for success, `1` for required test failure, and `2` for infrastructure failure or an incomplete run. Gradle itself returns a generic build failure for either nonzero result, so automation must inspect the JSON code.

### Select tests

All three launchers use prefix matching by default. Choose either `--tests` or `--all-tests`. The server and integrated client tasks also accept `--all-tests --preview` for discovery. To run only a complete ID or parameter row, pass
`--selection-mode exact` (or `-PhorizonQaSelectionMode=exact`) with `--tests`. For example,
`--selection-mode exact --tests 'mymod:ScreenTests.openAndReturn[small]'` selects one row.
The launcher passes the same selection mode to the runtime and the report verifier.

### Override dependencies for a run

If the consumer pins another Horizon-QA release, add `--horizon-qa-jar /absolute/path/to/horizonqa-dev.jar`.
For this invocation the init script replaces direct `com.github.GTNewHorizons:Horizon-QA` dependencies for compilation and development runs. No change to the consumer's build is needed.
It does not add a missing dependency or replace arbitrary file or transitive dependencies.
For production runs, supply the matching production JAR separately with `--runtime-mod`.

Before Minecraft starts, the init script checks for one Horizon-QA reporter and its status schema on the development classpath or in the production runtime mods.
If the schema is missing or incompatible, check `launch.log` and use the JARs and tools from the same build.

Client runs use turbo 1 to keep game ticks synchronized with rendering. Dedicated servers use the mod's default of 1.
Pass `--gradle-argument=--mcJvmArgs=-Dhorizonqa.turbo=10` to `runServerTests` to accelerate reported batches.

The launcher supplies `-PrunDir=<ReportDir>/game` before the target build configures its tasks.
Runtime plugins must respect this directory instead of allocating a second instance. The init script also sets
the selected RFG task's `workingDir`, so ordinary development tasks work without a plugin implementing `runDir`.

A production pack task can expose a `runtimeMods` task property of type `ConfigurableFileCollection` and prepare those JARs in `runDir`
before launch. For such tasks, pass the production HQA JAR through `--runtime-mod`, without the `-dev` classifier.
Repeat `--runtime-mod` for additional production JARs. Relative paths start at the consumer build root (`--project-root`), even for a subproject task such as `:pack:runClient`. The init script adds them to `runtimeMods`, leaving
development dependencies unchanged. Build the consumer's scenarios into its production test artifact as well.
The pack task owns materializing the pack, while HQA owns the report directory, process supervision and cleanup.

Use repeatable `--gradle-argument=-PusesMixinDebug=false` options for additional target build arguments. Each value remains one argument, without shell interpolation. Do not override client mode, selection, game directory, launch identity or report directory. The target build uses a private, single-use Gradle daemon so the supervisor never terminates a shared daemon.

### Deadlines and process failures

`--report-dir` must name a new directory. `--timeout-seconds` bounds the whole launch including Gradle preparation. `--shutdown-seconds` defaults to 20. On expiry the supervisor requests orderly shutdown with a marker and attempts a bounded thread dump of the identified client. After the grace period, it terminates only the wrapper and descendants observed as belonging to that invocation. This also covers a build that hangs before Minecraft starts. Missing or malformed reports, incomplete execution and forced termination produce launch code `2`.

The same inputs are available as Gradle properties: `horizonQaTests`, `horizonQaProjectRoot`, `horizonQaClientTask`, `horizonQaClientReportDir`, `horizonQaTimeoutSeconds`, `horizonQaShutdownSeconds`, `horizonQaJar` and `horizonQaPython`. The supervisor and the isolation init script support configuration cache.

When a forced stop is requested successfully, `launch-result.json` records each affected process in `forcedProcesses`. Entries include the PID, the shutdown or cleanup phase, and process metadata available to the supervisor. The launcher reports exit code `2` even if the game had already written a test verdict.

If launch or preparation throws, `launchError` records the original exception. A later storage cleanup failure is recorded separately as `storageError`.

The pinned Gradle runtime retries transient dependency repository failures up to five attempts, waiting 5, 10, 20 and 40 seconds between attempts. The repository's `gradle.properties` configures this for local builds and CI. Missing artifacts and authentication failures are not retried. This policy does not retry game scenarios or extend launcher deadlines.

## Isolated dedicated-server runs

Run the following command from the consumer root only if you accept the [Minecraft EULA](https://www.minecraft.net/eula). The launcher requires `--accept-eula` to prepare a fresh server.

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runServerTests \
    --project-root "$PWD" --server-task :runServer \
    --tests mymod:MachineTests --accept-eula
```

In the isolated game directory, the launcher writes `eula.txt` and sets `online-mode=false` and `white-list=false` in `server.properties`. This avoids RFG's interactive setup prompts and lets test players join even when the pack enables a whitelist. Other server properties are preserved. `runServerTests` skips network binding. `runMultiplayerTests` binds only to loopback. Multiplayer servers respect `allow-nether` so players in other dimensions can tick. Ordinary headless server tests keep Nether ticking disabled.

Server launches use `horizonqa.client=false`, CI mode, a void world, automatic execution and shutdown. Their default target is `:runServer`, configurable with `--server-task` or `horizonQaServerTask`. `horizonQaServerReportDir` configures their report directory. They share selectors, deadlines, process ownership, verification, storage options and retention with `runClientTests`. Window arguments and audio options apply only to clients. A server that exceeds its external deadline is terminated after the shutdown grace period, without the client's orderly-cancellation marker.

Supervised tasks default to fresh directories under the consumer's `build/horizonqa/`. Direct RFG `runClient` and `runServer` tasks do not opt into this storage policy. Their existing working directories and worlds remain under the caller's control.

## Isolated multiplayer runs

Use `runMultiplayerTests` when a scenario needs a dedicated server and separately controlled clients in the same world. Pass `--accept-eula` only if you accept the [Minecraft EULA](https://www.minecraft.net/eula).

The server binds to loopback port zero, publishes the port assigned by the operating system and keeps the listener open. The launcher creates the run directory and starts each client with its own username, working directory and classpath snapshot. The server starts the test sequence once all clients have joined and rendered the world.

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runMultiplayerTests \
    --project-root "$PWD" --accept-eula --players Alice,Bob \
    --server-task :runServer --client-task :runClient \
    --tests mymod:MultiplayerTests.checkPlayerNames
```

See the [chest walkthrough](multiplayer.md) for a step-by-step explanation. Run it from the HQA repository root.

```sh
./gradlew -p scripts/client-tests runMultiplayerTests \
    --project-root "$PWD" --accept-eula --players Alice,Bob \
    --server-task :examples:runServer --client-task :examples:runClient \
    --selection-mode exact \
    --tests horizonqaexamples:MultiplayerChestTests.chestUpdateReachesSecondClient
```

The default development tasks are `:runServer` and `:runClient`. Use `--server-task` and `--client-task` to choose the consumer's RFG tasks. Use `--report-dir` to choose the parent of the server report and the per-player directories. The multiplayer task does not read `horizonQaClientTask`, `horizonQaServerTask`, `horizonQaClientReportDir` or `horizonQaServerReportDir`. The normal EULA, preparation deadline, runtime retention and graphics requirements apply. Specify a comma-separated list of unique Minecraft usernames with `--players`. Client actions are dispatched through the private run directory and the game itself uses its real network connection.

### Prepare a shared client launch

To prepare all clients once, pass `--prepare-client-task` instead of `--client-task`. The selected preparation task must expose the same RFG run-task properties as a direct client launch (`cmdlineJvmArgs`, `assetsDirectory`, a writable `workingDir` and JavaExec classpath). HQA supplies a fresh `runDir` and the same runtime mod inputs.

HQA passes `-PhorizonQaClientLaunchFile=<absolute path>` to the preparation task only. The task creates the new parent directory outside `runDir` and writes a UTF-8 JSON object at that path with an absolute `javaExecutable`, a `mainClass`, and string arrays `classpath`, `jvmArgs` and `args`. The **game** Java executable must support `java @argfile` (Java 9 or newer). For a Java 8 game, select a direct `--client-task` instead. Keep the frozen classpath and native libraries in the directory containing the JSON file. Use absolute classpath entries. The game arguments must contain exactly one each of `--gameDir`, `--username`, `--uuid` and `--accessToken 0`.

The launcher runs the preparation task once, copies the game files into separate directories in parallel, and starts all participants using the prepared Java invocation. Clients load the game in parallel and join in player order, each after the previous player has rendered the world. Each client receives its own offline identity and HQA session properties. The prepared launch files are shared until all processes exit. The preparation log is under `prepared-client/`, and runtime retention applies to the template and client copies alike.

### Diagnose startup and shutdown

Scenarios run one at a time so they do not share control of the same players. HQA suppresses automatic pause when a client window loses focus. The server writes the run's JSON and JUnit verdict. Client logs are under `clients/player-<name>/`, with client action files and captures under `multiplayer/player-<name>/`. The launcher checks the server and client process exits before accepting the result. See the [multiplayer API](../reference/client-api.md#dedicated-server-multiplayer) for scenario authoring.

The server signals readiness at the end of a server tick after Forge finishes startup and the arrival area is ready. Each client gets up to three login attempts per run. If Minecraft displays a disconnect screen before that client renders its first world frame, HQA retries immediately and logs the reason in the client's `launch.log`. The next player waits for that frame. Retries share the launch deadline and never restart a scenario.

If all three attempts fail, a ready client disconnects, or a client exits before the launcher requests shutdown, the launcher stops the server and the remaining clients and reports an infrastructure failure. When the server exits, the launcher asks all clients to shut down. Game processes still running past the shutdown deadline are terminated.

If the server reports success but the launch exits with code 2, inspect `launch-result.json`. Its `clientExitCodes` maps each started player's name to the exit code of their launched process (the game JVM for prepared clients, the target Gradle process for direct tasks). A null code means the process was still alive when the report was written. `clientFailure` identifies an unexpected exit or disconnect. A client exiting nonzero during otherwise normal shutdown also fails the launch, even when the server's test report passed. See that player's `clients/player-<name>/launch.log` for the cause.

## Storage and retention

The portable launcher removes `game/` and `classpath/` after its owned processes stop, for successful and failed launches alike. JSON/XML reports, `artifacts/`, launch logs and thread dumps remain. Game logs and crash reports are copied to `diagnostics/logs/` and `diagnostics/crash-reports/` before removal.

To keep a file written by a test, use [`helper.artifact(...)`](writing-tests.md#keeping-files-from-a-test). Don't use `--keep-runtime-files` for that. It retains the full game and classpath, often over 1 GB per run, and is meant for inspecting a specific failure. Don't set it permanently in scripts. `--no-keep-runtime-files` overrides a repository default.

The server saves its world completely only while shutting down, after the tests end. If another run needs that world, copy it from `game/` in a `doLast` action of the launched Gradle task. It runs after the server exits and before the launcher removes `game/`:

```groovy
def savedWorld = providers.gradleProperty('savedWorld')
tasks.named('runServer') {
    doLast {
        if (savedWorld.present) ant.copy(todir: savedWorld.get()) { fileset(dir: new File(workingDir, 'world')) }
    }
}
```

By default, only the five most recently completed runs are retained for the same consumer project under the same report parent directory. Older runs are removed in full, including their reports and any retained game. Successful and failed runs share this limit. Set a positive `--retained-runs N` to change it.

A consumer can put defaults in its root `gradle.properties`:

```properties
horizonQaRetainedRuns=5
horizonQaKeepRuntimeFiles=false
```

Launcher options and launcher Gradle properties (`-PhorizonQaRetainedRuns=N`, `-PhorizonQaKeepRuntimeFiles=true`) override consumer defaults. Pass launcher properties directly, rather than through `--gradle-argument`. Group report directories under one parent to share its retention limit.

Retention runs at launch completion and only considers directories with matching launcher ownership metadata and completed launch results. Active runs, other projects and unmarked directories are excluded. Collection is serialized per report parent and never follows symbolic links during removal. Existing unmarked runs are not adopted or deleted. A process killed before completion leaves an unmarked directory for manual inspection. Cleanup errors fail the launch instead of reporting successful storage maintenance.

## Parallel client launches

Each launcher invocation uses `<ReportDir>/game` as its writable Minecraft directory. The companion Gradle init script sets the selected RFG task's `workingDir` before RFG calculates `--gameDir`. Configuration, options, logs and scratch saves therefore belong to one launch. `launch-result.json` records both `gameDir` and `launchId` alongside the existing result fields. The game directory starts fresh and does not copy settings or manually installed mods from the usual development run directory. Dependencies supplied by the build remain on its runtime classpath.

After the task's build dependencies finish, the init script snapshots classpath entries under the root project's and subprojects' configured build directories into `<ReportDir>/classpath`. This includes development JARs and classes/resource directories. The client uses those copies in the original classpath order, so subsequent rebuilds do not replace those artifacts underneath a running client. External dependency-cache entries remain shared. Outputs from independent included builds or other external file dependencies are outside this snapshot.

Run separate launcher invocations in parallel with distinct report directories, or omit `--report-dir` to generate one per invocation. Each process runs its selected batch serially through the existing runner. Distribute selectors between launches when splitting a suite. Launchers for the same project automatically serialize build preparation with a file lock, then release it when the classpath snapshot and game directory are ready. The next build can prepare while the previous game keeps running. Gradle retains its normal caches. Waiting for preparation counts toward the launch deadline.

This coordination covers launches through the portable launcher. Keep unsnapshotted external dependencies stable throughout the run, and do not delete an active report directory, including through `clean` when reports live under `build`. Unrelated build commands do not acquire the launcher's preparation lock.

## Verify a completed run

The supervisor always runs the shared verifier after the target process exits.
Its output is saved as `verification.log` alongside the game and launch reports.
Missing, stale, malformed, incomplete or contradictory evidence produces infrastructure exit `2`.

To verify reports produced by another launcher, set `launch_started_at` to the Unix timestamp recorded in seconds before that launch. Use the same selector as the original run.

```sh
python3 /path/to/unpacked/tools/verify-client-reports.py /path/to/reports \
    --tests mymod:ScreenTests --earliest "$launch_started_at"
```

For a supervised run, pass `--launch-id <id>` from `launch-result.json` to require both reports to identify that run. Their recorded exit codes must also agree.

For a [manual reported batch](repeating-tests.md#verify-each-command), pass `--selection-mode manual --tests` with the full case IDs you expect. The verifier checks the cases independently of the server's startup selectors. Omitting both options leaves the selection unchecked.
For an exact run, supply `--selection-mode exact` and the original `--tests` value to the verifier.
Both reports must confirm the mode. Older schema-5 reports that omit it in both files use prefix matching.
Exact runs require distinct IDs, reject unexpected cases and unresolved groups, and must account for
every requested ID on exit 0 or 1. Case order may differ.
The verifier accepts schema `5` only and checks:

- Matching JSON/JUnit identities, outcomes and counts
- The selected namespace, holder, ID prefix or parameter row
- Legitimate missing-mod family skips and explicitly permitted empty all-test runs
- Agreement of the reported outcome with required failures, timeouts, incomplete cases, errors and fatal issues
- Report paths belonging to the invocation and modification times after its start

Verification returns the report's exit code: `0` for success including optional failures, `1` for required failures,
and `2` for infrastructure or invalid evidence.
The supervisor additionally checks the owning process's completion and exit status.
The target Gradle process must exit `0` for a successful report and `1` for either nonzero HQA outcome.
Report verification alone does not prove a clean process exit.

## Build the archive

```sh
./gradlew hqaTools
```

The reproducible archive is written under `build/libs/` and is published with classifier `tools` and extension `zip`.
It contains the CLI, supervisor Gradle build, task discovery and isolation scripts, Python verifier, usage notes and license.
It does not package Minecraft, mods, dependency caches or a second process supervisor.
