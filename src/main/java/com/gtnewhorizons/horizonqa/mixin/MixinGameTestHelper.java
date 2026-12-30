package com.gtnewhorizons.horizonqa.mixin;

import org.spongepowered.asm.mixin.Mixin;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.internal.GameTestSequence;
import com.gtnewhorizons.horizonqa.internal.SequenceRunner;

@Mixin(value = GameTestHelper.class, remap = false)
public abstract class MixinGameTestHelper {

    @Deprecated
    public final GameTestSequence startSequence() {
        GameTestHelper helper = (GameTestHelper) (Object) this;
        return new GameTestSequence((SequenceRunner) helper.startSequence());
    }
}
