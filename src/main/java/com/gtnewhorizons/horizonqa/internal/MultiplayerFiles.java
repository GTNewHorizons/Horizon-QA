package com.gtnewhorizons.horizonqa.internal;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.regex.Pattern;

import org.apache.commons.lang3.exception.ExceptionUtils;

import com.google.gson.Gson;
import com.gtnewhorizons.horizonqa.api.GameTestAssumptionException;
import com.gtnewhorizons.horizonqa.api.GameTestInfrastructureException;

/** Exchanges requests and replies through the private directory of one supervised run. */
public final class MultiplayerFiles {

    private static final Gson JSON = new Gson();
    private static final Pattern ACTION_ID = Pattern.compile("[a-z][a-z0-9_.-]*:[A-Za-z0-9_.-]+");
    private static final String DIRECTORY = System.getProperty("horizonqa.multiplayer.dir", "");
    private static final String CLIENT = System.getProperty("horizonqa.multiplayer.client", "");

    private MultiplayerFiles() {}

    public static boolean server() {
        return !DIRECTORY.isEmpty() && CLIENT.isEmpty();
    }

    public static boolean client() {
        return !DIRECTORY.isEmpty() && !CLIENT.isEmpty();
    }

    public static Path directory() {
        if (DIRECTORY.isEmpty()) throw new IllegalStateException("Multiplayer mode is not enabled");
        return Paths.get(DIRECTORY);
    }

    public static Path participant(String name) {
        if (!name.matches("[A-Za-z0-9_]{1,16}")) throw new IllegalArgumentException("Invalid player name: " + name);
        return directory().resolve("player-" + name);
    }

    public static Path participant() {
        return participant(CLIENT);
    }

    public static Path previousParticipantReady() {
        List<String> players = players();
        int index = players.indexOf(CLIENT);
        if (index < 0) throw new IllegalStateException("Unknown multiplayer client: " + CLIENT);
        return index == 0 ? null : participant(players.get(index - 1)).resolve("ready");
    }

    public static Path requestFile(Path participant, long sequence) {
        return participant.resolve(sequence + ".request.json");
    }

    // A single atomic rename decides whether the client owns the action or the server expired it
    static Request claim(Path directory, long sequence) {
        Path claimed = directory.resolve(sequence + ".claimed.json");
        if (!moveRequest(directory, sequence, claimed)) return null;
        return read(claimed, Request.class);
    }

    static void expire(Path directory, long sequence) {
        moveRequest(directory, sequence, directory.resolve(sequence + ".expired.json"));
    }

    static boolean expired(Path directory, long sequence) {
        return Files.isRegularFile(directory.resolve(sequence + ".expired.json"));
    }

    private static boolean moveRequest(Path directory, long sequence, Path target) {
        Path source = requestFile(directory, sequence);
        if (!Files.isRegularFile(source)) return false;
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (NoSuchFileException lostRace) {
            return false;
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not take multiplayer request " + source, failure);
        }
    }

    public static void validateActionId(String id) {
        if (id == null || !ACTION_ID.matcher(id)
            .matches()) throw new IllegalArgumentException("Invalid multiplayer action ID: " + id);
    }

    public static List<String> players() {
        return Arrays.asList(
            System.getProperty("horizonqa.multiplayer.players", "")
                .split(",", -1));
    }

    public static int port() {
        return read(directory().resolve("port"), Integer.class);
    }

    public static void requestStop() {
        File marker = directory().resolve("stop")
            .toFile();
        try {
            if (!marker.createNewFile() && !marker.isFile()) {
                throw new IOException("Stop marker is not a file: " + marker);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not request multiplayer shutdown", failure);
        }
    }

    public static void publish(Path file, Object message) {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.write(
                temp,
                JSON.toJson(message)
                    .getBytes(StandardCharsets.UTF_8));
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not publish " + file, failure);
        }
    }

    public static <T> T read(Path file, Class<T> type) {
        if (!Files.isRegularFile(file)) return null;
        try {
            return JSON.fromJson(new String(Files.readAllBytes(file), StandardCharsets.UTF_8), type);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not read " + file, failure);
        }
    }

    /** Owns one client's read position and the barrier between action replies and the cleanup reply. */
    public static final class Inbox {

        private final Path directory;
        private long sequence = 1;
        private CompletableFuture<Void> inFlight = CompletableFuture.completedFuture(null);

        public Inbox(Path directory) {
            this.directory = directory;
        }

        public Request poll() {
            Request request = claim(directory, sequence);
            if (request != null || expired(directory, sequence)) sequence++;
            return request;
        }

        public void respond(Request request, CompletionStage<?> work, List<String> diagnostics) {
            if (request.action.isEmpty()) {
                CompletableFuture.allOf(inFlight, work.toCompletableFuture())
                    .whenComplete((unused, failure) -> reply(request, failure, diagnostics));
            } else {
                // Report action failures separately so they do not become cleanup errors as well
                inFlight = work.<Void>handle((unused, failure) -> {
                    reply(request, failure, diagnostics);
                    return null;
                })
                    .toCompletableFuture();
            }
        }

        public void reply(Request request, Throwable failure, List<String> diagnostics) {
            publish(directory.resolve(request.id + ".reply.json"), new Reply(request.id, failure, diagnostics));
        }
    }

    public static final class Request {

        public final String id;
        public final String action;
        public final String argument;
        public final boolean captureFailure;

        public Request(String id, String action, String argument, boolean captureFailure) {
            this.captureFailure = captureFailure;
            this.id = id;
            this.action = action;
            this.argument = argument;
        }
    }

    public static final class Reply {

        private enum Outcome {
            SUCCESS,
            ASSERTION,
            ASSUMPTION,
            INFRASTRUCTURE,
            FAILURE
        }

        public final String id;
        private final Outcome outcome;
        private final String error;
        private final String infrastructureKind;

        public final List<String> diagnostics;

        public Reply(String id, Throwable failure, List<String> diagnostics) {
            this.diagnostics = diagnostics;
            this.id = id;
            Throwable cause = GameTestSequence.unwrapCompletion(failure);
            if (cause == null) outcome = Outcome.SUCCESS;
            else if (cause instanceof GameTestInfrastructureException) outcome = Outcome.INFRASTRUCTURE;
            else if (cause instanceof GameTestAssumptionException) outcome = Outcome.ASSUMPTION;
            else if (cause instanceof AssertionError) outcome = Outcome.ASSERTION;
            else outcome = Outcome.FAILURE;
            infrastructureKind = cause instanceof GameTestInfrastructureException infrastructure ? infrastructure.kind()
                : null;
            error = switch (outcome) {
                case SUCCESS -> null;
                case ASSUMPTION -> cause.getMessage();
                default -> ExceptionUtils.getStackTrace(cause);
            };
        }

        void complete(CompletableFuture<Void> result, String player, String action) {
            if (outcome == Outcome.SUCCESS) {
                result.complete(null);
                return;
            }
            String message = player + " / " + action + ": " + error;
            result.completeExceptionally(switch (outcome) {
                case ASSERTION -> new AssertionError(message);
                case ASSUMPTION -> new GameTestAssumptionException(message);
                case INFRASTRUCTURE -> new GameTestInfrastructureException(infrastructureKind, message);
                case FAILURE -> new IllegalStateException(message);
                default -> throw new IllegalStateException("Unexpected client outcome: " + outcome);
            });
        }
    }
}
