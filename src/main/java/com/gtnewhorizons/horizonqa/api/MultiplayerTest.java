package com.gtnewhorizons.horizonqa.api;

import java.util.List;
import java.util.concurrent.CompletionStage;

import net.minecraft.entity.player.EntityPlayerMP;

import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;
import com.gtnewhorizons.horizonqa.internal.MultiplayerRun;
import com.gtnewhorizons.horizonqa.internal.SequenceRunner;

/** Controls the real players and separately launched clients of a supervised multiplayer test. */
public final class MultiplayerTest {

    private final MultiplayerRun run;
    private final SequenceRunner sequence;

    private MultiplayerTest(MultiplayerRun run, SequenceRunner sequence) {
        this.sequence = sequence;
        this.run = run;
    }

    /** Reports whether the dedicated server is running a supervised multiplayer session. */
    public static boolean isEnabled() {
        return MultiplayerFiles.server();
    }

    /** Starts the test's only sequence and registers client cleanup on the dedicated server. */
    public static MultiplayerScenario scenario(GameTestHelper helper) {
        MultiplayerRun run = MultiplayerRun.current();
        var sequence = (SequenceRunner) helper.startSequence();
        helper.afterTestAsync(200, () -> run.finishCase(helper));
        return new MultiplayerScenario(new MultiplayerTest(run, sequence), sequence);
    }

    /** Returns the launcher-supplied player names in launch order. */
    public List<String> players() {
        return run.players();
    }

    /** Resolves the live server player for a participating client. */
    public EntityPlayerMP player(String name) {
        return run.player(name);
    }

    /**
     * Dispatches a named action from the server thread. Return its stage from an async or awaitAsync callback.
     * Each client accepts one action at a time. Actions receive a scenario-defined string argument.
     * Unread actions are withdrawn when the sequence ends, before asynchronous cleanup starts.
     */
    public CompletionStage<Void> action(String player, String action, String argument) {
        return run.action(sequence, player, action, argument);
    }
}
