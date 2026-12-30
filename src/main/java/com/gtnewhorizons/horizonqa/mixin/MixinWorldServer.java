package com.gtnewhorizons.horizonqa.mixin;

import net.minecraft.world.WorldServer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.gtnewhorizons.horizonqa.internal.RandomBlockTicks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

@Mixin(WorldServer.class)
public abstract class MixinWorldServer {

    @ModifyExpressionValue(
        method = "func_147456_g",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/chunk/storage/ExtendedBlockStorage;getNeedsRandomTick()Z"))
    private boolean horizonqa$skipRandomBlockTicks(boolean needsRandomTick) {
        return needsRandomTick && RandomBlockTicks.enabled();
    }
}
