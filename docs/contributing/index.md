---
title: Contributing
description: Set up a Horizon-QA checkout, verify framework changes and update the public documentation.
---

# Contributing

This page covers work on HQA itself. To add tests to another mod, start with [Getting started](../getting-started/index.md).

## Development setup

Use Git, the checked-in Gradle wrapper and the JDK specified by [`.java-version`](https://github.com/GTNewHorizons/Horizon-QA/blob/master/.java-version). Gradle also needs access to the project’s Java toolchains and mod repositories. Minecraft 1.7.10 targets Java 8 bytecode. Jabel permits newer syntax while JDK API calls must remain compatible with Java 8.

```bash
git clone https://github.com/GTNewHorizons/Horizon-QA.git
cd Horizon-QA
./gradlew build
```

The build compiles the framework and examples and runs unit tests and style checks. To verify the game runtime, [run a bundled test](../getting-started/index.md#try-it-in-the-horizon-qa-repository). The first launch may need interactive setup. Use disposable worlds because test placement clears part of the world.

Before contributing code, read the [nine design principles](principles.md) and [clean-room policy](legal.md). See the [package map](../reference/package-layout.md#framework-internals-contributors) for implementation entry points.

## Verify the change

| Changed area | Check from the repository root |
|---|---|
| Java code and build configuration | `./gradlew build` |
| Runtime behavior, mixins, fixtures or GregTech | Run a [focused example](examples-mod.md) in the appropriate runtime and check both reports |
| Public Java API | `./gradlew javadoc`, the matching reference page and a runnable example |
| Structure loader or offline fixture checker | `./gradlew test` and `python3 -m unittest tools.tests.test_hqa_fixture` with Python 3.10+. Both read the [shared fixtures](https://github.com/GTNewHorizons/Horizon-QA/tree/master/src/test/resources/assets/horizonqatest/horizonqastructures/shared), so add a valid or invalid case there when the accepted format changes |
| CLI and report verifier | `python3 -B -m unittest tools.tests.test_hqa_cli tools.test_verify_client_reports` |
| Selection preview | With a configured, stopped examples server, `python3 examples/src/test/python/check_selection_preview.py` compares preview and execution through repeated server launches |
| Documentation | [Install the pinned dependencies](documentation.md#build-and-review) and run `mkdocs build --strict` |

## Keep local checks small

Start with the changed area and run the complete build before submitting Java or build changes. Preserve Gradle outputs between edits. A clean checkout can prepare patched Minecraft classes for both the framework and examples even when no game starts.

- **Python or docs** — use the corresponding checks above. Neither needs a game or Gradle daemon.
- **Java** — run a focused test while iterating, for example `./gradlew --max-workers=2 :test --tests '*RunResultTest'`. Use `./gradlew --build-cache --max-workers=2 build` for full verification. Add `--offline` only with cached dependencies. Use `--no-daemon` for a one-off check when retaining a JVM after the build is undesirable.
- **Game behavior** — group compatible exact IDs in [one launch](../guide/client-tools.md#use-the-hqa-command). Use a dedicated server unless the behavior needs rendering, input or real player connections. Run launches sequentially. Direct multiplayer adds a game and a separate Gradle build per player. Each isolated launch also copies project outputs. Keep the default cleanup enabled.
- **Selection changes** — start with `./gradlew --max-workers=2 :examples:test --tests '*SelectionPreviewTest'`. The full preview comparison boots the examples server twelve times. For one parameterized row, `python3 examples/src/test/python/check_selection_preview.py SelectionPreviewTest.test_voltage` starts it twice. For an existing catalog, `tools/hqa describe ID` starts no JVM. Use `--refresh` only when you need live discovery.

Gradle worker limits apply per build. They do not cap Minecraft or JVM garbage collection. On a busy machine, try a command-scoped processor count with supported JDKs, for example `JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=4 ./gradlew --no-daemon --max-workers=2 build` in Bash. This affects the JVM's thread sizing and can increase elapsed time.

For repeated checks of one server case, [compare fresh and reused servers](../guide/repeating-tests.md). Stop the game when you finish to release its memory. Keep the final check isolated.

## Before opening a pull request

- Describe the behavior, the selected case IDs and the observed results. Distinguish deliberate optional failures from new regressions.
- Confirm that every change to shared state has cleanup, including failed setup and skipped cases.
- Check that a failure explains the input, expected and actual state, and relevant events in JUnit XML.
- For an author-facing change, update [the relevant documentation](documentation.md) and [examples](examples-mod.md#add-an-example). Follow the [compatibility policy](../reference/versioning.md).
- For a result change, verify console, XML and JSON together, including required failures, optional failures, skips and infrastructure errors. Bump the schema version for a breaking change to JSON shape or meaning.
