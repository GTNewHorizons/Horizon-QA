# Horizon-QA test tools

Use this archive to run one integrated client, a dedicated server or a multiplayer session from a GTNH mod project. It includes the Gradle supervisor, the schema 5 JSON/JUnit verifier and an offline structure checker. See the [portable tools guide](https://www.gtnewhorizons.com/Horizon-QA/guide/client-tools/) for all options.

## Requirements

Use a Gradle project with Horizon-QA installed, JDK 17+ for supervision and Python 3.9+ for verification.
Minecraft uses the Java version selected by the consumer's RFG task: `:runClient` or `:runServer`, unless `--client-task` or `--server-task` names another one.

Unpack the versioned Maven artifact `com.github.GTNewHorizons:Horizon-QA:<version>:tools@zip` outside the consumer's source tree.
Run commands from the consumer root. Replace the unpacked path, task names and test IDs with the ones in your project.

## Use the command line

Run `python3 /path/to/unpacked/tools/hqa doctor` from the consumer root to find the runtime tasks. On Windows use `python`. Use matching versions of the tools and mod. Replace the example task and ID with your own.

```sh
python3 /path/to/unpacked/tools/hqa run mymod:StructureTests.singleStonePresent --exact --server-task :runServer --dry-run
```

To launch, remove `--dry-run` and add `--accept-eula` only if you accept the [Minecraft EULA](https://www.minecraft.net/eula). Use `--runtime client --client-task :runClient` for an integrated client, or `--runtime multiplayer` with both tasks for multiplayer. Select IDs explicitly or pass `--all`. Group exact IDs in one invocation to share startup.

Use `--workers 2` to limit Gradle workers per build. Check the game JDK and configured heap for each task with `doctor`. The CLI and Gradle launchers accept `--game-heap 2g` to set the maximum Java heap per game process. Leave it unset to keep the project's normal settings, especially for larger packs.

Each supervised run saves the full runtime catalog when selection succeeds. Use `list` or `describe ID` with the same runtime, task and JAR choices to read it offline, or add `--from RUN_ID` alone to select a saved launch. Saved catalogs are provisional. To discover tests before the first run or refresh after changes, use `list --refresh` with the launch options, including EULA acceptance for a server. This starts Minecraft without running tests. Previews are retained separately in `build/horizonqa/catalogs/`.

Check a completed launch with `result RUN_ID --json`. Use `rerun --failed RUN_ID --dry-run` to inspect the exact retry selection. Failed and timed-out cases include optional tests. Retries reuse tasks, players and JAR paths. Repeat custom Gradle arguments manually through the original launcher. See the [CLI guide](https://www.gtnewhorizons.com/Horizon-QA/guide/client-tools/#use-the-hqa-command) for options and exit codes.

## Run an integrated client

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runClientTests \
    --project-root "$PWD" --tests mymod:ScreenTests
```

Use `gradlew.bat` on Windows and pass the consumer's absolute path to `--project-root`.
Launchers and the standalone verifier default to prefix matching. Pass `--selection-mode exact` with
`--tests` to require complete test IDs, including row suffixes, and reject extra cases.
If the consumer pins a different Horizon-QA version, add `--horizon-qa-jar /absolute/path/to/horizonqa-dev.jar` to replace direct Horizon-QA Maven dependencies for this build only.
Use the matching production JAR via `--runtime-mod` for production tasks. A missing, duplicate or incompatible reporter stops the launch before Minecraft starts. Check `launch.log` for details.

## Run a server or multiple players

Both commands create a fresh dedicated server. Use `--accept-eula` only if you accept the [Minecraft EULA](https://www.minecraft.net/eula). Multiplayer also requires a graphics context for each client.

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runServerTests \
    --project-root "$PWD" --server-task :runServer --accept-eula \
    --selection-mode exact --tests mymod:StructureTests.singleStonePresent
```

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runMultiplayerTests \
    --project-root "$PWD" --server-task :runServer --client-task :runClient \
    --accept-eula --players Alice,Bob --tests mymod:MultiplayerTests
```

The server writes the case reports. For multiplayer, check `clientExitCodes` and `clientFailure` in `launch-result.json` as well. A client shutdown failure can invalidate a passing server verdict.

Relative `--runtime-mod` paths start at `--project-root`. For dedicated servers, forward a turbo setting with `--gradle-argument=--mcJvmArgs=-Dhorizonqa.turbo=10`. Integrated clients require global turbo 1.

## Storage and deadlines

All three tasks default to new directories under the consumer's `build/horizonqa/` and share the storage policy below.
Direct RFG `runServer`/`runClient` tasks keep their caller-managed working directories.
The supervisor isolates game directories and classpath snapshots, bounds process ownership and supports cancellation.
Each report directory must be new.
`--timeout-seconds` defaults to 600 and `--shutdown-seconds` to 20.

After processes stop, game logs and crash reports are preserved under `diagnostics/`, and `game/` and `classpath/` are removed.
Reports and `artifacts/` remain. Tests keep their own files with `helper.artifact(...)`.
Use `--keep-runtime-files` only to inspect a specific failure. It retains the full game, often over 1 GB per run.
Only the latest five completed launches for the same project and report parent are retained, including failures.
Older runs are removed in full. Override the count with `--retained-runs N` (positive integer).
Consumer root `gradle.properties` can set `horizonQaRetainedRuns=5` and `horizonQaKeepRuntimeFiles=false`.
Launcher options and launcher `-P` properties override those defaults. `--no-keep-runtime-files` disables a configured debug instance.
Active and unmarked directories are excluded from retention. Existing runs without ownership metadata require manual cleanup.

## Verify reports

Python defaults to `python` on Windows and `python3` on other platforms.
Select a particular interpreter with `--python /path/to/python` or `-PhorizonQaPython=/path/to/python`.
No interpreter fallback is attempted.
Verifier output is retained in the run's `verification.log`.

To verify an existing run, set `launch_started_at` to the Unix timestamp recorded in seconds before that launch. On Windows, use `python`.

```sh
python3 /path/to/unpacked/tools/verify-client-reports.py /path/to/reports \
    --tests mymod:ScreenTests --earliest "$launch_started_at"
```

For an exact run, also pass `--selection-mode exact` and the original full IDs to the verifier.
For a manual reported batch, pass `--selection-mode manual --tests` with the expected full case IDs. Verify at the original paths, then move both files aside before the next command. A launch ID can be shared by multiple commands on the same server.
Pass `--launch-id <id>` to bind both reports to a particular supervised launch. The supervisor separately checks process termination.

The verifier checks current schema-5 JSON and JUnit, selected IDs including parameter rows, class and method names, counts, paths and freshness. It rejects exit codes inconsistent with the cases or fatal issues.
Optional failures remain exit 0, required failures exit 1, and invalid or incomplete evidence exits 2.
The supervisor also checks process completion and retains `launch-result.json` with the precise result code.
Gradle itself returns a generic failed task for either nonzero result.

## Check an exported structure

From the unpacked directory, check a layout and its data files without starting Minecraft. This needs Python 3.10 or newer.

```sh
python3 -m tools.hqa_fixture validate /path/to/structure.json
```

It exits 0 when the offline checks pass and 2 otherwise. Use `inspect` instead of `validate` to print the size, palette and labels.

The consumer project supplies Minecraft, its mods, the Gradle wrapper and the runtime configuration that loads HQA and your tests.
