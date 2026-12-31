package com.gtnewhorizons.horizonqa.api.gt;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.internal.ConstructionGuard;
import com.gtnewhorizons.horizonqa.internal.GTFixtureOwner;
import com.gtnewhorizons.horizonqa.internal.OverlappingPieceRetry;
import com.gtnewhorizons.horizonqa.internal.TestCell;
import com.gtnewhorizons.horizonqa.structure.StructureAnnotations;
import com.gtnewhorizons.horizonqa.structure.StructureExporter;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.common.misc.GTStructureChannels;

/**
 * Authors a saved fixture using a GT controller's own StructureLib survival construction and formation checks.
 * Configure one builder per empty test, then call {@link #export(String)}. The builder finishes the test.
 */
public final class GTStructureBuilder {

    /** Built-in empty 9 × 16 × 9 template with its controller at (4, 2, 4). */
    public static final String AREA = "horizonqa:construction_area";

    /** Dimensions and read-only labels relative to the cropped export's minimum corner. */
    @Desugar
    public record Layout(int sizeX, int sizeY, int sizeZ, Map<String, TestPos> labels) {

        public Layout {
            labels = Collections.unmodifiableMap(new LinkedHashMap<>(labels));
        }
    }

    private final GTNHGameTestHelper gt;
    private final GameTestHelper helper;
    private final TestCell cell;
    private final int controllerId;
    private final Map<Integer, String> components = new LinkedHashMap<>();
    private final Map<String, Integer> channels = new LinkedHashMap<>();
    private final Map<String, String> renames = new LinkedHashMap<>();
    private boolean started;

    GTStructureBuilder(GTNHGameTestHelper gt, TestCell cell, int controllerId) {
        this.gt = gt;
        this.helper = gt.base();
        this.cell = cell;
        this.controllerId = controllerId;
        components.put(MetaTileEntityIDs.ENERGY_HATCH_EV.ID, "energy_hatch");
        components.put(MetaTileEntityIDs.MAINTENANCE_HATCH.ID, "maintenance");
        components.put(MetaTileEntityIDs.INPUT_BUS_EV.ID, "input_bus");
        components.put(MetaTileEntityIDs.OUTPUT_BUS_EV.ID, "output_bus");
        components.put(MetaTileEntityIDs.INPUT_HATCH_EV.ID, "input_hatch");
        components.put(MetaTileEntityIDs.OUTPUT_HATCH_EV.ID, "output_hatch");
        components.put(MetaTileEntityIDs.MUFFLER_HATCH_EV.ID, "muffler");
        channels.put(GTStructureChannels.HATCH.get(), 1);
    }

    /** Sets a GT trigger channel, for example {@code STRUCTURE_HEIGHT}. */
    public GTStructureBuilder channel(GTStructureChannels channel, int value) {
        return channel(channel.get(), value);
    }

    /** Sets a StructureLib trigger channel by its lowercase name. The controller interprets the value. */
    public GTStructureBuilder channel(String channel, int value) {
        checkMutable();
        if (channel == null || channel.trim()
            .isEmpty() || value < 1) {
            throw new IllegalArgumentException("Expected a channel name and a positive value");
        }
        // StructureLib silently ignores other names outside its debug mode.
        if (!channel.equals(channel.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Channel names are lowercase: " + channel);
        }
        channels.put(channel, value);
        return this;
    }

    /**
     * Replaces the default EV components and maintenance hatch. Provide GT machine IDs and label stems
     * in preference order. Predicate requests receive the first match, exact stacks are always supplied.
     */
    public GTStructureBuilder components(Map<Integer, String> choices) {
        checkMutable();
        choices.forEach((id, role) -> {
            requireRegistered(id);
            requireLabel(role);
        });
        components.clear();
        components.putAll(choices);
        return this;
    }

    /** Renames a generated part label. Missing sources and duplicate final labels fail before export. */
    public GTStructureBuilder rename(String part, String label) {
        checkMutable();
        requireLabel(part);
        requireLabel(label);
        if (renames.putIfAbsent(part, label) != null) {
            throw new IllegalArgumentException("Already renamed " + part);
        }
        return this;
    }

    /**
     * Advances construction at END, exports the formed machine to test artifacts, then succeeds the test.
     * On a stall, HQA can clear a non-tile block where two different structure elements overlap and
     * let the controller retry placement. GT must still pass a fresh formation check.
     */
    public void export(String name) {
        export(name, layout -> {});
    }

    /**
     * As {@link #export(String)}, running assertions on the cropped layout before writing either file.
     * The test timeout bounds construction. Use a simple file stem without a directory.
     */
    public void export(String name, Consumer<Layout> verify) {
        checkMutable();
        Objects.requireNonNull(verify, "verify");
        if (name == null || !name.matches("[a-zA-Z0-9][a-zA-Z0-9._-]*")) {
            throw new IllegalArgumentException("Expected a simple artifact name: " + name);
        }
        requireRegistered(controllerId);
        started = true;
        TestPos controller = helper.pos("controller");
        WorldServer world = helper.getWorld();
        GTStructureCapture.requireEmpty(world, cell);
        FakePlayer player = helper.spawnFakePlayer(GTFixtureOwner.NAME);
        ItemStack stack = new ItemStack(GregTechAPI.sBlockMachines, 1, controllerId);
        ConstructionGuard guard = new ConstructionGuard(world, cell);
        ISurvivalConstructable builder = guard.run(() -> placeController(controller, stack, player));
        channels.forEach((channel, value) -> ChannelDataAccessor.setChannelData(stack, channel, value));
        ISurvivalBuildEnvironment env = ISurvivalBuildEnvironment.create(new Components(), player);
        // GT may stop after one hatch to recompute which components it still needs.
        helper.onEachTick("construct " + name, () -> {
            int placed = guard.run(
                () -> OverlappingPieceRetry
                    .build(helper, env, source -> builder.survivalConstruct(stack, 128, source)));
            if (placed > 0) return;
            if (placed == -2) helper.fail(controllerId + " does not support this construction environment");
            if (placed != -1) helper.fail(controllerId + " stalled during construction with result " + placed);
            helper.assertTrue(
                guard.run(
                    () -> gt.multiblock(controller)
                        .forceStructureCheck()),
                "Controller " + controllerId + " failed its structure check after construction");
            GTStructureCapture capture = new GTStructureCapture(
                world,
                cell,
                helper.absolute(controller),
                components,
                renames);
            verify.accept(capture.layout());
            write(name, capture);
            helper.succeed();
        });
    }

    private ISurvivalConstructable placeController(TestPos controller, ItemStack stack, FakePlayer player) {
        TestPos pos = helper.absolute(controller);
        ItemBlock item = (ItemBlock) stack.getItem();
        helper.assertTrue(
            item.placeBlockAt(
                stack,
                player,
                helper.getWorld(),
                pos.x(),
                pos.y(),
                pos.z(),
                ForgeDirection.NORTH.ordinal(),
                0.5F,
                0.5F,
                0.5F,
                0),
            "Cannot place controller " + controllerId);
        IGregTechTileEntity tile = gt.gtTile(controller);
        tile.setFrontFacing(ForgeDirection.NORTH);
        if (!(tile.getMetaTileEntity() instanceof ISurvivalConstructable builder)) {
            throw new IllegalArgumentException(controllerId + " does not implement survival construction");
        }
        return builder;
    }

    private void write(String name, GTStructureCapture capture) {
        File layout = helper.artifact(name + ".json");
        try {
            StructureExporter.ExportResult result = capture.export(helper.getWorld(), layout.getParentFile(), name);
            helper.assertTrue(result.structureDataWritten(), "Missing GT tile data");
            helper.artifact(name + result.structureDataExtension());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot export " + name, e);
        }
    }

    private void checkMutable() {
        if (started) throw new IllegalStateException("Construction has already started");
    }

    private static void requireRegistered(int id) {
        if (id < 0 || id >= GregTechAPI.METATILEENTITIES.length || GregTechAPI.METATILEENTITIES[id] == null) {
            throw new IllegalArgumentException("Unknown GT machine ID " + id);
        }
    }

    private static void requireLabel(String label) {
        if (!StructureAnnotations.isValidLabelName(label) || "controller".equals(label)) {
            throw new IllegalArgumentException("Invalid or reserved component label: " + label);
        }
    }

    // Ordinary blocks are supplied by exact stack. For open-ended requests GT chooses from our component list.
    private final class Components implements IItemSource {

        @Override
        public Map<ItemStack, Integer> take(Predicate<ItemStack> filter, boolean simulate, int count) {
            for (int id : components.keySet()) {
                ItemStack stack = new ItemStack(GregTechAPI.sBlockMachines, 1, id);
                if (filter.test(stack)) return Collections.singletonMap(stack, count);
            }
            return Collections.emptyMap();
        }

        @Override
        public boolean takeOne(ItemStack stack, boolean simulate) {
            return true;
        }

        @Override
        public boolean takeAll(ItemStack stack, boolean simulate) {
            return true;
        }
    }
}
