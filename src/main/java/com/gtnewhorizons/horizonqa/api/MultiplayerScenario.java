package com.gtnewhorizons.horizonqa.api;

import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import net.minecraft.entity.player.EntityPlayerMP;

import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;
import com.gtnewhorizons.horizonqa.internal.SequenceRunner;
import com.gtnewhorizons.horizonqa.internal.SequenceRunner.StepOperation;

/** Builds deferred server and client steps for one dedicated-server test. */
public final class MultiplayerScenario {

    private static final int DEFAULT_TIMEOUT_TICKS = 100;
    private final MultiplayerTest session;
    private final SequenceRunner sequence;
    private boolean finished;

    MultiplayerScenario(MultiplayerTest session, SequenceRunner sequence) {
        this.session = session;
        this.sequence = sequence;
    }

    /** Resolves a launcher username on the server before any steps are scheduled. */
    public EntityPlayerMP client(String name) {
        return session.player(name);
    }

    /**
     * Selects a participant by zero-based position in the launcher's player list.
     *
     * @throws IllegalArgumentException if the launcher did not start a participant at this index
     */
    public EntityPlayerMP client(int index) {
        var players = session.players();
        if (index < 0 || index >= players.size())
            throw new IllegalArgumentException("No client at index " + index + " in " + players);
        return client(players.get(index));
    }

    /** Schedules an action once on this participant. */
    public MultiplayerScenario act(EntityPlayerMP player, String id) {
        return act(player, id, "");
    }

    /** Schedules an action with an argument, allowing 100 server ticks for completion. */
    public MultiplayerScenario act(EntityPlayerMP player, String id, String argument) {
        return act(player, id, argument, DEFAULT_TIMEOUT_TICKS);
    }

    /** Schedules an action once with an explicit tick budget. */
    public MultiplayerScenario act(EntityPlayerMP player, String id, String argument, int ticks) {
        String name = participant(player, id, argument);
        steps().thenExecuteAsync(
            StepOperation.CLIENT_ACTION,
            name + ": " + id,
            ticks,
            () -> session.action(name, id, argument));
        return this;
    }

    /** Retries a client assertion without an argument. */
    public MultiplayerScenario await(EntityPlayerMP player, String id) {
        return await(player, id, "");
    }

    /** Retries assertion failures for up to 100 server ticks, with only one attempt in flight. */
    public MultiplayerScenario await(EntityPlayerMP player, String id, String argument) {
        return await(player, id, argument, DEFAULT_TIMEOUT_TICKS);
    }

    /** Retries only assertion failures within the given budget. Other exceptions end the wait immediately. */
    public MultiplayerScenario await(EntityPlayerMP player, String id, String argument, int ticks) {
        String name = participant(player, id, argument);
        steps().thenWaitUntilAsync(
            StepOperation.CLIENT_WAIT,
            name + ": " + id,
            ticks,
            () -> session.action(name, id, argument));
        return this;
    }

    private String participant(EntityPlayerMP player, String id, String argument) {
        MultiplayerFiles.validateActionId(id);
        Objects.requireNonNull(argument, "argument");
        String name = player.getCommandSenderName();
        if (!session.players()
            .contains(name)) throw new IllegalArgumentException("Unknown multiplayer client " + name);
        return name;
    }

    /** Runs a server action once. */
    public MultiplayerScenario server(String label, Runnable action) {
        steps().thenServerAction(Objects.requireNonNull(label, "label"), action);
        return this;
    }

    /** Retries a server assertion for up to 100 server ticks. */
    public MultiplayerScenario awaitServer(String label, Runnable assertion) {
        return awaitServer(label, DEFAULT_TIMEOUT_TICKS, assertion);
    }

    /** Retries a server assertion within the given tick budget. */
    public MultiplayerScenario awaitServer(String label, int ticks, Runnable assertion) {
        steps().thenServerWait(Objects.requireNonNull(label, "label"), ticks, assertion);
        return this;
    }

    /** Waits up to 100 server ticks until the condition returns true. */
    public MultiplayerScenario awaitServer(String label, BooleanSupplier condition) {
        return awaitServer(label, DEFAULT_TIMEOUT_TICKS, condition);
    }

    /** Waits until the condition returns true, within the given tick budget. */
    public MultiplayerScenario awaitServer(String label, int ticks, BooleanSupplier condition) {
        return awaitServer(label, ticks, SequenceRunner.asAssertion(condition));
    }

    /** Starts custom work on the server thread once and waits up to 100 server ticks for its stage. */
    public MultiplayerScenario async(String label, Function<MultiplayerTest, ? extends CompletionStage<?>> action) {
        return async(label, DEFAULT_TIMEOUT_TICKS, action);
    }

    /** Starts custom work once. Return a stage covering every action dispatched by this step. */
    public MultiplayerScenario async(String label, int ticks,
        Function<MultiplayerTest, ? extends CompletionStage<?>> action) {
        Objects.requireNonNull(action, "action");
        steps().thenExecuteAsync(Objects.requireNonNull(label, "label"), ticks, () -> action.apply(session));
        return this;
    }

    /** Retries an asynchronous assertion for up to 100 server ticks, with at most one attempt in flight. */
    public MultiplayerScenario awaitAsync(String label,
        Function<MultiplayerTest, ? extends CompletionStage<?>> assertion) {
        return awaitAsync(label, DEFAULT_TIMEOUT_TICKS, assertion);
    }

    /** Starts each attempt on the server thread and retries only assertion failures within the given budget. */
    public MultiplayerScenario awaitAsync(String label, int ticks,
        Function<MultiplayerTest, ? extends CompletionStage<?>> assertion) {
        Objects.requireNonNull(assertion, "assertion");
        steps().thenWaitUntilAsync(Objects.requireNonNull(label, "label"), ticks, () -> assertion.apply(session));
        return this;
    }

    private SequenceRunner steps() {
        if (finished) throw new IllegalStateException("Scenario is already complete");
        return sequence;
    }

    /** Appends the success step and finishes building this scenario. */
    public void succeed() {
        steps().thenSucceed();
        finished = true;
    }
}
