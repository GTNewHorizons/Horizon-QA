package com.gtnewhorizons.horizonqa.mixin;

import org.spongepowered.asm.mixin.Mixin;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.internal.GameTestSequence;
import com.gtnewhorizons.horizonqa.internal.SequenceRunner;

/** The JVM distinguishes these two startSequence methods by return type, but Java source cannot. */
@Mixin(value = GameTestHelper.class, remap = false)
public abstract class MixinGameTestHelper {

    /** Keep the old descriptor out of the compile classpath so new mods always link to the public API. */
    @Deprecated
    public final GameTestSequence startSequence() {
        GameTestHelper helper = (GameTestHelper) (Object) this;
        return new GameTestSequence((SequenceRunner) helper.startSequence());
    }
}
