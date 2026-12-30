---
title: Reference
description: Look up Horizon-QA annotations, Java helpers, commands, JVM settings, result fields, event types and compatibility.
---

# Reference

## Java API

| Look up | Reference |
|---|---|
| Method signatures, defaults, holder validation, IDs and batch hooks | [Annotations](annotations.md) |
| Coordinates, assertions, completion, cleanup and world access | [GameTestHelper](helper-api.md) |
| Controller, bus, hatch and recipe operations | [GregTech helper guide](../guide/gtnh-api.md) |
| Client sessions, targets, gestures and multiplayer actions | [Client API](client-api.md) |
| All public types and overloads | [Generated Javadoc](https://www.gtnewhorizons.com/Horizon-QA/javadoc/) |

## Running and reporting

| Look up | Reference |
|---|---|
| `/qa` syntax, permission level and command availability | [Commands](commands.md) |
| Mode defaults, selection, preview and report paths | [JVM properties](jvm-flags.md) |
| JSON schema, JUnit outcomes, diagnostics and timing | [Report formats and exit codes](reports.md) |
| Event types, logical time and controller state changes | [Test event log](events.md) |

## Files and compatibility

- [Package layout](package-layout.md) maps mod sources, resources and framework internals.
- [Structure format](../guide/structures.md#format) covers JSON, sidecars and portable item data.
- [Versioning](versioning.md) describes API guarantees and deprecation.
