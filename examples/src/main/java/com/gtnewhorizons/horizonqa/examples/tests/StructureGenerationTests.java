package com.gtnewhorizons.horizonqa.examples.tests;

import java.util.Map;

import com.google.common.collect.ImmutableMap;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.gt.GTStructureBuilder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;

import gregtech.api.enums.Materials;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.enums.TierEU;
import gregtech.common.misc.GTStructureChannels;

/** Authoring writes to run artifacts. The recipe uses a separately reviewed, saved export. */
@GameTestHolder(ExamplesMod.MODID)
public final class StructureGenerationTests {

    private static final int RECIPE_TIMEOUT = 1500;

    private StructureGenerationTests() {}

    @GameTest(template = GTStructureBuilder.AREA)
    public static void generateOilCracker(GameTestHelper helper) {
        helper.gtnh()
            .construct(MetaTileEntityIDs.OIL_CRACKER_CONTROLLER)
            .rename("input_hatch_1", "feedstock")
            .rename("input_hatch_2", "catalyst")
            .export("oil_cracker", layout -> {
                helper.assertEquals(
                    TestPos.at(4, 1, 0),
                    layout.labels()
                        .get("feedstock"),
                    "Side input");
                helper.assertEquals(
                    TestPos.at(2, 2, 1),
                    layout.labels()
                        .get("catalyst"),
                    "Middle input");
            });
    }

    @GameTest(template = "generated/oil_cracker", timeoutTicks = RECIPE_TIMEOUT)
    public static void crackHeavyFuel(GameTestHelper helper) {
        var gt = helper.gtnh();
        var cracker = gt.multiblock(helper.pos("controller"));
        cracker.assertFormed();
        cracker.fixMaintenance();
        gt.supplyEU(helper.pos("energy_hatch"), TierEU.RECIPE_EV, 1, RECIPE_TIMEOUT);
        gt.insertProgrammedCircuit(helper.pos("input_bus"), 1);
        gt.fillHatch(helper.pos("feedstock"), Materials.HeavyFuel.getFluid(1000));
        gt.fillHatch(helper.pos("catalyst"), Materials.Hydrogen.getGas(1600));
        cracker.runRecipe(RECIPE_TIMEOUT);
        gt.assertFluidInHatch(helper.pos("output_hatch"), "lightlyhydrocracked.heavyfuel", 1000);
        helper.succeed();
    }

    @GameTest(template = "long_construction_area", timeoutTicks = 200)
    public static void generateAssemblyLine(GameTestHelper helper) {
        helper.gtnh()
            .construct(MetaTileEntityIDs.ASSEMBLING_LINE_CONTROLLER)
            .channel(GTStructureChannels.STRUCTURE_LENGTH, 16)
            .components(
                ImmutableMap.<Integer, String>builder()
                    .put(MetaTileEntityIDs.ENERGY_HATCH_LuV.ID, "energy_hatch")
                    .put(MetaTileEntityIDs.MAINTENANCE_HATCH.ID, "maintenance")
                    .put(MetaTileEntityIDs.INPUT_BUS_EV.ID, "input_bus")
                    .put(MetaTileEntityIDs.OUTPUT_BUS_EV.ID, "output_bus")
                    .put(MetaTileEntityIDs.INPUT_HATCH_EV.ID, "input_hatch")
                    .put(MetaTileEntityIDs.DATA_ACCESS_HATCH.ID, "data_access")
                    .build())
            .export("assembly_line", layout -> {
                Map<String, TestPos> labels = layout.labels();
                helper.assertEquals(16, layout.sizeX(), "Assembly Line length");
                helper.assertNotNull(labels.get("data_access"), "Expected a data access hatch");
                helper.assertNotNull(labels.get("output_bus"), "Expected a terminal output bus");
                helper.assertEquals(
                    0,
                    labels.get("output_bus")
                        .x(),
                    "Output on the final slice");
                for (int slice = 1; slice <= 16; slice++) {
                    TestPos bus = labels.get("input_bus_" + slice);
                    helper.assertNotNull(bus, "Missing input bus " + slice);
                    helper.assertEquals(slice - 1, bus.x(), "Input bus slice " + slice);
                }
                for (int i = 1; i <= 4; i++) {
                    helper.assertNotNull(labels.get("input_hatch_" + i), "Missing input hatch " + i);
                }
            });
    }

    @GameTest(template = GTStructureBuilder.AREA)
    public static void generateTower(GameTestHelper helper) {
        int height = 12;
        helper.gtnh()
            .construct(MetaTileEntityIDs.DISTILLATION_TOWER_CONTROLLER)
            .channel(GTStructureChannels.STRUCTURE_HEIGHT, height)
            .export("tower_" + height, layout -> {
                helper.assertEquals(height, layout.sizeY(), "Distillation tower height");
                for (int layer = 1; layer < height; layer++) {
                    String label = "output_hatch_" + layer;
                    helper.assertTrue(
                        layout.labels()
                            .containsKey(label),
                        "Missing " + label);
                    helper.assertEquals(
                        layer,
                        layout.labels()
                            .get(label)
                            .y(),
                        "Layer for " + label);
                }
            });
    }
}
