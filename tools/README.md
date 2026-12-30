# Horizon-QA test tools

This archive contains the shared Gradle client/server supervisor and the schema-5 JSON/JUnit verifier used by Horizon-QA CI.
It requires a Gradle consumer project with Horizon-QA installed, JDK 17+ for supervision, and Python 3.9+ for verification.
Minecraft uses the Java version selected by the consumer's RFG task.

Unpack the versioned Maven artifact `com.github.GTNewHorizons:Horizon-QA:<version>:tools@zip` outside the consumer's source tree.
From the consumer directory, run:

```sh
./gradlew -p /path/to/unpacked/scripts/client-tests runClientTests \
    --project-root "$PWD" --client-task :runClient --tests mymod:ScreenTests
```

Use `gradlew.bat` on Windows and pass the consumer's absolute path to `--project-root`.
Launchers and the standalone verifier default to prefix matching. Pass `--selection-mode exact` with
`--tests` to require complete test IDs, including row suffixes, and reject extra cases.
If the consumer pins a different Horizon-QA version, add `--horizon-qa-jar /absolute/path/to/horizonqa-dev.jar` to replace direct Horizon-QA Maven dependencies for this build only.
Use the matching production JAR via `--runtime-mod` for production tasks. A missing, duplicate or incompatible reporter stops the launch before Minecraft starts. Check `launch.log` for details.
For an isolated dedicated server, select `runServerTests --server-task :runServer` instead and explicitly pass `--accept-eula` after accepting the Minecraft EULA at https://www.minecraft.net/eula.
Server mode uses CI void-world behavior without client window/audio settings or interactive RFG setup prompts.
In both modes, relative `--runtime-mod` paths start at `--project-root`. For dedicated servers, forward a turbo setting with `--gradle-argument=--mcJvmArgs=-Dhorizonqa.turbo=10`. Clients always use turbo 1.

Both modes default to new directories under the consumer's `build/horizonqa/` and share the storage policy below.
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

Python defaults to `python` on Windows and `python3` on other platforms.
Select a particular interpreter with `--python /path/to/python` or `-PhorizonQaPython=/path/to/python`.
No interpreter fallback is attempted.
Verifier output is retained in the run's `verification.log`.

To verify an already completed run:

```sh
python /path/to/unpacked/tools/verify-client-reports.py /path/to/reports \
    --tests mymod:ScreenTests --earliest "$launch_started_at"
```

`launch_started_at` must contain the Unix timestamp recorded before launch.
Pass `--launch-id <id>` to bind both reports to a particular supervised launch. The verifier checks the reported exit code against the case outcomes and fatal issues. The supervisor separately enforces clean process termination.

The verifier checks current schema-5 JSON and JUnit, selected IDs including parameter rows, class and method names, counts, paths and freshness. It rejects exit codes inconsistent with the cases or fatal issues.
Optional failures remain exit 0, required failures exit 1, and invalid or incomplete evidence exits 2.
The supervisor also checks process completion and retains `launch-result.json` with the precise result code.
Gradle itself returns a generic failed task for either nonzero result.

The ZIP does not contain Minecraft, mods, caches, a consumer wrapper or another process launcher.
Install Horizon-QA and test classes through the consumer's ordinary runtime configuration.
