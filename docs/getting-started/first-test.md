---
title: Write your first test
description: Create a Forge GameTest holder and a one-block JSON template, then connect a Java assertion to a label.
---

# Write your first test

With [HQA installed](mod-setup.md), create two files in the mod that runs on your development server. This example uses the package `com.example.mymod` and mod ID `mymod`. Substitute your package and lowercase mod ID throughout, including in the run command.

## 1. Create a one-block fixture

Save this file as `src/main/resources/assets/mymod/horizonqastructures/single_stone.json`.

```json title="single_stone.json" hl_lines="9"
{
  "format_version": 2,
  "size": [1, 1, 1],
  "palette": {
    "S": {"name": "minecraft:stone", "meta": 0}
  },
  "layers": [["S"]],
  "annotations": {
    "labels": {"stone": [0, 0, 0]}
  }
}
```

The symbol `S` places one stone block. The label `stone` gives that position a name Java can use, even if you later move the block within the fixture. A plain block needs no extra data file. For a machine with internal state, [export the fixture in-game](../guide/structures.md#export-workflow).

## 2. Add a test holder

Save the following class as `src/main/java/com/example/mymod/tests/StructureTests.java`.

```java title="StructureTests.java" hl_lines="9 12 14"
package com.example.mymod.tests;

import net.minecraft.init.Blocks;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

@GameTestHolder("mymod")
public class StructureTests {

    @GameTest(template = "single_stone", timeoutTicks = 20)
    public static void singleStonePresent(GameTestHelper helper) {
        helper.assertBlockPresent(Blocks.stone, "stone");
        helper.succeed();
    }
}
```

At startup HQA finds the annotated class (the **holder**) using Forge metadata. There is no registration call. The holder, template and label connect the two files.

| Name | Where HQA uses it |
|---|---|
| `mymod:StructureTests.singleStonePresent` | Test ID for commands, CI selection and reports |
| `mymod:single_stone` | Template name resolved from the annotation |
| `stone` | Position resolved from `annotations.labels` inside that template |

After placement, the assertion reads the real world. If the block is wrong, the assertion stops the method. Otherwise `succeed()` finishes it immediately. The 20 ticks are an upper bound. This test needs no wait.

## 3. Check the build

=== "Bash"

    ```bash
    ./gradlew classes
    ```

=== "PowerShell"

    ```powershell
    .\gradlew.bat classes
    ```

With the standard Gradle layout, check for `StructureTests.class` under `build/classes/java/main/com/example/mymod/tests/` and `single_stone.json` under `build/resources/main/assets/mymod/horizonqastructures/`. These outputs confirm that the build picked up both files. The next step checks discovery and placement in Minecraft.

[Run the test :material-arrow-right:](enable-and-run.md){ .md-button .md-button--primary }
