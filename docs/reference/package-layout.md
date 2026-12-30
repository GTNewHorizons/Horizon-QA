---
title: Package layout
description: Conventions for where tests and structure assets live in consumer mods, plus a map of framework internals.
---

# Package layout

Use the development source sets that your game task loads. The paths below assume a consumer mod with the standard Gradle layout. See [packaging](../getting-started/mod-setup.md#4-choose-where-the-test-lives) before shipping the mod.

## Test code

Group tests by the behavior or system they exercise. Use valid Java package names, such as `multiblock/blast_furnace`.

```text
src/main/java/<base>/tests/
  multiblock/<machine>/     ← single-mod multiblock tests
  compatibility/<modA>_<modB>/   ← cross-mod scenarios
```

Keep client-only holders separate from classes that a dedicated server loads. Reserve the `examples/` name for the framework’s own demonstrations.

## Structure assets

```text
src/main/resources/assets/<modid>/horizonqastructures/
  <path>.json
  <path>.snbt   (optional; text structure data)
  <path>.nbt    (optional fallback; binary structure data)
```

Template reference: `@GameTest(template = "path")` with `@GameTestHolder("<modid>")` resolves to `<modid>:path`.

## Test IDs and CI

A [test ID](annotations.md#test-id-format) identifies the same case in each of these places.

- `/horizonqa run <id>`
- `TEST-horizonqa.xml`
- Console batch summaries

Keep the holder `value` equal to your mod id unless you have a strong reason to namespace tests separately; diverging makes results harder to trace back from CI.

## Framework internals (contributors)

| Package      | Role                                                               |
|--------------|--------------------------------------------------------------------|
| `api`        | Public test-author API, annotations, positions, and typed events   |
| `api.client` | Client scenarios, targets, windows and multiplayer action registration |
| `client` | Automated client, manual lab and multiplayer client runtimes |
| `api.gt`     | GregTech helpers, time-warp, typed hatches, buses, and `Multiblock` |
| `asm`        | Forge loading plugin and annotation-discovery bootstrap            |
| `command`    | `/horizonqa` command handling                                      |
| `internal`   | Registry, selection, grid, test instances, sequences, and runners  |
| `item`       | Horizon Wand state and interaction                                 |
| `network`    | Client/server messages used by wand labels and selection editing   |
| `report`     | Console, JUnit XML, status JSON, and atomic report writing          |
| `structure`  | Template loading, placement, rotation, and export                   |
| `visual`     | Overlays, beacons, labels and block differences. Some classes such as `SelectionBoxRenderer` run on the server. |
| `visual.editor` | Horizon Wand editor UI, freecam, gizmos, and editor input        |
| `world`      | Dedicated void world type and chunk provider                       |
| `mixin`      | Server lifecycle, shutdown, networking, and world hooks            |

See [Contributing](../contributing/index.md) for design constraints on changes to these packages.

```mermaid
---
config:
  flowchart:
    nodeSpacing: 14
    rankSpacing: 32
    padding: 8
---
flowchart TB
  accTitle: Framework component map
  accDescr: Bootstrap, author API, and fixture subsystems converge on runtime, observability, Minecraft, client overlays, and reports.
  author["Author API"] --> runtime["Test runtime"]
  bootstrap["Bootstrap"] --> runtime
  fixtures["Fixtures"] --> runtime
  runtime --> observability["Results and events"]
  runtime --> minecraft["Minecraft<br/>and Forge"]
  author --> gregtech["GregTech"]
  fixtures --> minecraft
  observability --> client["Client<br/>overlays"]
  observability --> ci["Console, XML<br/>and JSON"]
```

Keep Minecraft client and LWJGL references behind the client proxy or a narrow client-only method. Package names alone do not identify the loading side.
