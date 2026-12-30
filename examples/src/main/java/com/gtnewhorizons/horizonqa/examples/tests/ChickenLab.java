package com.gtnewhorizons.horizonqa.examples.tests;

import com.gtnewhorizons.horizonqa.api.ManualSession;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

@GameTestHolder(value = "horizonqaexamples", clientOnly = true)
public final class ChickenLab {

    private ChickenLab() {}

    @ManualSession.Setup
    public static void prepare(ManualSession session) {
        var chicken = session.placeStructure("horizonqaexamples:chicken")
            .absolute("chicken");
        session.player()
            .setPositionAndUpdate(chicken.x() + 0.5, chicken.y() + 2, chicken.z() + 0.5);
    }
}
