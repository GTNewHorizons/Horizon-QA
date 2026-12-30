---
title: Structure templates
description: Export, format, placement, and rotation of GameTest structure templates.
---

# Structure templates

A fixture is the world state a test starts from. Use Java setup for a few simple blocks. Export a template when the layout, orientation, labels or stored state matter. A template consists of JSON and an optional companion data file (a **sidecar**).

## Choosing between `setBlock` and an exported template

| Starting state | Use |
|---|---|
| A few blocks the test creates and owns | Omit `template` and call `helper.setBlock` |
| One labeled block with no stored state | A [minimal JSON fixture](../getting-started/first-test.md#1-create-a-one-block-fixture) |
| A GT multiblock with survival construction | [Generate a candidate fixture](gtnh-api.md#generate-a-gt-fixture), then review and save both files |
| Machines, covers, wiring, entities or inventory contents | Export from the target pack with the Horizon Wand |
| A reusable layout that must work after rotation | Export once and vary `@GameTest(rotation = ...)` |

## Export workflow

This walkthrough creates `mymod:multiblock/ebf`. Use an interactive development world and a client with HQA installed. You need permission level 2 and a Horizon Wand.

1. Build the furnace, including hatches, facings and any state the test needs.
2. Hold the wand. Left-click one corner and right-click the opposite corner. Include the complete machine and any entities you want to keep.
3. Aim at the controller and press ++l++ to name it `controller`. Repeat for the positions your test uses, such as `input_bus` and `energy_hatch`.
4. Run `/qa labels list`. Check each label and fix any outside the selection.
5. Run `/qa export multiblock/ebf`. The path omits the namespace and extension. Find the output under `horizonqastructures/multiblock/` in the server's working directory.
6. Copy `ebf.json` and its generated `ebf.snbt` or `ebf.nbt`, if present, into `src/main/resources/assets/mymod/horizonqastructures/multiblock/`.
7. [Validate the export](#inspect-and-validate-offline), rebuild resources, restart the game and run a test that uses the fixture. The test should reach the controller by label.

!!! warning "Replace the layout and its state together"

    Check the destination for older files belonging to this template, including legacy sidecars. A stale `.snbt` takes precedence over a fresh `.nbt`. Keep only the data from the new export, even when it produced JSON alone. Commit the layout and state together.

### Adjust the selection in the editor

Press ++f10++ with the wand held. The world stays live. Use movement keys to fly, ++space++ and ++shift++ to move vertically and sprint to move faster. Hold the right mouse button to look around.

| Control | Effect |
|---|---|
| **Move selection** | Drag a colored arrow to move the bounds and labels together along that axis. |
| **Resize selection** | Drag a cube handle to move one face. Labels stay at their world positions. Check the panel for labels left outside. |
| **Add label** | Click a block and enter a name. Hold ++shift++ to target adjacent air. |
| **Move label**, **Rename**, **Delete** | Select a label row, then drag its arrows or choose an action. |

The tools snap to whole blocks. Press ++f10++ again or ++esc++ to leave the editor. If you are placing a label, the first ++esc++ cancels placement.

### Revise a packaged template

Aim at a free area and run `/qa load mymod:multiblock/ebf`. This places the classpath fixture, restores its labels to the wand and remembers the path. Make your changes, check `/qa labels list`, then run `/qa export`. Repeat the copy and verification steps above. See [command syntax](../reference/commands.md#template-edit-loop) for rotation and targeting.

## On-disk layout

The loader reads classpath resources. Exporting into the game directory alone does not update them.

```text
src/main/resources/assets/mymod/horizonqastructures/multiblock/
  ebf.json
  ebf.snbt     # only if the export chose text data
  ebf.nbt      # only if it chose binary data
```

Inside a `@GameTestHolder("mymod")` class, use a relative template name. This method checks formation with the real GregTech controller.

```java
@GameTest(template = "multiblock/ebf")
public static void forms(GameTestHelper helper) {
    helper.gtnh().multiblock(helper.pos("controller")).assertFormed();
    helper.succeed();
}
```

## Inspect and validate offline

Pass the path to a saved JSON layout. Run the command from the Horizon-QA repository root, or from the directory where you unpacked the [tools ZIP](client-tools.md). Python 3.10 or newer is the only dependency. Both commands read the layout and its neighboring data files without modifying them or starting Minecraft.

```bash
fixtures=examples/src/main/resources/assets/horizonqaexamples/horizonqastructures
python3 -m tools.hqa_fixture inspect "$fixtures/ebf.json"
python3 -m tools.hqa_fixture validate "$fixtures/ebf.json" --json
```

`inspect` shows the dimensions, palette and coordinate labels. For the furnace, look for `3 × 4 × 3`, `gregtech:gt.blockmachines`, `controller` at `[1, 0, 0]` and the selected file `ebf_tiles.nbt`. Use `validate` for a shorter check. An absolute path to a fixture in another project works too.

Both commands check the format version, positive integer dimensions, layer and row counts, row widths, single-character palette keys and references, label names and bounds. A location such as `$.layers[2][1][0]` identifies layer Y=2, row Z=1, column X=0.

The checker selects `.snbt` first, then combined `.nbt`, then whichever of `_tiles.nbt` and `_entities.nbt` exist. A layout can also stand alone. The checker lists selected files even if the layout is unreadable. A malformed selected file is an error even when a lower-priority file would work.

In 1.7.10 SNBT, keep keys bare, including those with spaces. Quoting `tiles` or `entities` makes the loader ignore that data. A colon inside a quoted list entry such as `Lore: ["Owner: Alex"]` breaks parsing. Removing the quotes drops the text before the colon. Re-export the structure so Horizon-QA can choose binary NBT for that data.

Add `--json` to either command for one report on stdout. The report includes `schemaVersion` (currently 1), `file`, `formatVersion`, `size`, `palette`, `labels`, `dataFiles`, `valid` and `exitCode`. The command exits with `0` when offline checks pass or `2` for invalid or unreadable input.

- `errors` gives the file, location and message for each problem. For repeated unknown palette symbols, it gives the first location and total count. Binary offsets count bytes in the decompressed NBT.
- `skipped` identifies unused data and checks that lacked required input. Examples include misspelled layout fields, tiles outside the layout and earlier entries replaced by a later tile at the same coordinates. An invalid size prevents checking layer dimensions and label bounds.
- `unverified` lists checks that require a running pack, including registry lookups, mod-specific names and NBT, entity spawning and machine formation. A tile at a valid position can still fail placement if the block there is air or lacks tile entity support.

The checker reads exported SNBT and gzip-compressed NBT, checks tile and entity containers, and flags unsafe legacy numeric ItemStack IDs. It catches some hand edits the game would silently coerce or discard, such as a tile list entry with nonnumeric coordinates. It rejects duplicate JSON or SNBT keys to prevent one entry from overwriting another. Stick to the export format when editing by hand. The checker rejects JSON comments and indexed SNBT lists such as `tiles: [0:{...}]`, even though the game can read them.

A passing layout can still describe a broken machine. For example, `ebf_no_coils.json` passes offline even though the furnace cannot form. Run the corresponding [GameTest](ci.md) in the pack to check behavior.

## Format

`size` is `[width, height, depth]` in X, Y, Z order. In `layers[y][z]`, each character is a block along X. The symbol `.` denotes air. Palette entries identify blocks by registry name and metadata. A palette entry’s display `label` is separate from the position names in `annotations.labels`.

New exports use `format_version: 2`, a palette keyed by single-character symbols, and a `layers` array in Y-major order. Versions other than 1 and 2 are rejected; a missing version is treated as version 1 for backward compatibility. The loader throws `IOException` with explicit messages for missing layers, unknown palette keys and values of the wrong type or size; on a load failure the server log identifies the file and the offending key.

The optional structure data file uses `tiles` as a list of tile entity compounds and `entities` as a list of non-player entity compounds; both are merged at placement time. New exports prefer text `<path>.snbt`, but only write it after parsing the generated text back and confirming the NBT tree is unchanged. If that round-trip is not lossless, the exporter writes combined binary `<path>.nbt`. The loader order remains `<path>.snbt`, then combined `<path>.nbt`, then the legacy `<path>_tiles.nbt` and `<path>_entities.nbt` sidecars.

### Portable ItemStack data

Format version 2 stores the identity of each standard ItemStack compound as its registry name instead of the numeric item ID assigned by the exporting modpack. For example:

```snbt
{
  HorizonQAItemId: "minecraft:spawn_egg",
  Count: 1b,
  Damage: 93s
}
```

`HorizonQAItemId` is an explicit portable identity field. During structure capture, Horizon-QA marks actual ItemStacks as tile entities and entities serialize them; normal game serialization outside that export scope is unchanged. The explicit marker prevents unrelated mod compounds that happen to contain fields named `id`, `Count`, and `Damage` from being mistaken for ItemStacks. Loading resolves each marked name against the active item registry once and stores the runtime representation before placement. A missing registry name fails the template with an error that includes the name and its NBT path; the structure is not partially placed.

Only recognized ItemStack compounds are converted. Arbitrary numeric fields such as enchantment IDs, potion IDs, and mod-private values are preserved. Registry names also cannot compensate for an item that was removed or renamed, or for a mod that changed the meaning of an item's metadata or private NBT.

Format version 1 templates that contain numeric ItemStack IDs are rejected because those IDs may identify different items in another modpack. To migrate one, launch the original environment with `-Dhorizonqa.allowLegacyNumericItemIds=true`, load the template with interactive `/horizonqa load`, and export it again. The opt-in trusts the current numeric registry only for that command and has no effect on CI or any test execution path. With Gradle server runs, pass it through `--mcJvmArgs`.

## Coordinate labels

Templates may include optional coordinate labels:

```json
{
  "format_version": 2,
  "size": [1, 1, 1],
  "palette": {
    "A": {"name": "minecraft:stone", "meta": 0, "label": "Stone"}
  },
  "layers": [
    [
      "A"
    ]
  ],
  "annotations": {
    "labels": {
      "stone": [0, 0, 0]
    }
  }
}
```

Labels are optional for loading and running tests, but any labels present in a template are validated. Names must match `[A-Za-z_][A-Za-z0-9_]*`; prefer `snake_case`. Coordinates are template-relative `[x, y, z]` and must be inside `size`.

Use labels from Java:

```java
helper.assertBlockPresent(Blocks.stone, "stone");
TestPos local = helper.pos("stone");
TestPos world = helper.absolute("stone");
```

Coordinate-based helpers accept raw test-local coordinates, a test-local `TestPos`, or a structure label directly. `helper.pos("name")` remains useful when a position must be stored or passed to another API. It returns test-relative coordinates with `@GameTest(rotation = ...)` applied; `helper.absolute("name")` returns world coordinates after the same rotation. Asking for an undefined label fails the test as an infrastructure error with type `LABEL_ERROR`.

## Placement in the grid

Fixture preparation places each test's template into a dedicated grid cell with margin for clearance. CI defaults to Horizon-QA's void world, but `-Dhorizonqa.world=normal` leaves the server's configured or existing world type in place, and `-Dhorizonqa.gridOrigin=x,y,z` moves the grid start. Every successful placement emits `StructurePlaced` in the [event log](../reference/events.md). A missing or invalid template becomes an infrastructure error without starting the affected test.

Interactive execution leaves a pink `TEMPLATE_ERROR` marker with the specific failure message in the reserved cell;
the server log contains the complete error. Other fixtures in the same launch continue preparing independently.

## Rotation

Set `rotation` on `@GameTest` (values `0-3`) to validate that labels, facings, and GregTech hatch lists still behave after 90° steps. Blocks, tile entities, exported entities, and labels are rotated together. If a test only passes at `rotation = 0`, check for raw coordinates or facing assumptions before documenting the limitation.

```mermaid
flowchart TD
    accTitle: Template rotation pipeline
    accDescr: Quarter-turn rotation transforms extents, coordinates, block and tile facings, and entities before adding the cell origin and placing the fixture.
    Local["Read the fixture and rotation<br/>0, 1, 2 or 3 quarter turns"] --> Geometry["Rotate dimensions,<br/>positions and labels"]
    Local --> State["Rotate blocks,<br/>tiles and entities"]
    Geometry --> World["Add the cell origin"]
    State --> World
    World --> Fixture["Place the fixture"]
```

## Empty templates

Omit `template` or use `template = ""` to start with a cleared cell. This example places its own chest at the test origin, waits for the tile entity and checks the total across all slots. Add the method to the [first test holder](../getting-started/first-test.md#2-add-a-test-holder) and import `net.minecraft.init.Items` and `net.minecraft.item.ItemStack`.

```java
@GameTest(timeoutTicks = 20)
public static void chestKeepsFiveDiamonds(GameTestHelper helper) {
    helper.setBlock(0, 0, 0, Blocks.chest);
    ItemStack diamonds = new ItemStack(Items.diamond, 5);
    helper.startSequence()
        .thenWaitUntil(() -> helper.assertTileEntityPresent(0, 0, 0))
        .thenExecute(() -> helper.insertItem(0, 0, 0, diamonds.copy()))
        .thenExecute(() -> helper.assertInventoryCount(0, 0, 0, diamonds, 5))
        .thenSucceed();
}
```

## Examples in this repo

| Template                                      | Purpose                            |
|-----------------------------------------------|------------------------------------|
| `horizonqaexamples:single_stone`              | Single block                       |
| `horizonqaexamples:stone_platform`            | Small platform                     |
| `horizonqaexamples:ebf`                       | Formed EBF with hatches            |
| `horizonqaexamples:ebf_no_coils`              | Intentionally invalid EBF          |
| `horizonqaexamples:distillation_tower_4`      | Multi-output hatch routing         |
| `horizonqaexamples:cleanroom`                 | Cleanroom efficiency over time     |

Browse the [fixture files](https://github.com/GTNewHorizons/Horizon-QA/tree/master/examples/src/main/resources/assets/horizonqaexamples/horizonqastructures) and [runnable examples](../contributing/examples-mod.md).
