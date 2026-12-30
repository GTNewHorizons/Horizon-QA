package com.gtnewhorizons.horizonqa.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.network.NetworkManager;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.lwjgl.opengl.Display;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.client.ClientSession;
import com.gtnewhorizons.horizonqa.client.ClientTaskQueue.Phase;
import com.gtnewhorizons.horizonqa.client.ClientTestRuntime;
import com.gtnewhorizons.horizonqa.client.LwjglInput;
import com.gtnewhorizons.horizonqa.internal.FatalErrors;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;
import com.gtnewhorizons.horizonqa.internal.ReportedRun;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

@Mixin(Minecraft.class)
public abstract class MixinMinecraft {

    @Shadow
    private boolean isGamePaused;

    @Shadow
    private NetworkManager myNetworkManager;

    @Inject(method = "launchIntegratedServer", at = @At("RETURN"))
    private void horizonqa$recordStartupConnection(CallbackInfo ci) {
        ClientTestRuntime.recordStartupConnection(myNetworkManager);
    }

    @Inject(method = "displayGuiScreen", at = @At("HEAD"))
    private void horizonqa$prepareScreenChange(GuiScreen requested, CallbackInfo ci) {
        ClientTestRuntime.recordStartupScreenChange(requested);
        if (!ClientTestRuntime.isRunning() || !(requested instanceof GuiIngameMenu)) return;
        Minecraft mc = Minecraft.getMinecraft();
        ClientSession.recordLifecycleDiagnostic(
            "pauseScreenRequested previous=" + (mc.currentScreen == null ? "<none>"
                : mc.currentScreen.getClass()
                    .getName())
                + ", rawPaused="
                + isGamePaused
                + ", reportedPaused="
                + mc.isGamePaused()
                + ", displayActive="
                + Display.isActive()
                + ", gameFocus="
                + mc.inGameHasFocus
                + ", pauseOnLostFocus="
                + mc.gameSettings.pauseOnLostFocus
                + ", guiScale="
                + mc.gameSettings.guiScale
                + "\n"
                + ExceptionUtils.getStackTrace(new Throwable("Pause screen requested")));
    }

    // Forge can cancel or redirect GuiOpenEvent. Clear held input only for the screen actually being installed.
    @WrapOperation(
        method = "displayGuiScreen",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;currentScreen:Lnet/minecraft/client/gui/GuiScreen;",
            opcode = Opcodes.PUTFIELD))
    private void horizonqa$changeScreen(Minecraft mc, GuiScreen next, Operation<Void> original) {
        if (HorizonQAProperties.clientAutomationEnabled()) LwjglInput.screenChanging(next);
        original.call(mc, next);
    }

    @Inject(method = "setIngameFocus", at = @At("HEAD"), cancellable = true)
    private void horizonqa$leaveNativeCursorAlone(CallbackInfo ci) {
        if (HorizonQAProperties.clientAutomationEnabled()) ci.cancel();
    }

    @WrapOperation(
        method = "runGameLoop",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;isGamePaused:Z", opcode = Opcodes.PUTFIELD))
    private void horizonqa$keepClientAndServerTicking(Minecraft mc, boolean paused, Operation<Void> original) {
        original.call(mc, paused && !ClientTestRuntime.isRunning());
    }

    @Inject(
        method = "runGameLoop",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;func_147120_f()V"))
    private void horizonqa$completedFrame(CallbackInfo ci) {
        ClientSession.tick(Phase.FRAME);
    }

    @WrapMethod(method = "runGameLoop")
    private void horizonqa$gameLoop(Operation<Void> original) {
        if (!HorizonQAProperties.clientAutomationEnabled()) {
            original.call();
            return;
        }
        try {
            LwjglInput.applyPointer();
            LwjglInput.withInputIsolation(original::call);
        } catch (RuntimeException | Error error) {
            horizonqa$rethrowFatal(error);
            if (MultiplayerFiles.client() || !ClientSession.failActive(error)) throw error;
            try {
                Minecraft.getMinecraft()
                    .displayGuiScreen(null);
            } catch (RuntimeException | Error closingError) {
                horizonqa$rethrowFatal(closingError);
                if (closingError != error) error.addSuppressed(closingError);
            }
            ClientSession.tick(Phase.FRAME);
        }
    }

    @Unique
    private static void horizonqa$rethrowFatal(Throwable error) {
        if (FatalErrors.isFatal(error)) {
            if (ClientTestRuntime.isRunning()) ReportedRun.clientCrashed(error);
            throw (Error) error;
        }
    }
}
