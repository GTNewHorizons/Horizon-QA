package com.gtnewhorizons.horizonqa.api.client;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;

/** Registers client-side actions for supervised multiplayer scenarios. */
public final class MultiplayerClient {

    // Mods register once during client initialization, before any scenario opens a session
    private static final Map<String, BiFunction<ClientTest, String, CompletionStage<?>>> ACTIONS = new HashMap<>();

    private MultiplayerClient() {}

    /** Registers an action or assertion that completes before the client-thread callback returns. */
    public static void registerSync(String id, BiConsumer<ClientTest, String> action) {
        Objects.requireNonNull(action, "action");
        register(id, (client, argument) -> {
            action.accept(client, argument);
            return CompletableFuture.completedFuture(null);
        });
    }

    /**
     * Registers a client-thread action during mod initialization. Its stage completes when the work and checks finish.
     *
     * @throws IllegalArgumentException if the action ID is invalid or already registered on a participant
     */
    public static void register(String id, BiFunction<ClientTest, String, CompletionStage<?>> action) {
        if (!MultiplayerFiles.client()) return;
        MultiplayerFiles.validateActionId(id);
        if (ACTIONS.putIfAbsent(id, Objects.requireNonNull(action, "action")) != null) {
            throw new IllegalArgumentException("Duplicate multiplayer client action: " + id);
        }
    }

    /**
     * Invokes a registered action on behalf of the local multiplayer runtime.
     *
     * @throws IllegalArgumentException if this client has no action with the given ID
     */
    public static CompletionStage<?> dispatch(ClientTest session, String id, String argument) {
        BiFunction<ClientTest, String, CompletionStage<?>> action = ACTIONS.get(id);
        if (action == null) throw new IllegalArgumentException("Unknown multiplayer client action: " + id);
        return Objects
            .requireNonNull(action.apply(session, argument), "Multiplayer action must return a completion stage");
    }

    /**
     * Opens the client session for the local multiplayer runtime.
     *
     * @throws IllegalStateException if the client is not a supervised multiplayer participant
     */
    public static ClientTest openSession(File artifacts) {
        if (!MultiplayerFiles.client()) throw new IllegalStateException("Multiplayer client mode is disabled");
        return ClientTest.activate(artifacts);
    }
}
