# Horizon-QA

Horizon-QA (HQA) runs Java integration tests for GT New Horizons on Minecraft Forge 1.7.10. A test can place a multiblock, supply power and inputs, and check what GregTech actually produced. You can inspect a failed build in the world or collect JUnit XML and JSON in CI.

[Documentation](https://www.gtnewhorizons.com/Horizon-QA/) · [First test](docs/getting-started/first-test.md) · [Examples](docs/contributing/examples-mod.md) · [Javadoc](https://www.gtnewhorizons.com/Horizon-QA/javadoc/) · [AI assistant guide](docs/guide/ai-assistants.md)

## Try a test in this repository

Use the repository's [development setup](docs/contributing/index.md) and a disposable server world. Complete the Minecraft server setup on first launch. From the repository root, run one bundled test.

```sh
./gradlew :examples:runServer \
  --mcJvmArgs=-Dhorizonqa.mode=ci \
  --mcJvmArgs=-Dhorizonqa.selectionMode=exact \
  --mcJvmArgs=-Dhorizonqa.tests=horizonqaexamples:StructureTests.singleStonePresent \
  --mcJvmArgs="-Dhorizonqa.reportDir=$PWD/build/horizonqa/first-run"
```

[StructureTests](examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/StructureTests.java) checks the block at a named position in [single_stone.json](examples/src/main/resources/assets/horizonqaexamples/horizonqastructures/single_stone.json). Expect one passed case in `build/horizonqa/first-run/horizonqa-result.json` and a matching test in `TEST-horizonqa.xml`. A Gradle build alone never runs this scenario.

## What can a test check?

A furnace with missing coils must stay unformed, even for one tick. This method comes from [GTNHExampleTests](examples/src/main/java/com/gtnewhorizons/horizonqa/examples/tests/GTNHExampleTests.java).

```java
@GameTest(template = "ebf_no_coils", timeoutTicks = 60)
public static void doesNotFormWithoutCoils(GameTestHelper helper) {
    Multiblock ebf = helper.gtnh()
        .multiblock(helper.pos("controller"));
    ebf.assertNeverForms("EBF formed without coils");
}
```

`assertNeverForms` forces an initial structure check and checks the controller again at the end of each of the 60 ticks. To run it, change the ID above to `horizonqaexamples:GTNHExampleTests.doesNotFormWithoutCoils` and choose a fresh report directory.

## Use HQA in a mod

- [Add the development dependency](docs/getting-started/mod-setup.md) and [write a test with a labeled fixture](docs/getting-started/first-test.md).
- [Export a machine with the Horizon Wand](docs/guide/structures.md) or [test a GregTech recipe](docs/guide/gtnh-api.md).
- [Drive a real client](docs/guide/client-tests.md) or [check synchronization between players](docs/guide/multiplayer.md).
- [Run in CI](docs/guide/ci.md) and [diagnose a failure](docs/guide/debugging.md).

## Contribute

The [documentation source](docs/index.md) lives in `docs/`. Read the [contributor guide](docs/contributing/index.md), [design principles](docs/contributing/principles.md) and [clean-room policy](docs/contributing/legal.md). HQA is an independent GameTest-style implementation. Do not consult or copy decompiled modern Minecraft code.

[MIT license](LICENSE)
