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
| Report verifier | `python3 -B tools/test_verify_client_reports.py` |
| Selection preview | With a configured, stopped examples server, `python3 examples/src/test/python/check_selection_preview.py` compares preview and execution through repeated server launches |
| Documentation | [Install the pinned dependencies](documentation.md#build-and-review) and run `mkdocs build --strict` |

## Before opening a pull request

- Describe the behavior, the selected case IDs and the observed results. Distinguish deliberate optional failures from new regressions.
- Confirm that every change to shared state has cleanup, including failed setup and skipped cases.
- Check that a failure explains the input, expected and actual state, and relevant events in JUnit XML.
- For an author-facing change, update [the relevant documentation](documentation.md) and [examples](examples-mod.md#add-an-example). Follow the [compatibility policy](../reference/versioning.md).
- For a result change, verify console, XML and JSON together, including required failures, optional failures, skips and infrastructure errors. Bump the schema version for a breaking change to JSON shape or meaning.
