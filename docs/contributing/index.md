---
title: Contributing
description: Setup, review expectations, and the bar for changes to Horizon-QA itself.
---

# Contributing

This section is for **framework contributors** and reviewers. Mod authors adopting the framework should start at [Getting started](../getting-started/index.md).

## Before you open a PR

1. Read [Design principles](principles.md). If a change conflicts with one of them, cite the principle number in the PR description and explain why.
2. Read the [Clean-room policy](legal.md): **no modern Minecraft decompiled source** under any circumstances.
3. Run the relevant tests via `examples`.
4. Update the documentation if you change author-facing behavior (annotations, commands, events, JVM flags).

## Development setup

```bash
git clone https://github.com/GTNewHorizons/Horizon-QA.git
cd Horizon-QA
./gradlew :examples:runServer
```

The [offline structure checker](../guide/structures.md#inspect-and-validate-offline) has a separate test suite. Run `python3 -m unittest tools.tests.test_hqa_fixture` from the repository root with Python 3.10 or newer. The suite shares fixtures with the Java loader tests and runs independently of Gradle.

Documentation preview:

```bash
pip install -r requirements.txt
mkdocs serve
```

The site is served at `http://127.0.0.1:8000` with live reload.

## Pull request checklist

- [ ] Behavior matches an existing design principle or extends one deliberately
- [ ] Failure output remains actionable (event log + JUnit XML)
- [ ] Public API changes follow the versioning policy and are documented
- [ ] Examples mod updated if the feature is user-visible
- [ ] MkDocs pages updated for author-facing changes

## Edit documentation

Documentation articles have an **Edit this page** action (Material `content.action.edit`) pointing at `docs/` on GitHub. The homepage intentionally omits it. Use the action on the page you are changing; the PR diff is the review surface.

## Related links

- [Examples mod](examples-mod.md)
- [Repository](https://github.com/GTNewHorizons/Horizon-QA)
- [Published docs](https://www.gtnewhorizons.com/Horizon-QA/)
