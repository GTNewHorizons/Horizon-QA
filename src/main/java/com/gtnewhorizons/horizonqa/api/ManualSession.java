package com.gtnewhorizons.horizonqa.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import javax.annotation.Nonnull;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;

import com.gtnewhorizons.horizonqa.HorizonQAProperties;
import com.gtnewhorizons.horizonqa.internal.FatalErrors;
import com.gtnewhorizons.horizonqa.internal.GameTestRunner;
import com.gtnewhorizons.horizonqa.internal.ScratchWorldMobs;

/**
 * A developer-owned laboratory with real world ticks, physical controls and no test verdict or execution timeout.
 * Setup and callbacks run on the server thread. Register restoration before mutating fixtures or global state.
 */
public final class ManualSession implements AutoCloseable {

    private final WorldServer world;
    private final EntityPlayerMP player;
    private final GameTestRunner runner = new GameTestRunner();
    private final Deque<Runnable> cleanup = new ArrayDeque<>();
    private final List<Runnable> ticks = new ArrayList<>();
    private boolean closed;

    private ManualSession(WorldServer world, EntityPlayerMP player) {
        this.world = world;
        this.player = player;
    }

    /**
     * Acquires execution before setup. Call on the server thread after the integrated player is ready.
     *
     * @throws IllegalArgumentException if the world and player do not belong to the active manual laboratory
     */
    @Nonnull
    public static ManualSession open(@Nonnull WorldServer world, @Nonnull EntityPlayerMP player,
        @Nonnull Consumer<ManualSession> setup) {
        if (!ScratchWorldMobs.INSTANCE.owns(world) || player == null
            || player.worldObj != world
            || HorizonQAProperties.manualSessionId()
                .isEmpty()) {
            throw new IllegalArgumentException(
                "Manual sessions require the player and scratch world of an active laboratory");
        }
        Objects.requireNonNull(setup, "setup");
        ManualSession session = new ManualSession(world, player);
        if (!session.runner.tryStartManual(() -> {
            session.onClose(() -> ScratchWorldMobs.INSTANCE.setEnabled(false));
            setup.accept(session);
            session.runner.onManualTick(session::tick);
        }, session::restore)) {
            throw new IllegalStateException("Another Horizon-QA execution already owns the world");
        }
        return session;
    }

    @Nonnull
    public WorldServer world() {
        return world;
    }

    @Nonnull
    public EntityPlayerMP player() {
        return player;
    }

    /**
     * Enables ambient and direct spawning. Template mobs are admitted even with spawning disabled.
     * Disabling or closing the lab removes existing mobs in loaded dimensions. Call on the server thread.
     */
    public void mobs(boolean enabled) {
        requireOpen();
        ScratchWorldMobs.INSTANCE.setEnabled(enabled);
    }

    /** Places a named template on the lab grid, without rotation. */
    public PlacedStructure placeStructure(String template) {
        return placeStructure(template, 0);
    }

    /**
     * Places a template on the lab grid with 0 to 3 clockwise quarter turns.
     * Each template name identifies one fixture for /qa tp. The session keeps its chunks loaded and clears
     * its footprint on close, including after failed setup. Call on the server thread.
     */
    public PlacedStructure placeStructure(String template, int rotation) {
        requireOpen();
        return runner.placeManualStructure(world, template, rotation, this::onClose);
    }

    /**
     * Registers restoration before a mutation, in reverse setup order. Also runs after failed setup.
     * During server shutdown, nonfatal cleanup failures are logged after all callbacks have run.
     */
    public void onClose(@Nonnull Runnable action) {
        requireOpen();
        cleanup.addFirst(action);
    }

    /** Registers a supply callback after each world tick. Machine controllers retain processing and validation. */
    public void onTick(@Nonnull Runnable action) {
        requireOpen();
        ticks.add(Objects.requireNonNull(action, "action"));
    }

    private void tick() {
        int count = ticks.size();
        for (int i = 0; !closed && i < count; i++) ticks.get(i)
            .run();
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("Manual laboratory is closed");
    }

    private void restore() {
        if (closed) return;
        closed = true;
        ticks.clear();
        Throwable failure = null;
        while (!cleanup.isEmpty()) {
            try {
                cleanup.removeFirst()
                    .run();
            } catch (RuntimeException | Error thrown) {
                if (failure == null) failure = thrown;
                else if (FatalErrors.isFatal(thrown) && !FatalErrors.isFatal(failure)) {
                    thrown.addSuppressed(failure);
                    failure = thrown;
                } else if (failure != thrown) failure.addSuppressed(thrown);
            }
        }
        if (failure instanceof RuntimeException) throw (RuntimeException) failure;
        if (failure instanceof Error) throw (Error) failure;
    }

    @Override
    public void close() {
        runner.closeManual();
    }

    /** Marks a public static void setup(ManualSession) method inside a GameTestHolder. */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    public @interface Setup {}
}
