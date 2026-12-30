---
title: Writing tests
description: Choose a meaningful assertion and success condition, organize holders and batches, and clean up shared state.
---

# Writing tests

Start with the behavior a player or another mod can observe. For a transfer test, check what the destination receives. For a formation test, let the actual controller decide whether the structure is valid. You can supply resources directly when the supply path itself is outside the test.

## Class and method shape

Create a holder on the runtime classpath as in [your first test](../getting-started/first-test.md). This method assumes that its holder uses the `mymod` namespace and has a packaged `assembler_line` fixture with an `output_bus` label. The fixture starts with an empty output bus and a machine ready to process one recipe.

```java
@GameTest(template = "assembler_line", timeoutTicks = 2000, batch = "mymod_assembler")
public static void deliversFourIngots(GameTestHelper helper) {
    ItemStack iron = new ItemStack(Items.iron_ingot);
    helper.assertInventoryCount("output_bus", iron, 0);
    helper.startSequence()
        .thenWaitUntil("four ingots reach the output", 1900,
            () -> helper.assertInventoryCount("output_bus", iron, 4))
        .thenSucceed();
}
```

The initial check rules out a prefilled output. The wait passes as soon as the total reaches four. If the quantity must stay at four, add an [observation window](negative-tests.md#scoped-sequence-windows).

## Choose one success condition

| What proves success? | Use |
|---|---|
| All assertions have already passed | `helper.succeed()` |
| A predicate becomes true | `helper.succeedWhen(() -> condition)` |
| No forbidden state was observed for the entire budget | `helper.onEachTick(name, check)` and `helper.succeedAtTimeout()` |
| Several actions and observations completed in order | `helper.startSequence()` ending in `thenSucceed()` |
| A client or multiplayer scenario completed | The scenario's own `succeed()` step |

Returning from the method leaves pending work to the runner. Calling `helper.succeed()` after scheduling a sequence ends the test before those checks can run. Start at most one sequence, including any created by a scenario.

## Test identity

HQA identifies a case by `namespace:Holder.method`, for example `mymod:AssemblerTests.deliversFourIngots`. Keep holder names distinct within a namespace, even across Java packages. [Parameterized tests](parameterized-tests.md) add `[caseName]`. See the [annotation reference](../reference/annotations.md) for all signature and validation rules.

## Template attribute

| Form                              | Resolves to                                                             |
|-----------------------------------|-------------------------------------------------------------------------|
| `template = ""`                   | Cleared cell (no structure placement)                                |
| `template = "ebf"`                | `<holder>:ebf`, or `<holder>:<prefix>/ebf` when `templatePrefix` is set |
| `template = "other:path/to/cell"` | Used verbatim as a fully qualified `namespace:path`                     |

## Template labels

Exported templates can carry named coordinate labels under `annotations.labels`. Prefer labels for every meaningful coordinate in a structure-backed test:

```java
helper.assertTileEntityPresent("controller");
helper.assertInventoryContains("output_bus", expectedOutput);
Multiblock ebf = helper.gtnh().multiblock(helper.pos("controller"));
```

Coordinate-based `GameTestHelper` methods accept a label directly. Use `helper.pos("name")` when another API expects a `TestPos`; it returns test-relative coordinates with structure rotation applied. `helper.absolute("name")` returns the rotated world coordinate. If the label is missing, the test is reported as an infrastructure error with type `LABEL_ERROR`, because the fixture and Java code disagree.

## Batches

Use separate batch names for tests that could observe one another’s changes to shared state. Cases within a single ordinary server batch can overlap. Names are global, so include the mod ID, as in `mymod_assembler`.

For shared setup and teardown, declare [batch hooks](../reference/annotations.md#beforebatch-and-afterbatch). Make teardown safe after partial setup. If setup fails, the runner stops invoking before-hooks, blocks the batch and still attempts every after-hook.

Interactive commands bypass these hooks. Use a [manual reported run](../getting-started/enable-and-run.md#start-reported-batches-manually) to reproduce them locally.

## `required = false`

Tests marked `required = false` may fail or time out without failing the overall run. CI still reports them in JUnit XML and status JSON; see [CI and JUnit reports](ci.md#optional-tests) for the exact reporting semantics.

!!! warning "Keep optional tests intentional"

    Use `required = false` for a time-limited quarantine, experimental coverage, or an environment-specific check. Keep the failure visible and remove the exemption when it should gate the build.

## Optional mods and runtime assumptions

Put tests that directly reference an optional mod in their own holder and declare the dependency there:

```java
@GameTestHolder(value = "mymod", requiredMods = "optionalmod")
public class OptionalModCompatibilityTests {
    // Put the tests that require optionalmod in this holder.
}
```

Discovery checks `requiredMods` from Forge ASM metadata before loading the holder. If a required mod is missing, selected tests in that holder are skipped without template placement, batch hooks, or method execution. An exact request for an individual test still reports the skip and its reason. If the missing mod prevents discovery of [parameterized rows](parameterized-tests.md), prefix mode reports a skipped group. [Exact mode](ci.md#require-exact-ids) rejects the unresolved group or row with exit code 2.

Use a runtime assumption when the precondition depends on live state rather than classpath presence:

```java
helper.assumeTrue(
    FluidRegistry.isFluidRegistered("molten.example"),
    "molten.example must be registered for this compatibility scenario");
```

`assumeTrue` and `assumeFalse` abort the current method, sequence action, or tick callback when the assumption is not met. The test is skipped, its reason appears in JUnit XML and status JSON, and the run remains successful unless cleanup fails. Cleanup callbacks registered before the assumption still run.

An assumption is different from `required = false`: an optional test still executes and may fail, while an unmet assumption deliberately does not exercise the remaining test logic.

## Rotation

`rotation` on `@GameTest` is `0-3`: none, 90°, 180°, 270° clockwise around Y, matching structure placement conventions. Setting it to a non-zero value is the cheapest way to catch templates that quietly hardcoded a facing.

If a test only passes at `rotation = 0`, check for raw fixture coordinates, facings, or assumptions about GregTech list order. Document a fixed orientation only when it is an intentional constraint.

## Cleanup and isolation

Follow [Design principle 6, "Leave no trace"](../contributing/principles.md):

- Call `gtnh.withTestRecipe(...)` for synthetic recipes; cleanup runs automatically at end of test via `afterTest`.
- Before changing a registry or shared world setting, capture its previous value and register `helper.afterTest` to restore it.
- Do not leave items, fluids, or fake players attached when the test cell is cleared.

The built-in isolation scan fails when a GregTech tile entity leaks into the outer cell margin and warns about blocks outside a template footprint. It does not detect every kind of global or entity state. Register explicit cleanup for anything else your test mutates. See [Fixtures, coordinates, and isolation](../concepts/fixtures-and-isolation.md#cleanup-ownership).

## Keeping files from a test

In a reported run, use `helper.artifact(...)` for files such as measurements or a data dump. This example uses `java.io.PrintWriter` inside a test method that declares `throws IOException`.

```java
try (PrintWriter csv = new PrintWriter(helper.artifact("energy.csv"), "UTF-8")) {
    csv.println("tick,eu");
    csv.println("1,512");
}
```

The file stays next to the results, in a directory of its own test, and the report lists its path:

```text
<report directory>/
├── TEST-horizonqa.xml                  written by Horizon-QA
├── horizonqa-result.json               written by Horizon-QA
└── artifacts/
    └── mymod_EnergyTests.drain/
        └── energy.csv                  written by the test
```

[Client screenshots](client-tests.md) use the same directory. Start the file name with a letter or digit and use only ASCII letters, digits, dots, underscores or hyphens.

Don't write to a relative path such as `new File("energy.csv")`. It points into the game directory, which the [portable launcher](client-tools.md#storage-and-retention) removes after the run.

## Assertions and failure messages

Failure messages are read by humans in CI long before anyone reaches for the in-game overlay. Write messages that answer **what was expected vs. what was observed**.

```java
helper.assertEquals(64, actualCount,
    "Output bus should contain 64 copper plates after recipe");
```

Avoid messages like `"wrong count"` or `"assertion failed"`; they force the reader to open the JUnit XML to learn anything.

## Imperative and fluent GT APIs

Use the [fluent multiblock API](gtnh-api.md#a-complete-multiblock-scenario) for standard GregTech controller lists. Use `GTNHGameTestHelper` with labeled positions for a controller with [nonstandard hatches](gtnh-api.md#facade-coverage). Verify the [quantity semantics](../reference/helper-api.md#inventories-and-fluids) of the assertion you choose.
