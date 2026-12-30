package com.gtnewhorizons.horizonqa.examples.tests;

import com.gtnewhorizons.horizonqa.api.ManualSession;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

/** A manual laboratory for inspecting a structure that includes a live entity. */
@GameTestHolder(value = "horizonqaexamples", clientOnly = true)
public final class ChickenLab {

    private ChickenLab() {}

    /**
     * Places the chicken fixture and moves the player above its labeled position.
     *
     * @param session active lab that owns the fixture and the visiting player
     */
    @ManualSession.Setup
    public static void prepare(ManualSession session) {
        var chicken = session.placeStructure("horizonqaexamples:chicken")
            .absolute("chicken");
        session.player()
            .setPositionAndUpdate(chicken.x() + 0.5, chicken.y() + 2, chicken.z() + 0.5);
    }
}
