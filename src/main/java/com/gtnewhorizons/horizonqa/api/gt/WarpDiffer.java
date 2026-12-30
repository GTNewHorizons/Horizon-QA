package com.gtnewhorizons.horizonqa.api.gt;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.event.MachineDeformed;
import com.gtnewhorizons.horizonqa.api.event.MachineExploded;
import com.gtnewhorizons.horizonqa.api.event.MachineFormed;
import com.gtnewhorizons.horizonqa.api.event.MaintenanceIssueAppeared;
import com.gtnewhorizons.horizonqa.api.event.RecipeAborted;
import com.gtnewhorizons.horizonqa.api.event.RecipeFinished;
import com.gtnewhorizons.horizonqa.api.event.RecipeProgressed;
import com.gtnewhorizons.horizonqa.api.event.RecipeStarted;
import com.gtnewhorizons.horizonqa.api.event.state.DeformedCause;
import com.gtnewhorizons.horizonqa.api.event.state.ExplodedCause;
import com.gtnewhorizons.horizonqa.api.event.state.FormedCause;
import com.gtnewhorizons.horizonqa.api.event.state.HatchTopology;
import com.gtnewhorizons.horizonqa.api.event.state.MaintenanceSnapshot;
import com.gtnewhorizons.horizonqa.api.event.state.RecipeStateSnapshot;
import com.gtnewhorizons.horizonqa.api.gt.adapter.GTAdapter;
import com.gtnewhorizons.horizonqa.internal.TestEventRecorder;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/**
 * Per-warp diff helper. Pre-snapshots watched controllers, then on every simulated tick compares fresh state
 * against the last snapshot and records {@link com.gtnewhorizons.horizonqa.api.event.TestEvent}s for the
 * transitions described in the implementation plan.
 *
 * <p>
 * One instance per call to {@link TimeWarpHandler#fastForward}. All snapshot reads are quarantined behind the
 * supplied {@link GTAdapter}.
 */
final class WarpDiffer {

    private final WorldServer world;
    private final TestEventRecorder recorder;
    private final GTAdapter adapter;
    private final List<Watch> watched = new ArrayList<>();
    private final Map<IMetaTileEntity, Watch> byController = new IdentityHashMap<>();

    private static final class Watch {

        final TestPos pos;
        final IMetaTileEntity controller;
        final List<Observation> updates = new ArrayList<>(2);
        Observation previous;
        boolean finalTick;
        MaintenanceSnapshot maintenance;
        int milestone;

        Watch(TestPos pos, IMetaTileEntity controller, MaintenanceSnapshot maintenance) {
            this.pos = pos;
            this.controller = controller;
            this.maintenance = maintenance;
        }

        Observation latest() {
            return updates.isEmpty() ? previous : updates.get(updates.size() - 1);
        }
    }

    @Desugar
    private record Observation(RecipeStateSnapshot recipe, long recipesDone, String shutdownKey, boolean finished) {}

    private Observation observe(IMetaTileEntity mte, Observation previous, boolean finalUpdate) {
        RecipeStateSnapshot recipe = adapter.snapshotRecipeState(mte);
        String shutdownKey = null;
        boolean finished = false;
        if (previous != null && previous.recipe()
            .isActive()) {
            RecipeStateSnapshot prev = previous.recipe();
            if (!recipe.isActive()) {
                var shutdown = adapter.getRecipeShutdownReason(mte, previous.recipesDone());
                if (shutdown != null) shutdownKey = shutdown.getKey();
            }
            // A relink can take a newly started multi-tick cycle straight to the next cycle at zero.
            boolean reset = recipe.progressTime() < prev.progressTime()
                || (finalUpdate && prev.maxProgressTime() > 1 && recipe.progressTime() == 0);
            // One-tick cycles also stay at zero. Neither a new duration nor a new count proves a restart by itself.
            boolean countedRestart = recipe.progressTime() == 0 && recipe.maxProgressTime() != prev.maxProgressTime()
                && adapter.reachedRecipeEnd(mte, previous.recipesDone(), false);
            if (!recipe.isActive() || reset || countedRestart) {
                finished = shutdownKey == null && adapter.reachedRecipeEnd(mte, previous.recipesDone(), finalUpdate);
            }
        }
        return new Observation(recipe, adapter.getRecipesDone(mte), shutdownKey, finished);
    }

    WarpDiffer(WorldServer world, TestEventRecorder recorder, GTAdapter adapter) {
        this.world = world;
        this.recorder = recorder;
        this.adapter = adapter;
    }

    /**
     * Take pre-warp snapshots and emit {@code MachineFormed(OBSERVED_ON_FIRST_POLL)} for already-formed controllers.
     */
    void primeBeforeWarp(List<TestPos> positions) {
        for (TestPos pos : positions) {
            IMetaTileEntity mte = mteAt(pos);
            if (mte == null) throw new IllegalArgumentException(
                "No GregTech machine at watched position " + pos
                    + ". Watched positions are world-absolute, use helper.absolute(...)");
            Observation snap = observe(mte, null, false);
            Watch watch = new Watch(pos, mte, adapter.snapshotMaintenance(mte));
            watched.add(watch);
            byController.put(mte, watch);
            watch.previous = snap;
            if (snap.recipe()
                .formed()) {
                String cls = mte.getClass()
                    .getSimpleName();
                HatchTopology topo = adapter.snapshotHatches(mte);
                recorder.record(
                    () -> new MachineFormed(
                        recorder.clock()
                            .tick(),
                        pos,
                        cls,
                        FormedCause.OBSERVED_ON_FIRST_POLL,
                        topo));
            }
        }
    }

    void observeController(IMetaTileEntity controller, boolean afterTick) {
        Watch watch = byController.get(controller);
        if (watch == null || mteAt(watch.pos) != controller) return;
        Observation last = watch.latest();
        // Relinking between two plant updates can advance the same unit twice in one tick.
        if (afterTick || last.recipe()
            .isActive() != adapter.isActive(controller)) {
            watch.updates.add(observe(controller, last, afterTick && watch.finalTick));
        }
        watch.finalTick = !afterTick && adapter.isFinalRecipeTick(controller);
    }

    /** Emit transitions in watch order, independently of the order in which the progress tiles ticked. */
    void onTickEnd() {
        for (var it = watched.iterator(); it.hasNext();) {
            Watch watch = it.next();
            TestPos pos = watch.pos;
            IMetaTileEntity mte = mteAt(pos);
            Observation prev = watch.previous;
            if (mte != watch.controller) {
                if (mte == null) handleControllerGone(watch);
                byController.remove(watch.controller);
                it.remove();
                continue;
            }

            Observation now = observe(mte, watch.latest(), false);
            diffFormation(pos, mte, prev.recipe(), now.recipe());
            for (Observation update : watch.updates) {
                diffRecipe(watch, prev, update);
                prev = update;
            }
            diffRecipe(watch, prev, now);
            diffMaintenance(watch);
            watch.previous = now;
            watch.updates.clear();
            watch.finalTick = false;
        }
    }

    private void diffFormation(TestPos pos, IMetaTileEntity mte, RecipeStateSnapshot prev, RecipeStateSnapshot now) {
        if (prev.formed() == now.formed()) return;
        if (now.formed()) {
            String cls = mte.getClass()
                .getSimpleName();
            HatchTopology topo = adapter.snapshotHatches(mte);
            recorder.record(
                () -> new MachineFormed(
                    recorder.clock()
                        .tick(),
                    pos,
                    cls,
                    FormedCause.FORMED_DURING_WARP,
                    topo));
        } else {
            recorder.record(
                () -> new MachineDeformed(
                    recorder.clock()
                        .tick(),
                    pos,
                    DeformedCause.BLOCK_CHANGED));
        }
    }

    private void diffRecipe(Watch watch, Observation before, Observation after) {
        TestPos pos = watch.pos;
        RecipeStateSnapshot prev = before.recipe();
        RecipeStateSnapshot now = after.recipe();
        boolean wasRunning = prev.maxProgressTime() > 0 && prev.progressTime() > 0;
        boolean nowRunning = now.maxProgressTime() > 0 && now.progressTime() > 0;

        if (!wasRunning && nowRunning) {
            recorder.record(
                () -> new RecipeStarted(
                    recorder.clock()
                        .tick(),
                    pos,
                    now.eut(),
                    now.maxProgressTime(),
                    now.parallels()));
            watch.milestone = 0;
        }

        if (nowRunning && now.maxProgressTime() > 0) {
            int percent = (int) (100L * now.progressTime() / now.maxProgressTime());
            int milestone = percent / 25 * 25;
            if (milestone > watch.milestone && milestone > 0 && milestone < 100) {
                final int m = milestone;
                final int pt = now.progressTime();
                final int max = now.maxProgressTime();
                recorder.record(
                    () -> new RecipeProgressed(
                        recorder.clock()
                            .tick(),
                        pos,
                        pt,
                        max,
                        m));
                watch.milestone = milestone;
            }
        }

        if (prev.isActive() && (!now.isActive() || after.finished())) {
            int progressAtStop = prev.progressTime();
            int maxProgress = prev.maxProgressTime();
            String shutdown = after.shutdownKey();
            if (after.finished()) {
                recorder.record(
                    () -> new RecipeFinished(
                        recorder.clock()
                            .tick(),
                        pos,
                        maxProgress));
            } else {
                String reason = shutdown != null ? shutdown : now.checkRecipeResultId();
                recorder.record(
                    () -> new RecipeAborted(
                        recorder.clock()
                            .tick(),
                        pos,
                        progressAtStop,
                        maxProgress,
                        reason == null || reason.isEmpty() ? "unknown" : reason));
            }
            watch.milestone = 0;
        }
    }

    private void diffMaintenance(Watch watch) {
        TestPos pos = watch.pos;
        MaintenanceSnapshot now = adapter.snapshotMaintenance(watch.controller);
        int newlySet = now.newlySetSince(watch.maintenance);
        if (newlySet != 0) {
            for (int bit = 1; bit <= MaintenanceSnapshot.CROWBAR; bit <<= 1) {
                if ((newlySet & bit) != 0) {
                    final String name = MaintenanceSnapshot.nameOf(bit);
                    recorder.record(
                        () -> new MaintenanceIssueAppeared(
                            recorder.clock()
                                .tick(),
                            pos,
                            name));
                }
            }
        }
        watch.maintenance = now;
    }

    private void handleControllerGone(Watch watch) {
        TestPos pos = watch.pos;
        boolean wasFormed = watch.previous.recipe()
            .formed();
        recorder.record(
            () -> new MachineExploded(
                recorder.clock()
                    .tick(),
                pos,
                ExplodedCause.UNKNOWN));
        if (wasFormed) {
            recorder.record(
                () -> new MachineDeformed(
                    recorder.clock()
                        .tick(),
                    pos,
                    DeformedCause.POST_EXPLOSION));
        }
    }

    private IMetaTileEntity mteAt(TestPos pos) {
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (!(te instanceof IGregTechTileEntity igte) || te.isInvalid()) return null;
        return igte.getMetaTileEntity();
    }
}
