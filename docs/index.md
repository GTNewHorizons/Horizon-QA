---
title: Test GT New Horizons mods
description: Test GregTech machines, mod interactions and client GUIs in Minecraft 1.7.10. Get started with runnable Java examples and CI reports.
search:
  boost: 0.5
hide:
  - navigation
  - toc
---

<div class="horizon-home" markdown>

<div class="horizon-intro" markdown>

<div class="horizon-intro__copy" markdown>

# End-to-end testing for GT New Horizons

Horizon-QA (HQA) runs Java tests in Minecraft Forge 1.7.10. Check a GregTech recipe, drive a GUI or test multiplayer behavior. Inspect failures in the world or read the JUnit and JSON reports in CI.

<div class="horizon-actions" markdown>

[Run your first test](getting-started/index.md){ .md-button .md-button--primary }
[Add HQA to your mod](getting-started/mod-setup.md){ .md-button }

</div>

[Browse examples](contributing/examples-mod.md) · [AI assistant guide](guide/ai-assistants.md)

</div>

<div class="horizon-intro__example" markdown>

```java title="GTNHExampleTests.java" hl_lines="9 10"
@GameTest(
    template = "ebf_no_coils",
    timeoutTicks = 60)
public static void doesNotFormWithoutCoils(
    GameTestHelper helper) {
    Multiblock ebf = helper.gtnh()
        .multiblock(
            helper.pos("controller"));
    ebf.assertNeverForms(
        "EBF formed without coils");
}
```

The fixture is an Electric Blast Furnace without coils. [The test](guide/negative-tests.md#core-pattern) fails if the furnace forms immediately or at the end of any of the next 60 ticks.

</div>

</div>

## Choose the behavior to test

| I want to check… | Start here |
|---|---|
| An incomplete furnace never forms | [Negative assertions](guide/negative-tests.md) and [structure export](guide/structures.md) |
| A recipe starts, finishes and produces the right quantity | [GregTech multiblocks](guide/gtnh-api.md) |
| A transfer happens after a machine tick | [Sequences and timing](guide/sequences.md) |
| A GUI responds to input | [Client scenarios](guide/client-tests.md) or [manual laboratories](guide/manual-labs.md) |
| A change reaches a second player | [Multiplayer tests](guide/multiplayer.md) |
| A CI job ran exactly the intended cases | [Selection and CI](guide/ci.md) and [report formats](reference/reports.md) |

Use HQA when the outcome depends on Minecraft, Forge or a loaded mod. A pure Java calculation can usually be checked faster with a unit test.

## Find an answer

- [How tests run](concepts/index.md) explains discovery, tick order, cleanup and what tests share.
- [Reference](reference/index.md) lists commands, properties, annotations, APIs and output fields.
- [Troubleshooting](guide/troubleshooting.md) covers missing tests, assets and reports. [Debugging](guide/debugging.md) starts from a failed case.
- [Contributing](contributing/index.md) covers framework development and the [clean-room policy](contributing/legal.md).

</div>
