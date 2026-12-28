package com.gtnewhorizons.horizonqa.api.event;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizons.horizonqa.api.TestPos;

/**
 * A watched controller returned to idle after completing work or visibly restarted a completed cycle.
 * Consecutive one-tick cycles with no visible progress reset emit a single finish on return to idle.
 */
@Desugar
public record RecipeFinished(int tick, TestPos controller, int durationTicks) implements TestEvent {

    @Override
    public String category() {
        return Category.RECIPE;
    }

    @Override
    public String summary() {
        return "Recipe finished at " + controller + " (took " + durationTicks + "t)";
    }
}
