package com.gtnewhorizons.horizonqa.examples.tests;

import com.gtnewhorizons.horizonqa.api.GameTestArguments;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.annotation.MethodSource;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

/** Uses a deliberately absent mod to exercise discovery without loading the holder or its parameter source. */
@GameTestHolder(value = ExamplesMod.MODID, requiredMods = "horizonqa_missing_example_mod")
public class MissingModGatedTests {

    private MissingModGatedTests() {}

    /**
     * Guards against executing an individually selectable case whose dependency is missing.
     *
     * @param helper unused because the case must be skipped
     */
    @GameTest(timeoutTicks = 20)
    public static void holderIsNotLoadedOrExecuted(GameTestHelper helper) {
        throw new AssertionError("A holder with a missing required mod must not be loaded or executed");
    }

    /**
     * Guards against executing a row when discovery could not evaluate its source.
     *
     * @param helper unused because the group is unavailable
     * @param value  row argument that cannot be resolved without the required mod
     */
    @GameTest(timeoutTicks = 20)
    @MethodSource("unavailableRows")
    public static void rowsRequireMod(GameTestHelper helper, int value) {
        throw new AssertionError("An unresolved group must never run");
    }

    /**
     * Detects any attempt to expand rows before checking the holder's required mods.
     *
     * @return no rows, as calling this source is a test failure
     * @throws AssertionError whenever discovery calls this method
     */
    public static GameTestArguments[] unavailableRows() {
        throw new AssertionError("A missing required mod must prevent row discovery");
    }
}
