package com.gtnewhorizons.horizonqa.api.gt;

import java.util.Collections;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizons.horizonqa.api.FailureDiagnostic;
import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.event.CleanroomEfficiencyChanged;
import com.gtnewhorizons.horizonqa.api.event.EUSupplyJobRegistered;
import com.gtnewhorizons.horizonqa.api.event.MachineExploded;
import com.gtnewhorizons.horizonqa.api.event.PollutionEmitted;
import com.gtnewhorizons.horizonqa.api.event.state.ExplodedCause;
import com.gtnewhorizons.horizonqa.api.gt.adapter.GT5UnofficialAdapter;
import com.gtnewhorizons.horizonqa.api.gt.adapter.GTAdapter;
import com.gtnewhorizons.horizonqa.internal.TestCell;
import com.gtnewhorizons.horizonqa.internal.TestEventRecorder;

import cpw.mods.fml.common.Loader;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.interfaces.IConfigurationCircuitSupport;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeBuilder;

/**
 * GT-specific test helper returned by {@link GameTestHelper#gtnh()}.
 *
 * <p>
 * Use test-local positions from {@link GameTestHelper#pos(String)} for machines, hatches and buses.
 * The watch list passed to {@link #fastForwardTicks(int, java.util.List)} requires world coordinates
 * from {@link GameTestHelper#absolute(String)}.
 *
 * <p>
 * Time-warp ticks GregTech tiles synchronously without advancing global server time.
 * {@link #runUntilMachineIdle(TestPos, int)} can return immediately for an idle machine.
 * Use {@link Multiblock#runRecipe(int)} to require processing to start and finish, then check the output.
 */
public class GTNHGameTestHelper {

    private final GameTestHelper base;
    private final WorldServer world;
    private final TestCell cell;
    private final int originX;
    private final int originY;
    private final int originZ;
    private final TestEventRecorder recorder;
    private final VirtualEUDynamo dynamo;
    private final long pollutionBefore;

    /** Inclusive end of the fast-forward region, which starts at the origin. */
    private TestPos warpEnd;

    public GTNHGameTestHelper(GameTestHelper base, WorldServer world, TestCell cell) {
        this.base = base;
        this.world = world;
        this.cell = cell;
        this.originX = cell.originX();
        this.originY = cell.originY();
        this.originZ = cell.originZ();
        this.warpEnd = TestPos.at(cell.maxX(), cell.maxY(), cell.maxZ());
        this.recorder = (TestEventRecorder) base.getRecorder();
        this.dynamo = new VirtualEUDynamo(recorder);
        this.pollutionBefore = getPollutionAtOrigin();
    }

    TestEventRecorder recorder() {
        return recorder;
    }

    GameTestHelper base() {
        return base;
    }

    /**
     * Configures a north-facing survival build for fixture export in an empty test cell.
     * Use {@link GTStructureBuilder#AREA} or an empty template with a {@code controller} label.
     */
    public GTStructureBuilder construct(MetaTileEntityIDs controller) {
        return construct(controller.ID);
    }

    /** As {@link #construct(MetaTileEntityIDs)}, accepting a registered GT machine ID from an addon. */
    public GTStructureBuilder construct(int controllerId) {
        return new GTStructureBuilder(this, cell, controllerId);
    }

    /** Adapter used to read GT-internal state through one quarantined seam. */
    public GTAdapter adapter() {
        return gtAdapter();
    }

    /**
     * Low-level escape hatch: the GregTech tile entity at {@code relPos}.
     *
     * <p>
     * Prefer role-based helpers such as {@link #multiblock(TestPos)}, {@link Multiblock#inputBus(int)}, and
     * {@link Multiblock#energyHatch(int)} when they cover the case under test.
     */
    public IGregTechTileEntity gtTile(TestPos relPos) {
        return requireGTTE(relPos);
    }

    /**
     * Low-level escape hatch: the meta tile entity at {@code relPos}.
     *
     * <p>
     * Prefer role-based helpers when possible. This is useful for exotic hatch paths or direct fixture setup that the
     * facade does not model yet.
     */
    public IMetaTileEntity metaTileEntity(TestPos relPos) {
        return requireMetaTileEntity(relPos);
    }

    /**
     * Low-level escape hatch: the multiblock controller meta tile entity at {@code relPos}.
     *
     * <p>
     * Prefer {@link #multiblock(TestPos)} for normal tests.
     */
    public MTEMultiBlockBase multiBlockController(TestPos relPos) {
        return requireMultiBlock(relPos);
    }

    public static void rotateStructureTileNbt(NBTTagCompound nbt, int rotation) {
        if (Loader.isModLoaded("gregtech_nh")) {
            gtAdapter().rotateStructureTileNbt(nbt, rotation);
        }
    }

    private static GTAdapter gtAdapter() {
        return AdapterHolder.INSTANCE;
    }

    private static final class AdapterHolder {

        private static final GTAdapter INSTANCE = new GT5UnofficialAdapter();
    }

    /**
     * Replace the fast-forward region with {@code blocks} blocks along each positive axis from the test origin.
     *
     * <p>
     * The default region is the test's own cell, which always contains the whole template. Tests in a batch run side
     * by side, so a larger region also advances the machines of neighboring tests.
     */
    public GTNHGameTestHelper withWarpRange(int blocks) {
        if (blocks < 0) throw new IllegalArgumentException("Warp range must not be negative");
        this.warpEnd = TestPos.at(originX + blocks, originY + blocks, originZ + blocks);
        return this;
    }

    int warp(int ticks, TimeWarpHandler.StopCondition stopCondition, List<TestPos> watchedAbs) {
        return TimeWarpHandler.fastForward(
            world,
            originX,
            originY,
            originZ,
            warpEnd.x(),
            warpEnd.y(),
            warpEnd.z(),
            ticks,
            dynamo,
            stopCondition,
            recorder,
            gtAdapter(),
            watchedAbs);
    }

    /**
     * Assert that the multiblock controller at {@code relPos} reports a fully formed structure
     * ({@code mMachine == true}). If the flag is {@code false}, {@link MTEMultiBlockBase#checkStructure}
     * is called with {@code forceReset=true} before failing, to handle cases where the
     * structure placer did not trigger a block-update chain.
     *
     * @see Multiblock#assertFormed()
     */
    public void assertMachineFormed(TestPos relPos) {
        multiblock(relPos).assertFormed();
    }

    /**
     * Fix all maintenance issues on the multiblock at {@code relPos} by calling
     * {@link MTEMultiBlockBase#fixAllIssues()}. Equivalent to using every maintenance
     * tool on the machine, setting all six flags to {@code true}.
     *
     * @see Multiblock#fixMaintenance()
     */
    public void fixAllMaintenanceIssues(TestPos relPos) {
        multiblock(relPos).fixMaintenance();
    }

    /**
     * Assert that the multiblock at {@code relPos} currently has <em>all</em> of the given
     * maintenance issues active (i.e. the corresponding tool flag is {@code false}).
     */
    public void assertMachineHasIssues(TestPos relPos, MaintenanceType... expected) {
        MTEMultiBlockBase multi = requireMultiBlock(relPos);
        for (MaintenanceType type : expected) {
            if (type.isOk(multi)) {
                throw error("Multiblock at " + relPos + " does not have maintenance issue: " + type.name(), relPos);
            }
        }
    }

    /**
     * Force-tick every GT tile entity in the test region for the given number of simulated ticks
     * without advancing global server time. EU supply jobs (from {@link #supplyEU}) are processed
     * once per simulated tick before the GT TE pass.
     */
    public void fastForwardTicks(int ticks) {
        fastForwardTicks(ticks, Collections.emptyList());
    }

    /**
     * Same as {@link #fastForwardTicks(int)} but registers {@code watchedControllersAbs} (world-absolute positions)
     * with the warp differ so per-tick recipe / formation / maintenance / explosion transitions are emitted as
     * {@link com.gtnewhorizons.horizonqa.api.event.TestEvent}s into the per-test recorder. Each distinct position
     * is watched once, in the order of its first appearance.
     *
     * @throws IllegalArgumentException if a watched position holds no multiblock controller at warp start, even
     *                                  with event recording disabled
     */
    public void fastForwardTicks(int ticks, List<TestPos> watchedControllersAbs) {
        warp(ticks, null, watchedControllersAbs);
    }

    /**
     * Fast-forward the test region until the machine at {@code relPos} reports {@code isActive()
     * == false}, or until {@code timeoutTicks} simulated ticks have elapsed. Throws
     * {@link GameTestAssertException} if the machine is still active at timeout, or if there is no
     * GregTech machine at {@code relPos} before or after the warp.
     * The diagnostic includes elapsed ticks and the controller's last progress and recipe duration,
     * even when event recording is disabled.
     */
    public void runUntilMachineIdle(TestPos relPos, int timeoutTicks) {
        requireMetaTileEntity(relPos);
        TestPos abs = base.absolute(relPos.x(), relPos.y(), relPos.z());
        GTAdapter gt = gtAdapter();
        int simulated = warp(timeoutTicks, () -> {
            TileEntity te = world.getTileEntity(abs.x(), abs.y(), abs.z());
            return !(te instanceof IGregTechTileEntity igte) || !gt.isActive(igte.getMetaTileEntity());
        }, Collections.singletonList(abs));

        IMetaTileEntity controller = requireMetaTileEntity(relPos);
        if (gt.isActive(controller)) {
            int progress = gt.getProgressTime(controller);
            int duration = gt.getMaxProgressTime(controller);
            FailureDiagnostic.MachineTimeout timeout = new FailureDiagnostic.MachineTimeout(
                true,
                simulated,
                progress,
                duration > 0 ? duration : null);
            throw new GameTestAssertException(
                "Machine at " + relPos
                    + " is still active after "
                    + simulated
                    + " simulated ticks (timeout="
                    + timeoutTicks
                    + "), progress="
                    + progress
                    + (duration > 0 ? "/" + duration : "")
                    + " ticks",
                abs,
                new FailureDiagnostic(relPos, timeout, recorder));
        }
    }

    /**
     * Register a virtual EU supply job. Starting from the next call to
     * {@link #fastForwardTicks}/{@link #runUntilMachineIdle}, the energy hatch at {@code relPos}
     * will receive {@code voltage × amperage} EU added to its buffer per simulated tick for
     * {@code durationTicks} ticks.
     *
     * @param relPos        test-local position of the energy hatch
     * @param voltage       EU per packet (e.g. 1920 for EV)
     * @param amperage      amps per tick
     * @param durationTicks number of simulated ticks to sustain the supply
     * @throws GameTestAssertException if there is no GregTech machine at {@code relPos}
     */
    public void supplyEU(TestPos relPos, long voltage, long amperage, int durationTicks) {
        requireMetaTileEntity(relPos);
        TestPos abs = base.absolute(relPos.x(), relPos.y(), relPos.z());
        dynamo.addJob(world, abs.x(), abs.y(), abs.z(), voltage, amperage, durationTicks);
        recorder.record(
            () -> new EUSupplyJobRegistered(
                recorder.clock()
                    .tick(),
                abs,
                voltage,
                amperage,
                durationTicks));
    }

    /**
     * Assert that the GT tile entity at {@code relPos} has at least {@code expectedEU} stored EU.
     */
    public void assertEUStored(TestPos relPos, long expectedEU) {
        IGregTechTileEntity igte = requireGTTE(relPos);
        long stored = gtAdapter().getStoredEU(igte.getMetaTileEntity());
        if (stored < expectedEU) {
            throw error("Expected >= " + expectedEU + " EU stored at " + relPos + " but found " + stored, relPos);
        }
    }

    /**
     * Assert that the block at {@code relPos} is no longer a GT tile entity — i.e. the machine
     * exploded and was replaced by air or debris. A position that never held a machine also passes, so check the
     * machine with {@link #gtTile} before triggering the explosion.
     */
    public void assertMachineExploded(TestPos relPos) {
        TestPos abs = base.absolute(relPos.x(), relPos.y(), relPos.z());
        TileEntity te = world.getTileEntity(abs.x(), abs.y(), abs.z());
        if (te instanceof IGregTechTileEntity) {
            throw error("Machine at " + relPos + " did not explode (GT TE still present)", relPos);
        }
        recorder.record(
            () -> new MachineExploded(
                recorder.clock()
                    .tick(),
                abs,
                ExplodedCause.UNKNOWN));
    }

    /**
     * Fill the fluid hatch at {@code relPos} with {@code amount} mB of the named fluid.
     *
     * <p>
     * For GT tile entities the fill is applied directly on the {@link IMetaTileEntity} to
     * bypass the {@code mTickTimer > 5} guard in {@code BaseMetaTileEntity}, which would return
     * 0 when called before the hatch has been ticked (e.g. during test setup).
     *
     * @param relPos    test-local position of the fluid hatch
     * @param fluidName Forge registry fluid name (e.g. {@code "nitrogen"})
     * @param amount    mB to fill
     */
    public void fillHatch(TestPos relPos, String fluidName, int amount) {
        FluidStack fluid = FluidRegistry.getFluidStack(fluidName, amount);
        if (fluid == null) {
            throw new IllegalArgumentException("Unknown fluid registry name: " + fluidName);
        }
        fillHatch(relPos, fluid);
    }

    /**
     * Fill the fluid hatch at {@code relPos} with the given {@link FluidStack}.
     *
     * <p>
     * For GT tile entities the fill is applied directly on the {@link IMetaTileEntity} to
     * bypass the {@code mTickTimer > 5} guard in {@code BaseMetaTileEntity}.
     */
    public void fillHatch(TestPos relPos, FluidStack fluidStack) {
        if (tileAt(relPos) instanceof IGregTechTileEntity igte) hatch(igte, relPos).fill(fluidStack);
        else base.insertFluid(relPos, fluidStack);
    }

    /**
     * Assert that the fluid hatch at {@code relPos} contains at least {@code amount} mB of the
     * named fluid.
     *
     * <p>
     * For GT tile entities the drain-peek is applied directly on the {@link IMetaTileEntity}
     * to bypass the {@code mTickTimer > 5} guard in {@code BaseMetaTileEntity}.
     */
    public void assertFluidInHatch(TestPos relPos, String fluidName, int amount) {
        FluidStack expected = FluidRegistry.getFluidStack(fluidName, amount);
        if (expected == null) {
            throw new IllegalArgumentException("Unknown fluid registry name: " + fluidName);
        }
        if (tileAt(relPos) instanceof IGregTechTileEntity igte) hatch(igte, relPos).assertContains(expected);
        else base.assertFluidTank(relPos, expected);
    }

    private Hatch hatch(IGregTechTileEntity tile, TestPos relPos) {
        return new Hatch(tile, "hatch at " + relPos, null, recorder);
    }

    private TileEntity tileAt(TestPos relPos) {
        TestPos abs = base.absolute(relPos.x(), relPos.y(), relPos.z());
        return world.getTileEntity(abs.x(), abs.y(), abs.z());
    }

    /**
     * Configure the programmed circuit slot of the input bus at {@code relPos} to {@code config}
     * (1–24). The circuit is written directly into {@link IConfigurationCircuitSupport#getCircuitSlot()}
     * on the {@link IMetaTileEntity}, bypassing normal inventory insertion which explicitly skips
     * that slot ({@code isValidSlot} returns {@code false} for it).
     *
     * @throws IllegalArgumentException if {@code config} is out of range or the item is unavailable
     * @throws GameTestAssertException  if the tile at {@code relPos} is not a GT input bus
     */
    public void insertProgrammedCircuit(TestPos relPos, int config) {
        new Bus(requireGTTE(relPos), "bus at " + relPos, recorder).programmedCircuit(config);
    }

    /**
     * Assert that the output bus / inventory at {@code relPos} contains at least {@code count}
     * items of {@code registryName} at the given metadata value.
     *
     * @param relPos       test-local position of the output bus
     * @param registryName Forge registry name, e.g. {@code "gregtech:gt.metaitem.01"}
     * @param meta         item damage/meta value
     * @param count        minimum stack size to find
     */
    public void assertItemInBus(TestPos relPos, String registryName, int meta, int count) {
        Item item = (Item) Item.itemRegistry.getObject(registryName);
        if (item == null) {
            throw new IllegalArgumentException("Unknown item registry name: " + registryName);
        }
        ItemStack expected = new ItemStack(item, count, meta);
        base.assertInventoryContains(relPos.x(), relPos.y(), relPos.z(), expected);
    }

    public void assertItemInBus(TestPos relPos, ItemStack itemStack) {
        base.assertInventoryContains(relPos.x(), relPos.y(), relPos.z(), itemStack);
    }

    /**
     * Assert that at least {@code expectedPollution} units of pollution were emitted in the
     * origin chunk since this helper was created (i.e. since {@link GameTestHelper#gtnh()} was
     * first called).
     */
    public void assertPollutionEmitted(long expectedPollution) {
        long emitted = getPollutionAtOrigin() - pollutionBefore;
        if (emitted < expectedPollution) {
            throw new GameTestAssertException(
                "Expected >= " + expectedPollution + " pollution emitted but measured " + emitted + " (origin chunk)",
                originX,
                originY,
                originZ);
        }
        recorder.record(
            () -> new PollutionEmitted(
                recorder.clock()
                    .tick(),
                new TestPos(originX, originY, originZ),
                emitted,
                emitted));
    }

    /**
     * Assert that the cleanroom controller at {@code relPos} has an efficiency of at least
     * {@code expectedEfficiency} (0–10000, representing 0–100.00 %).
     */
    public void assertCleanroomStatus(TestPos relPos, int expectedEfficiency) {
        IMetaTileEntity mte = requireMetaTileEntity(relPos);
        int efficiency;
        try {
            efficiency = gtAdapter().getEfficiency(mte);
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw error(
                "TE at " + relPos
                    + " does not expose mEfficiency via GTAdapter — is it really a cleanroom? ("
                    + mte.getClass()
                        .getName()
                    + "): "
                    + e.getMessage(),
                relPos);
        }
        if (efficiency < expectedEfficiency) {
            throw error(
                "Cleanroom at " + relPos + " has efficiency " + efficiency + " but expected >= " + expectedEfficiency,
                relPos);
        }
        final int finalEff = efficiency;
        TestPos absE = base.absolute(relPos.x(), relPos.y(), relPos.z());
        recorder.record(
            () -> new CleanroomEfficiencyChanged(
                recorder.clock()
                    .tick(),
                absE,
                finalEff));
    }

    /**
     * Access the controller at the test-local position {@code relPos}. {@link Multiblock} reads
     * the live controller's hatch lists on each access.
     */
    public Multiblock multiblock(TestPos relPos) {
        TestPos abs = base.absolute(relPos.x(), relPos.y(), relPos.z());
        return new Multiblock(this, world, abs);
    }

    /**
     * Inject a synthetic {@link GTRecipe} into the multiblock's recipemap for the rest of the test.
     * The recipe (and its backend caches) is automatically removed when the test ends.
     *
     * @throws GameTestAssertException if the controller does not expose a RecipeMap
     */
    public void withTestRecipe(Multiblock multi, GTRecipe recipe) {
        RecipeMap<?> map = multi.resolveRecipeMap();
        TestRecipeScope scope = new TestRecipeScope(
            map,
            recipe,
            multi.worldServer(),
            multi.controllerAbsPos(),
            recorder);
        base.afterTest(scope::cleanup);
    }

    /**
     * Builds {@code builder} and injects the result into the multiblock's recipemap for the rest of the test.
     * The recipe is automatically removed when the test ends. Fails the test immediately if the builder
     * produces no recipe.
     *
     * @throws GameTestAssertException if the builder produces no recipe or the controller does not expose a RecipeMap
     */
    public void withTestRecipe(Multiblock multi, GTRecipeBuilder builder) {
        GTRecipe recipe = builder.build()
            .orElseThrow(
                () -> new GameTestAssertException(
                    "Recipe builder produced no recipe — verify itemInputs, itemOutputs, duration and eut are set",
                    multi.controllerAbsPos()));
        withTestRecipe(multi, recipe);
    }

    /** Test-local coordinates from a world-absolute {@link TestPos}. */
    TestPos absoluteToRelative(TestPos abs) {
        return new TestPos(abs.x() - originX, abs.y() - originY, abs.z() - originZ);
    }

    private IGregTechTileEntity requireGTTE(TestPos relPos) {
        TileEntity te = tileAt(relPos);
        if (!(te instanceof IGregTechTileEntity igte)) {
            throw error(
                "Expected an IGregTechTileEntity at " + relPos
                    + " but found: "
                    + (te != null ? te.getClass()
                        .getSimpleName() : "null"),
                relPos);
        }
        return igte;
    }

    private IMetaTileEntity requireMetaTileEntity(TestPos relPos) {
        IGregTechTileEntity igte = requireGTTE(relPos);
        IMetaTileEntity mte = igte.getMetaTileEntity();
        if (mte == null) {
            throw error("GT tile entity at " + relPos + " has no meta tile entity", relPos);
        }
        return mte;
    }

    private MTEMultiBlockBase requireMultiBlock(TestPos relPos) {
        IMetaTileEntity mte = requireMetaTileEntity(relPos);
        if (!(mte instanceof MTEMultiBlockBase multi)) {
            throw error(
                "TE at " + relPos
                    + " is not an MTEMultiBlockBase (found: "
                    + mte.getClass()
                        .getSimpleName()
                    + ")",
                relPos);
        }
        return multi;
    }

    private GameTestAssertException error(String message, TestPos relPos) {
        TestPos abs = base.absolute(relPos.x(), relPos.y(), relPos.z());
        return new GameTestAssertException(message, abs);
    }

    private long getPollutionAtOrigin() {
        return gtAdapter().getPollution(world.getChunkFromBlockCoords(originX, originZ));
    }
}
