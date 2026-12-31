---
title: Guides
description: Find a how-to guide for a server test, fixture, client, multiplayer session, CI job or failed run.
---

# Guides

If you have never run a test, start with the [one-block tutorial](../getting-started/index.md). If you are adapting an existing suite, choose a task below.

## Author a server test

| Task | Guide |
|---|---|
| Choose a success condition, handle optional mods and restore state | [Write a test](writing-tests.md) |
| Repeat the same check for several inputs | [Parameterize a test](parameterized-tests.md) |
| Build, label, export or validate a fixture | [Structure templates](structures.md) |
| Form a multiblock, supply EU and check output | [GregTech multiblocks](gtnh-api.md) |
| Catch a bad state that lasts a single tick | [Negative assertions](negative-tests.md) |
| Deliver input before a world tick or wait for a change | [Sequences and timing](sequences.md) |
| Give a coding assistant the relevant constraints and evidence | [AI assistant guide](ai-assistants.md) |

## Work with clients

- [Write a client test](client-tests.md) for a screen or client-side effect.
- [Find a control, send input and capture a frame](client-input.md).
- [Prepare a manual laboratory](manual-labs.md) for a player to explore.
- [Verify a change across multiple clients](multiplayer.md).

## Run and diagnose

- [Select tests and publish CI reports](ci.md).
- [Launch isolated games and verify the reports](client-tools.md).
- [Fix missing tests, commands, fixtures or reports](troubleshooting.md).
- [Trace a failure and reproduce it in the world](debugging.md).
- [Repeat a local server test and check which state carries over](repeating-tests.md).

See the [reference](../reference/index.md) for method signatures, flags and result fields.
