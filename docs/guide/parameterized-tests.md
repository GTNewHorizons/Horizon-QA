---
title: Parameterized tests
description: Execute one game test across named voltage, fluid, item-tier, or other input rows.
---

# Parameterized tests

Use `@MethodSource` to run the same check with several inputs. Supply one row per combination you want to test. Discovery expands each row into a case with its own placement, timeout and report entry.

To reproduce the [voltage example](../contributing/examples-mod.md), add these methods to a `@GameTestHolder("mymod")` class named `MachineTests`. Import `java.util.Arrays`, `java.util.List`, `com.gtnewhorizons.horizonqa.api.GameTestArguments` and `com.gtnewhorizons.horizonqa.api.annotation.MethodSource` in addition to the [basic imports](../getting-started/first-test.md).

```java
@GameTest(timeoutTicks = 20)
@MethodSource("voltageTiers")
public static void acceptsVoltage(GameTestHelper helper, int voltage, String tier) {
    helper.assertTrue(voltage > 0, tier + " voltage must be positive");
    helper.succeed();
}

public static List<GameTestArguments> voltageTiers() {
    return Arrays.asList(
        GameTestArguments.named("lv", 32, "LV"),
        GameTestArguments.named("mv", 128, "MV"),
        GameTestArguments.named("hv", 512, "HV"));
}
```

This example demonstrates row injection. It only checks the provided values. To verify a machine, supply each voltage to a real fixture and check how it responds. The three IDs are shown below.

```text
mymod:MachineTests.acceptsVoltage[lv]
mymod:MachineTests.acceptsVoltage[mv]
mymod:MachineTests.acceptsVoltage[hv]
```

Select one row by its full ID, or use `runall` with the base ID to run every row.

```text
/horizonqa run mymod:MachineTests.acceptsVoltage[lv]
/horizonqa runall mymod:MachineTests.acceptsVoltage
```

## Test and source shape

The test remains `public static void`. Put `GameTestHelper` first, followed by the parameters from the source.

```java
public static void transfersFluid(GameTestHelper helper, String fluidName, int amount)
```

The method named by `@MethodSource` must be a public static no-argument method in the same holder. It may return a
`Stream`, `Iterable`, `Iterator`, or array. Every element must be a `GameTestArguments` row. The explicit row wrapper
keeps one array-valued argument distinguishable from a row containing several arguments.

`@MethodSource` without a value uses the test method name. This overload checks a fluid in `net.minecraftforge.fluids.FluidRegistry`.

```java
@GameTest
@MethodSource
public static void fluidExists(GameTestHelper helper, String fluidName) {
    helper.assertTrue(FluidRegistry.isFluidRegistered(fluidName), "Missing " + fluidName);
    helper.succeed();
}

public static GameTestArguments[] fluidExists() {
    return new GameTestArguments[] {
        GameTestArguments.named("water", "water"),
        GameTestArguments.named("lava", "lava")
    };
}
```

Sources run during discovery, including previews. Keep them deterministic and free of world or global registry mutations. Encounter order controls placement and report order. Cases in an ordinary dedicated-server batch can overlap. Integrated client and multiplayer runs execute rows serially.

HQA rejects the whole method if the source is missing, throws, yields zero or more than 256 rows, repeats a name or supplies incompatible arguments. Discovery checks for duplicate base IDs before invoking sources. Overloading two `@GameTest` methods with the same base ID excludes both, even if they would produce different rows.

## Stable case names

Prefer `GameTestArguments.named(name, firstValue, remainingValues...)`. Names must be at most 128 characters, match
`[A-Za-z0-9_.-]+`, and be unique within the source. Stable domain names such as `lv`, `distilled_water`, or `tier-4`
make selectors and CI history readable.

`GameTestArguments.of(firstValue, remainingValues...)` assigns a zero-based name (`[0]`, `[1]`, ...). Those names are
concise, but inserting or reordering source rows changes case identity. A `null` or array first value is preserved as
one argument. For either type in a later position, use the explicit values-array factory so Java varargs cannot flatten
or reinterpret it:

```java
GameTestArguments.namedValues(
    "mixed",
    new Object[] { 2, new String[] { "water", "lava" }, null });
```

All arguments are resolved and type-checked during discovery. Primitive parameters accept the same boxing and widening
conversions as reflective Java invocation; `null` is valid only for reference parameters. Rows are snapshotted and
array arguments are defensively copied for each launch, but arbitrary object values are not cloned. Prefer immutable
values and registry IDs, and construct mutable game objects such as `ItemStack` inside the test invocation instead of
putting them in a source row.

JUnit XML includes the supplied values in `system-out`, and status JSON includes the same summary as `parameters`.

## Batches, templates, and optional mods

Every row inherits the same `@GameTest` attributes, including `template`, `timeoutTicks`, `batch`, `required`, and
`rotation`. Rows run and report independently, while reported runs invoke hooks for the containing batch.

When a holder is skipped by `@GameTestHolder(requiredMods = ...)`, Horizon-QA deliberately does not load the holder or
invoke its source. It reports one skipped base test placeholder because the row names cannot be known safely without
loading the optional-mod-dependent class. A [selection preview](ci.md#preview-a-selection) marks that group with
`unresolvedCaseFamily: true`. Prefix matching retains the group skip even for a row selector. Exact mode requires a
registered row ID and returns code `2` when the group cannot be expanded.
