---
title: Add Horizon-QA to your mod
description: Install the HQA development artifact in a GTNH Gradle project and check the runtime classpath and packaging.
---

# Add Horizon-QA to your mod

These instructions assume a Forge 1.7.10 mod using GTNH Gradle conventions and RetroFuturaGradle (RFG). Target Java 8 bytecode for Minecraft 1.7.10. Run commands in the mod's root. For a multi-project build, use the module that launches Minecraft.

## 1. Choose a version

Check whether the project or pack already pins `com.github.GTNewHorizons:Horizon-QA`. Reuse that version. Otherwise, choose a [published release](https://github.com/GTNewHorizons/Horizon-QA/releases) compatible with your pack. Pin an exact version because [0.x APIs can change](../reference/versioning.md). The published site follows the development branch. For older versions, consult `docs/` and `examples/` at the corresponding Git tag.

## 2. Add the development dependency

In `dependencies.gradle`, add the dependency inside the existing `dependencies` block. Replace `<version>` with the version you chose.

```groovy title="dependencies.gradle" hl_lines="2"
dependencies {
    devOnlyNonPublishable('com.github.GTNewHorizons:Horizon-QA:<version>:dev')
}
```

The `dev` classifier supplies the development JAR. `devOnlyNonPublishable` makes it available at compile time and in the development runtime without publishing a dependency on HQA. Keep HQA on development and CI classpaths only. Include the pack’s own mods on the game classpath, including the GregTech build you intend to test.

## 3. Check the build

=== "Bash"

    ```bash
    ./gradlew classes
    ./gradlew dependencyInsight --configuration runtimeClasspath --dependency Horizon-QA
    ```

=== "PowerShell"

    ```powershell
    .\gradlew.bat classes
    .\gradlew.bat dependencyInsight --configuration runtimeClasspath --dependency Horizon-QA
    ```

Check the resolved version in the dependency report. If Gradle cannot find the artifact, check the version, classifier and GTNH Maven repository configuration. If classes compile but commands are missing, check the [runtime setup](../guide/troubleshooting.md).

## 4. Choose where the test lives

For this tutorial, use `src/main/java` and `src/main/resources`. Forge must see the holder and assets on the **game** classpath. A JUnit-only `src/test` source set usually runs in a separate JVM.

!!! important "Check your release JAR"

    Source files under `src/main` normally ship in your mod JAR. The dependency configuration above does not exclude your test classes or assets. For a separate release artifact, use an existing development-only source set or a non-published test mod that loads alongside your gameplay mod. The [examples subproject](../contributing/examples-mod.md) demonstrates a separate mod.

Use the project's existing test layout when available. Group additional tests [by the system they exercise](../reference/package-layout.md).

[Write your first test :material-arrow-right:](first-test.md){ .md-button .md-button--primary }
