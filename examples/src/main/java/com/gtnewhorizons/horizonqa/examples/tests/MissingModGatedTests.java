package com.gtnewhorizons.horizonqa.examples.tests;

import com.gtnewhorizons.horizonqa.api.GameTestArguments;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.annotation.MethodSource;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

@GameTestHolder(value = ExamplesMod.MODID, requiredMods = "horizonqa_missing_example_mod")
public class MissingModGatedTests {

    private MissingModGatedTests() {}

    @GameTest(timeoutTicks = 20)
    public static void holderIsNotLoadedOrExecuted(GameTestHelper helper) {
        throw new AssertionError("A holder with a missing required mod must not be loaded or executed");
    }

    @GameTest(timeoutTicks = 20)
    @MethodSource("unavailableRows")
    public static void rowsRequireMod(GameTestHelper helper, int value) {
        throw new AssertionError("An unresolved group must never run");
    }

    public static GameTestArguments[] unavailableRows() {
        throw new AssertionError("A missing required mod must prevent row discovery");
    }
}
