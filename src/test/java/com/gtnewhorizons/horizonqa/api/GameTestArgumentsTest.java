package com.gtnewhorizons.horizonqa.api;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class GameTestArgumentsTest {

    @Test(expected = IllegalArgumentException.class)
    public void namesMustBeSafeForTestIds() {
        GameTestArguments.named("not safe", 32);
    }

    @Test
    public void explicitValuesPreserveTrailingNullAndArrayArguments() {
        String[] fluids = { "water", "lava" };
        GameTestArguments arguments = GameTestArguments.namedValues("mixed", new Object[] { 2, fluids, null });

        Object[] values = arguments.arguments();
        assertEquals(3, values.length);
        assertEquals(2, values[0]);
        assertArrayEquals(fluids, (String[]) values[1]);
        assertNull(values[2]);
    }
}
