---
title: How Horizon-QA works
description: Follow a Java test from discovery to a result and choose the runtime that can observe the behavior.
---

# How Horizon-QA works

A **GameTest** is an annotated Java method. A **holder** groups methods under a namespace. A **fixture** is the initial world state. HQA places it in a cleared region called a **cell**, then calls the method on the server thread. A **case** is one execution of that method, or one row of a parameterized method.

## From a method to a result

Take [the stone test](../getting-started/first-test.md). Its holder supplies the namespace `mymod`. Discovery creates the ID `mymod:StructureTests.singleStonePresent`. When selected, the test loads `mymod:single_stone`, resolves its `stone` label and checks the block in the world. It can pass before the first counted tick.

A machine test can take longer. The method sets up inputs and schedules work, then returns control to Minecraft. HQA observes each tick until the test succeeds, fails, skips or runs out of time. Cleanup can still change the result if shared state cannot be restored.

```mermaid
flowchart TD
    accTitle: How command and reported runs differ
    accDescr: Discovery produces a catalog. Interactive commands launch cells directly. Reported runs group cases and invoke batch hooks. Both paths use the same test and cleanup model.
    Catalog["Discover and validate cases"] --> Select{"Run type?"}
    Select -->|Interactive| Direct["Launch cells"]
    Select -->|Reported| Batch["Start batch<br/>and run setup"]
    Direct --> A["Place fixture,<br/>run and clean up"]
    Batch --> B["Place fixture,<br/>run and clean up"]
    A --> Inspect["Inspect cells<br/>and logs"]
    B --> Hooks["Run teardown<br/>and finish batches"]
    Hooks --> Reports["Write JUnit XML<br/>and status JSON"]
```

An interactive command starts the selected cases directly. A reported run groups them into batches, calls the setup and teardown hooks and writes results. Both paths use the same fixture placement and case cleanup.

## Which runtime can see the behavior?

| Question | Runtime | What you can observe |
|---|---|---|
| Did a real recipe run and route output? | [Dedicated server](../guide/gtnh-api.md) | Machine state, inventories and events |
| Where did this fixture fail? | [Interactive server](../getting-started/enable-and-run.md#inspect-and-rerun-a-failure) | Placed cells, labels and overlays |
| Did the GUI respond to the click? | [Automated client](../guide/client-tests.md) | A client and its integrated server, including rendered frames |
| Did the second player see the update? | [Multiplayer](../guide/multiplayer.md) | A dedicated server and multiple independent clients |
| How does this setup feel to a player? | [Manual lab](../guide/manual-labs.md) | A prepared world under human control, with no automatic verdict |

## Explore the model

- [Runtime lifecycle](runtime-lifecycle.md) explains how discovery, selection, placement and cleanup affect a case.
- [Execution model](execution-model.md) explains batch ordering, START and END phases and the clocks used by GregTech.
- [Fixtures and isolation](fixtures-and-isolation.md) explains what the grid protects, what remains shared and how coordinates change.
- [Design principles](../contributing/principles.md) explains why tests supply preconditions while the real game decides the outcome.
