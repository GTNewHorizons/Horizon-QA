package com.gtnewhorizons.horizonqa.mixin;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;

import net.minecraft.network.NetworkSystem;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.world.WorldType;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnewhorizons.horizonqa.HorizonQAMod;
import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;
import com.gtnewhorizons.horizonqa.world.GameTestWorldType;

import cpw.mods.fml.common.FMLCommonHandler;

@Mixin(DedicatedServer.class)
public abstract class MixinDedicatedServer {

    @Shadow
    private boolean canSpawnStructures;

    @Redirect(
        method = "startServer",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/WorldType;parseWorldType(Ljava/lang/String;)Lnet/minecraft/world/WorldType;"))
    private static WorldType gametest$forceLevelTypeProperty(String name) {
        if (HorizonQAProperties.usesVoidWorld()) {
            return GameTestWorldType.INSTANCE;
        }
        return WorldType.parseWorldType(name);
    }

    @Redirect(
        method = "startServer",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/NetworkSystem;addLanEndpoint(Ljava/net/InetAddress;I)V"))
    private void gametest$skipBind(NetworkSystem net, InetAddress address, int port) throws IOException {
        if (MultiplayerFiles.server()) {
            var endpoints = ((NetworkSystemAccessor) net).horizonqa$getEndpoints();
            int index = endpoints.size();
            net.addLanEndpoint(InetAddress.getByName("127.0.0.1"), 0);
            InetSocketAddress bound = (InetSocketAddress) endpoints.get(index)
                .channel()
                .localAddress();
            MultiplayerFiles.publish(
                MultiplayerFiles.directory()
                    .resolve("port"),
                bound.getPort());
        } else if (HorizonQAProperties.autoRunTests() && HorizonQAProperties.stopServerAfterRun()) {
            HorizonQAMod.LOG.info("GameTest: skipping dedicated server network bind (would have used port {})", port);
        } else net.addLanEndpoint(address, port);
    }

    @Inject(
        method = "startServer",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/dedicated/DedicatedServer;loadAllWorlds(Ljava/lang/String;Ljava/lang/String;JLnet/minecraft/world/WorldType;Ljava/lang/String;)V",
            shift = At.Shift.BEFORE))
    private void gametest$tuneDedicatedFlags(CallbackInfoReturnable<Boolean> cir) {
        if (!HorizonQAProperties.usesHeadlessServerBehavior()) {
            return;
        }
        MinecraftServer self = (MinecraftServer) (Object) this;
        self.setCanSpawnAnimals(false);
        self.setCanSpawnNPCs(false);
        this.canSpawnStructures = false;
    }

    /** A completed run exits with its own code first. Vanilla exits with 0 even after a mod loading or tick crash. */
    @Inject(method = "systemExitNow", at = @At("HEAD"))
    private void gametest$failIncompleteRun(CallbackInfo ci) {
        if (HorizonQAProperties.autoRunTests() && HorizonQAProperties.stopServerAfterRun()) {
            FMLCommonHandler.instance()
                .exitJava(2, false);
        }
    }

    @Inject(method = "allowSpawnMonsters", at = @At("HEAD"), cancellable = true)
    private void gametest$noHostileSpawns(CallbackInfoReturnable<Boolean> cir) {
        if (HorizonQAProperties.usesHeadlessServerBehavior()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "getAllowNether", at = @At("HEAD"), cancellable = true)
    private void gametest$disableNether(CallbackInfoReturnable<Boolean> cir) {
        if (HorizonQAProperties.usesHeadlessServerBehavior() && !MultiplayerFiles.server()) {
            cir.setReturnValue(false);
        }
    }
}
