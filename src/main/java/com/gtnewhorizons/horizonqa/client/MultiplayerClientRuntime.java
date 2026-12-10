package com.gtnewhorizons.horizonqa.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.IChatComponent;

import org.apache.commons.lang3.exception.ExceptionUtils;

import com.gtnewhorizons.horizonqa.HorizonQAMod;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;
import com.gtnewhorizons.horizonqa.api.client.MultiplayerClient;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles.Reply;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles.Request;
import com.gtnewhorizons.horizonqa.mixin.GuiDisconnectedAccessor;

import cpw.mods.fml.client.FMLClientHandler;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.LoaderState;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Connects a test client to its owned loopback server and dispatches only registered local actions. */
public final class MultiplayerClientRuntime {

    private final Path directory = MultiplayerFiles.participant();
    private final Path previousReady = MultiplayerFiles.previousParticipantReady();
    private boolean connecting;
    private NetworkManager playConnection;
    private long nextRequest = 1;
    private ClientTest session;
    private CompletableFuture<Void> shutdown;
    private long shutdownStarted;

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            if (shutdown == null) LwjglInput.isolateInput();
            ClientSession.tick(ClientTaskQueue.Phase.START);
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (Files.isRegularFile(
            MultiplayerFiles.directory()
                .resolve("stop"))) {
            if (shutdown == null) {
                shutdown = ClientSession.closeActive();
                shutdownStarted = System.nanoTime();
            }
            if (!shutdown.isDone() && System.nanoTime() - shutdownStarted < TimeUnit.SECONDS.toNanos(5)) return;
            Throwable failure = ClientTestRuntime.shutdownFailures(
                () -> ClientTestRuntime.finishSession(shutdown),
                LwjglInput::restoreInput,
                () -> mc.loadWorld(null),
                mc::shutdown);
            if (failure != null) HorizonQAMod.LOG.error("Multiplayer client shutdown failed", failure);
            FMLCommonHandler.instance()
                .exitJava(failure == null ? 0 : 2, false);
            return;
        }
        if (connecting && mc.currentScreen instanceof GuiDisconnected) {
            disconnected(
                ((GuiDisconnectedAccessor) mc.currentScreen).horizonqa$getDisconnectReason()
                    .getUnformattedText());
            return;
        }
        if (playConnection != null && mc.theWorld == null
            && (mc.currentScreen instanceof GuiMainMenu || !playConnection.isChannelOpen())) {
            IChatComponent reason = playConnection.getExitMessage();
            disconnected(reason == null ? "Client left the multiplayer world" : reason.getUnformattedText());
            return;
        }
        if (!connecting && Loader.instance()
            .hasReachedState(LoaderState.AVAILABLE)
            && (previousReady == null || Files.isRegularFile(previousReady))
            && Files.isRegularFile(
                MultiplayerFiles.directory()
                    .resolve("server-ready"))) {
            connecting = true;
            mc.gameSettings.guiScale = 1;
            FMLClientHandler forge = FMLClientHandler.instance();
            forge.setupServerList();
            forge.connectToServer(
                new GuiMainMenu(),
                new ServerData("Horizon-QA", "127.0.0.1:" + MultiplayerFiles.port()));
        }
        if (playConnection == null && mc.thePlayer != null && mc.theWorld != null) mc.displayGuiScreen(null);
        if (playConnection != null && mc.theWorld != null) dispatch();
        ClientSession.tick(ClientTaskQueue.Phase.END);
    }

    @SubscribeEvent
    public void frame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            LwjglInput.applyPointer();
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (playConnection == null && connecting && mc.theWorld != null && mc.thePlayer != null) {
            playConnection = mc.getNetHandler()
                .getNetworkManager();
            MultiplayerFiles.publish(directory.resolve("ready"), true);
        }
    }

    private void disconnected(String reason) {
        Path marker = directory.resolve("disconnected");
        if (!Files.isRegularFile(marker)) MultiplayerFiles.publish(marker, reason);
    }

    private void dispatch() {
        Request request = MultiplayerFiles.read(MultiplayerFiles.requestFile(directory, nextRequest), Request.class);
        if (request == null) return;
        nextRequest++;
        try {
            CompletionStage<?> completion;
            if (request.action.isEmpty()) {
                completion = ClientSession.closeActive();
                session = null;
            } else {
                if (session == null) {
                    session = MultiplayerClient.openSession(
                        directory.resolve("artifacts")
                            .resolve(request.id)
                            .toFile());
                }
                completion = MultiplayerClient.dispatch(session, request.action, request.argument);
            }
            completion.whenComplete((ignored, failure) -> reply(request, failure));
        } catch (RuntimeException | AssertionError failure) {
            reply(request, failure);
        }
    }

    private void reply(Request request, Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) cause = cause.getCause();
        MultiplayerFiles.publish(
            directory.resolve(request.id + ".reply.json"),
            new Reply(
                request.id,
                cause == null ? null : ExceptionUtils.getStackTrace(cause),
                cause instanceof AssertionError));
    }
}
