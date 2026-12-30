---
title: Setup troubleshooting
description: Diagnose missing commands, undiscovered tests, template and label errors, absent reports, and unsupported GregTech controller layouts.
---

# Setup troubleshooting

Find the earliest step that failed. For an assertion failure after startup, use [Debugging failed tests](debugging.md).

| Symptom | First check |
|---|---|
| No `/qa` command | [Runtime classpath, mode and permission](#horizonqa-is-not-available) |
| The server ignores a property | [Which JVM received it](#the-property-appears-to-be-ignored) |
| Preview omits the test | [Discovery](#no-tests-are-discovered) and [selector syntax](#a-selector-matches-no-tests) |
| `TEMPLATE_ERROR` or `LABEL_ERROR` | [Packaged files](#a-template-cannot-be-loaded) and [labels](#a-label-is-missing) |
| `NoSuchMethodError` or `NoClassDefFoundError` in a test | [Versions of the mod and HQA](#a-test-fails-with-a-missing-method-or-class) |
| No fresh result files | [Run mode, preview and report paths](#reports-are-missing) |
| Client window opens but a step stalls | [Rendering and input readiness](client-input.md#targets-that-follow-the-live-gui) |

## `/horizonqa` is not available

1. Check that the [development dependency](../getting-started/mod-setup.md#3-check-the-build) appears on the server runtime classpath.
2. Find the HQA version and resolved mode in the server log. The default is `interactive`. Setting `horizonqa.mode=off` disables discovery and commands.
3. Check that the command sender has permission level 2.

## The property appears to be ignored

Pass properties to the Minecraft server JVM through RetroFuturaGradle. For example, use a preview to check the resolved selection without running the tests.

```bash
./gradlew runServer --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.preview=true
```

A bare `-Dhorizonqa.mode=ci` on the Gradle command line sets the value in the Gradle JVM. Repeat `--mcJvmArgs` for each game property.

## No tests are discovered

Check the server log for invalid definitions. Start with the [complete holder example](../getting-started/first-test.md#2-add-a-test-holder) and compare the following details.

- The holder appears on the game classpath and has `@GameTestHolder`.
- The method has `@GameTest` and the signature `public static void name(GameTestHelper helper)`. Extra arguments require a [parameter source](parameterized-tests.md#test-and-source-shape).
- The timeout is positive and rotation is between `0` and `3`.
- The holder namespace and batch names follow the [annotation rules](../reference/annotations.md).

## A selector matches no tests

First [preview discovery](ci.md#preview-a-selection) on the same runtime. Check `unavailable` and `discoveryIssues` for side filters and invalid definitions. If a holder is client-only, switch to a [client launch](client-tests.md#run-the-scenario).

In [prefix mode](../reference/jvm-flags.md#horizonqatests), try the namespace alone, then the holder, then the method prefix. For instance, narrow `mymod` to `mymod:StructureTests` and then `mymod:StructureTests.singleStone`. Wildcards are unsupported.

For `horizonqa.selectionMode=exact`, copy a complete registered ID including any row suffix. An unmatched selector remains an infrastructure issue even with `horizonqa.allowNoTests=true`.

## A template cannot be loaded

For `@GameTestHolder("mymod")` and `@GameTest(template = "machines/ebf")`, verify that this resource is present on the game classpath.

```text
assets/mymod/horizonqastructures/machines/ebf.json
```

1. Check path spelling and case, including the namespace in a qualified reference like `othermod:path`.
2. [Validate the layout and data files offline](structures.md#inspect-and-validate-offline). Check `format_version`, dimensions, symbols and layer widths.
3. Check which sidecar the loader selected. A stale `.snbt` takes precedence over a fresh `.nbt`. The legacy `_tiles.nbt` and `_entities.nbt` files come last.

A load failure prevents the test body from starting. Find `TEMPLATE_ERROR` in the report or on the pink marker in the interactive cell. The server log contains the full error.

## A template reports a numeric or missing ItemStack ID

Version 2 structure data stores ItemStack registry names recursively in the explicit `HorizonQAItemId` field. If a named item is not registered in the current environment, template loading fails with the missing name and its NBT path. Install the owning mod or re-export after intentionally replacing the item; changing numeric registry assignments will not fix a missing name.

A version 1 template with numeric ItemStack IDs is unsafe outside the environment that exported it and is rejected during test execution. To migrate it, start that original environment with the temporary opt-in, use interactive `/horizonqa load`, and export it again:

```bash
./gradlew runServer \
  --mcJvmArgs="-Dhorizonqa.allowLegacyNumericItemIds=true"
```

The property trusts the current numeric mapping only for interactive `/horizonqa load`; it never relaxes CI, reported-batch, or interactive-test loading. Remove it after producing the version 2 template. Numeric fields that are not ItemStack identities, such as enchantment IDs or mod-private values, are deliberately left unchanged.

## A label is missing

`helper.pos("controller")` requires an `annotations.labels.controller` entry in the loaded template.

Reload the fixture with `/horizonqa load`, restore or rename the label with the Horizon Wand, export again, and move the updated JSON and any sidecar back into the mod resources together. A missing label is an infrastructure error because the Java test and fixture disagree.

## A test fails with a missing method or class

A `NoSuchMethodError` or `NoClassDefFoundError` means that the test was compiled against another version of a mod or of HQA. Only that test fails. The rest of the run continues.

1. Read the missing name in the failure. A name under `com.gtnewhorizons.horizonqa` points to HQA, which [can change its API between 0.x minor versions](../reference/versioning.md#the-0x-line).
2. For a test in your mod, rebuild against the version on the runtime classpath.
3. For a test bundled in a dependency, update that dependency to a build made for your HQA version. To leave its tests out of your run, [select your own namespace](ci.md#selectors).

If the missing method is `GameTestHelper.startSequence()` returning `internal.GameTestSequence`, check that the runtime loads a version of HQA with the [sequence compatibility bridge](sequences.md#upgrading-older-test-mods) and applies its common Mixins. With the bridge in place, older test JARs can keep their fluent calls while you migrate them.

## Reports are missing

Check whether `horizonqa.preview=true` was set. Preview writes `horizonqa-preview.json` and leaves any older execution files alone. Only an actual reported run writes JUnit and status JSON.

- For startup execution, use `-Dhorizonqa.mode=ci`.
- For a command-started reported batch, add `-Dhorizonqa.autoRun=false`, then use `run`, `runall`, or `runfailed`.
- Interactive mode does not write reports for normal cell runs.

Relative report paths resolve from the server working directory, normally `run/server` in a GTNH Gradle project. Prefer an absolute path:

```bash
./gradlew runServer \
  --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs="-Dhorizonqa.reportDir=${PWD}/build/horizonqa"
```

The server performs a report-path preflight before execution. Read the console for permissions, directory collisions, or unwritable targets.

## A command says another batch is active

Only one automatic or manually reported batch runner may be active. While it is running, interactive launch, relaunch, and clear commands are rejected. Wait for that reported run to finish.

If this appears after an abnormal server lifecycle, restart the development server so the runner state is rebuilt cleanly.

## A fluent hatch or bus accessor fails

`Multiblock` reads standard live `MTEMultiBlockBase` lists. An out-of-range or unsupported accessor can mean:

- the structure is not formed and its hatch lists were not populated,
- the template changed the order or number of hatches,
- the controller uses steam, ME, TecTech, GT++, or another non-standard list,
- the requested tile is a debug or virtual ME hatch that normal insertion cannot drive.

First call `assertFormed()` and inspect the controller topology in the event trace. If the controller layout is outside facade coverage, use a labeled position with the imperative `GTNHGameTestHelper` API. See [Facade coverage](gtnh-api.md#facade-coverage).

## Overlays are not visible

Visual overlays require:

- interactive mode,
- a connected development client with Horizon-QA loaded,
- a test cell created by an interactive run.

A dedicated server logs results. Join it with a matching client to see the overlays.
