package com.gtnewhorizons.horizonqa.internal;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.gtnewhorizons.horizonqa.HorizonQAMod;
import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles.Reply;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles.Request;
import com.gtnewhorizons.horizonqa.structure.TemplateException;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.LoaderState;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Runs on the dedicated server thread and keeps the server authoritative for the scenario. */
public final class MultiplayerRun {

    private static MultiplayerRun active;

    private final Runnable start;
    private final List<String> players = Collections.unmodifiableList(new ArrayList<>(MultiplayerFiles.players()));
    private final Map<String, Participant> participants = new LinkedHashMap<>();
    private ChunkCoordinates waitingPosition;
    private boolean listening;
    private boolean started;

    public MultiplayerRun(Runnable start) {
        if (active != null) throw new IllegalStateException("Multiplayer run already active");
        if (players.isEmpty() || new LinkedHashSet<>(players).size() != players.size()) {
            throw new IllegalArgumentException("Multiplayer player names must be unique");
        }
        for (String name : players) participants.put(name, new Participant(name, MultiplayerFiles.participant(name)));
        this.start = start;
        active = this;
    }

    public static MultiplayerRun current() {
        if (active == null) throw new IllegalStateException("This scenario requires runMultiplayerTests");
        return active;
    }

    public List<String> players() {
        return players;
    }

    public EntityPlayerMP player(String name) {
        if (!players.contains(name))
            throw new IllegalArgumentException("Unknown multiplayer client " + name + " in " + players);
        EntityPlayerMP player = connected(name);
        if (player == null) throw new IllegalStateException("Multiplayer client disconnected: " + name);
        return player;
    }

    private static EntityPlayerMP connected(String name) {
        return MinecraftServer.getServer()
            .getConfigurationManager()
            .func_152612_a(name);
    }

    public CompletableFuture<Void> action(GameTestSequence sequence, String player, String action, String argument) {
        MultiplayerFiles.validateActionId(action);
        Objects.requireNonNull(argument, "argument");
        player(player);
        return participants.get(player)
            .action(sequence, action, argument);
    }

    public CompletableFuture<Void> finishCase(GameTestHelper helper) {
        List<CompletableFuture<Void>> cleanup = new ArrayList<>();
        for (Participant participant : participants.values()) {
            if (!participant.used) continue;
            String player = participant.name;
            try {
                participant.finishCase(helper);
                player(player);
                cleanup.add(
                    participant.send("", "", helper.hasFailed(), line -> helper.recordDiagnostic(player + " " + line)));
            } catch (RuntimeException failure) {
                // One missing participant must not short-circuit cleanup of the other windows
                CompletableFuture<Void> failed = new CompletableFuture<>();
                failed.completeExceptionally(failure);
                cleanup.add(failed);
            }
        }
        return CompletableFuture.allOf(cleanup.toArray(new CompletableFuture<?>[0]));
    }

    @SubscribeEvent
    public void playerJoined(PlayerLoggedInEvent event) {
        if (waitingPosition == null || !(event.player instanceof EntityPlayerMP player)
            || !players.contains(player.getCommandSenderName())) return;
        player.playerNetServerHandler.setPlayerLocation(
            waitingPosition.posX + 0.5,
            waitingPosition.posY,
            waitingPosition.posZ + 0.5,
            player.rotationYaw,
            player.rotationPitch);
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (Files.isRegularFile(
            MultiplayerFiles.directory()
                .resolve("stop"))) {
            MinecraftServer.getServer()
                .initiateShutdown();
            return;
        }
        if (!listening) {
            if (!Loader.instance()
                .hasReachedState(LoaderState.SERVER_STARTED)) return;
            if (HorizonQAProperties.usesVoidWorld()) waitingPosition = prepareArrivalPad(
                MinecraftServer.getServer()
                    .worldServerForDimension(0));
            MultiplayerFiles.publish(
                MultiplayerFiles.directory()
                    .resolve("server-ready"),
                true);
            listening = true;
        }
        if (!started) {
            for (String player : players) {
                if (connected(player) == null || !Files.isRegularFile(
                    MultiplayerFiles.participant(player)
                        .resolve("ready")))
                    return;
            }
            started = true;
            start.run();
        }
        for (Participant participant : participants.values()) {
            participant.poll(name -> connected(name) != null);
        }
    }

    static final class Participant {

        private final String name;
        private final Path directory;
        private long sent;
        private Pending pending;
        private boolean used;

        Participant(String name, Path directory) {
            this.name = name;
            this.directory = directory;
        }

        CompletableFuture<Void> action(GameTestSequence sequence, String action, String argument) {
            // Cancelling another player's action can trigger a fallback after this player's withdrawal.
            if (used) sequence.requireExecuting();
            else sequence.onExecutionEnd(this::withdraw);
            CompletableFuture<Void> result = send(action, argument, false, ignored -> {});
            used = true;
            return result;
        }

        private void withdraw() {
            if (pending == null) return;
            MultiplayerFiles.expire(directory, sent);
            pending.result.cancel(false);
        }

        private CompletableFuture<Void> send(String action, String argument, boolean captureFailure,
            Consumer<String> diagnostic) {
            if (pending != null) throw new IllegalStateException("Client already has an active action: " + name);
            long sequence = sent + 1;
            String id = Long.toString(sequence);
            MultiplayerFiles.publish(
                MultiplayerFiles.requestFile(directory, sequence),
                new Request(id, action, argument, captureFailure));
            sent = sequence;
            pending = new Pending(id, action, new CompletableFuture<>(), diagnostic);
            return pending.result;
        }

        void finishCase(GameTestHelper helper) {
            used = false;
            if (pending == null) return;
            helper.recordDiagnostic(name + " pendingAction=" + pending.action);
            pending = null;
        }

        void poll(Predicate<String> isConnected) {
            // Keep the canceled action for finishCase diagnostics even if a late reply arrives
            Pending action = pending;
            if (action == null || action.result.isCancelled()) return;
            Reply reply = MultiplayerFiles.read(directory.resolve(action.id + ".reply.json"), Reply.class);
            if (!isConnected.test(name)) {
                pending = null;
                action.result
                    .completeExceptionally(new IllegalStateException("Multiplayer client disconnected: " + name));
            } else if (reply != null && action.id.equals(reply.id)) {
                pending = null;
                reply.diagnostics.forEach(action.diagnostic);
                reply.complete(action.result, name, action.action);
            }
        }
    }

    private static ChunkCoordinates prepareArrivalPad(WorldServer world) {
        int x = HorizonQAProperties.gridOriginX();
        // Cells grow toward positive Z; keep the whole arrival pad outside their cleanup margin
        int z = HorizonQAProperties.gridOriginZ() - GameTestGridLayout.INTER_CELL_GAP - 2;
        int y = 64;
        try {
            HorizonQAMod.CHUNK_LOADER.forceChunksStrict(world, x - 1, y - 1, z - 1, x + 1, y, z + 1);
        } catch (TemplateException e) {
            throw new IllegalStateException("Could not load the multiplayer arrival pad", e);
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.setBlock(x + dx, y - 1, z + dz, Blocks.bedrock);
                if (world.getBlock(x + dx, y - 1, z + dz) != Blocks.bedrock)
                    throw new IllegalStateException("Missing floor at " + (x + dx) + "," + (y - 1) + "," + (z + dz));
            }
        }
        world.setSpawnLocation(x, y, z);
        return new ChunkCoordinates(x, y, z);
    }

    private static final class Pending {

        final String id;
        final String action;
        final CompletableFuture<Void> result;
        final Consumer<String> diagnostic;

        Pending(String id, String action, CompletableFuture<Void> result, Consumer<String> diagnostic) {
            this.diagnostic = diagnostic;
            this.id = id;
            this.action = action;
            this.result = result;
        }
    }
}
