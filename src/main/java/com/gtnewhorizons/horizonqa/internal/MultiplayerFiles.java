package com.gtnewhorizons.horizonqa.internal;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import com.google.gson.Gson;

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
        return Integer.getInteger("horizonqa.multiplayer.port", -1);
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

    public static final class Request {

        public final String id;
        public final String action;
        public final String argument;

        public Request(String id, String action, String argument) {
            this.id = id;
            this.action = action;
            this.argument = argument;
        }
    }

    public static final class Reply {

        public final String id;
        public final String error;
        public final boolean assertion;

        public Reply(String id, String error, boolean assertion) {
            this.id = id;
            this.error = error;
            this.assertion = assertion;
        }
    }
}
