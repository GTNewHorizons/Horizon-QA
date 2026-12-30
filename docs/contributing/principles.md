---
title: Design principles
description: Nine constraints that keep Horizon-QA code and tests clear, honest, portable, and diagnosable.
---

# Design principles

Use these nine constraints when designing tests and reviewing changes. Cite the principle number and explain the trade-off if a proposal conflicts with one.

## 1. Functional tests, not unit tests

Run tests in a real server or client environment. Keep the actual blocks, inventories and machine logic in the path being checked. If GregTech changes its behavior, the test should expose that change.

## 2. Mock supply, not validation

Tests may use any means necessary to satisfy a machine's input preconditions. What they must never do is bypass or reimplement recipe-gating, efficiency, or output-routing logic.

> Supply gets the machine into a testable state. Validation is what you are testing.

## 3. Role-based addressing

Tests reference *"the input bus"* and *"the energy hatch"*, never *"the block at `(1, 1, 2)`"*, as the primary API. Positions live in the structure template. Tests that hardcode coordinates break on any structure rotation or layout change.

## 4. Wait on state, not ticks

Assert against observable machine state: formed, processing, idle, exploded, stalled. Hardcoded tick counts are acceptable only as **timeout budgets** (the maximum you are willing to wait before failing), never as a proxy for "the recipe finished by now."

## 5. Negative tests are load-bearing

When a state must remain impossible, assert that invariant throughout the observation window. For example, a broken furnace that forms for one tick and immediately stops would pass a final-state check. See [Negative assertions](../guide/negative-tests.md).

## 6. Leave no trace

A test must not permanently mutate global registries, recipe maps, or player data. If a test requires a synthetic recipe or material, it must remove it during teardown. Global state mutation is the failure mode where one test silently poisons another, and the resulting flakiness is among the hardest to diagnose.

## 7. Tests organized by system, not by file

E2E tests live in a package hierarchy that mirrors the **system under test**, not the source class that implements it. Single-mod multiblock tests go under `multiblock/<machine-name>/`. Cross-mod compatibility tests go under `compatibility/<mod-a>_<mod-b>/`. The `examples/` directory in this repository is reserved for the framework's own documented examples.

See [Package layout](../reference/package-layout.md).

## 8. Failure output is part of the product

**Every failure must be diagnosable from the JUnit XML alone**. Include what went in, what state the machine was in, what was expected versus observed, and the event sequence leading up to the failure. If a contributor cannot identify the root cause from the XML report, the failure output is a bug. Fix it before merging the feature.

See [Test event log](../reference/events.md) and [JUnit reports](../reference/reports.md#junit-xml).

## 9. Prefer the smallest clear implementation

The best implementation is the least amount of code that remains correct, clear, and maintainable. Prefer precise names, small focused methods, and straightforward structure over extra abstraction or explanation.

Comments are for intent or constraints that the code cannot express clearly. Do not use them to restate behavior that better method and variable names can communicate. Before adding a comment that explains what code does, first make the code explain itself; retain the comment only when important context would otherwise be lost.
