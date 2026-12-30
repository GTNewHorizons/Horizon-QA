package com.gtnewhorizons.horizonqa.mixin;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.settings.GameSettings;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.client.ClientSession;
import com.gtnewhorizons.horizonqa.client.ClientTestRuntime;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

@Mixin(EntityRenderer.class)
public abstract class MixinEntityRenderer {

    @WrapOperation(
        method = "updateCameraAndRender",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiScreen;drawScreen(IIF)V"))
    private void horizonqa$observeScreenDraw(GuiScreen screen, int x, int y, float ticks, Operation<Void> original) {
        original.call(screen, x, y, ticks);
        if (HorizonQAProperties.clientAutomationEnabled()) ClientSession.screenDrawn(screen);
    }

    @WrapOperation(
        method = "updateCameraAndRender",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/settings/GameSettings;pauseOnLostFocus:Z",
            opcode = Opcodes.GETFIELD))
    private boolean horizonqa$keepInactiveTestWindowRunning(GameSettings settings, Operation<Boolean> original) {
        return original.call(settings) && !ClientTestRuntime.isRunning();
    }
}
