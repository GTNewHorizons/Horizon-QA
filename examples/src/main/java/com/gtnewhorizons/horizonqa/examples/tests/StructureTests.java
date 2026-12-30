package com.gtnewhorizons.horizonqa.examples.tests;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.examples.ExamplesMod;
import com.gtnewhorizons.horizonqa.structure.StructureExporter;

/** Examples of labeled placement, template bounds and portable item data in exported structures. */
@GameTestHolder(ExamplesMod.MODID)
public class StructureTests {

    private StructureTests() {}

    /**
     * Checks the block at the position of the {@code stone} label.
     *
     * @param helper test fixture loaded from {@code single_stone}
     */
    @GameTest(template = "single_stone", timeoutTicks = 20)
    public static void singleStonePresent(GameTestHelper helper) {
        helper.assertBlockPresent(Blocks.stone, "stone");
        helper.succeed();
    }

    /**
     * Checks all nine positions in the platform's bottom layer.
     *
     * @param helper test fixture loaded from {@code stone_platform}
     */
    @GameTest(template = "stone_platform", timeoutTicks = 20)
    public static void stonePlatformAllBlocks(GameTestHelper helper) {
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                helper.assertBlockPresent(Blocks.stone, x, 0, z);
            }
        }
        helper.succeed();
    }

    /**
     * Checks that the one-block template places no stone in the layer above it.
     *
     * @param helper test fixture loaded from {@code single_stone}
     */
    @GameTest(template = "single_stone", timeoutTicks = 20)
    public static void aboveTemplateIsAir(GameTestHelper helper) {
        helper.assertBlockAbsent(Blocks.stone, 0, 1, 0);
        helper.succeed();
    }

    /**
     * Exports a chest and verifies that only the exported stack gains a registry name in its NBT.
     *
     * @param helper test fixture that owns the chest and temporary export cleanup
     */
    @GameTest(timeoutTicks = 20)
    public static void exportedItemStacksUsePortableIdentity(GameTestHelper helper) {
        NBTTagCompound normalSerialization = new NBTTagCompound();
        new ItemStack(Items.spawn_egg, 1, 93).writeToNBT(normalSerialization);
        if (normalSerialization.hasKey("HorizonQAItemId") || !normalSerialization.hasKey("id", 99)) {
            helper.fail("Normal ItemStack serialization was changed outside structure export");
            return;
        }

        final File outputDirectory;
        try {
            outputDirectory = Files.createTempDirectory("horizonqa-export-")
                .toFile();
        } catch (IOException e) {
            throw new AssertionError("Could not create temporary export directory", e);
        }
        helper.afterTest(() -> deleteRecursively(outputDirectory));

        helper.setBlock(0, 0, 0, Blocks.chest);
        helper.startSequence()
            .thenIdle(1)
            .thenExecute(() -> {
                helper.insertItem(0, 0, 0, new ItemStack(Items.spawn_egg, 1, 93));
                try {
                    StructureExporter.ExportResult result = StructureExporter.export(
                        helper.getWorld(),
                        helper.getOriginX(),
                        helper.getOriginY(),
                        helper.getOriginZ(),
                        helper.getOriginX(),
                        helper.getOriginY(),
                        helper.getOriginZ(),
                        outputDirectory,
                        "portable_item");
                    NBTTagCompound serializationAfterExport = new NBTTagCompound();
                    new ItemStack(Items.spawn_egg, 1, 93).writeToNBT(serializationAfterExport);
                    if (serializationAfterExport.hasKey("HorizonQAItemId")) {
                        helper.fail("ItemStack export scope leaked after structure capture");
                        return;
                    }
                    if (!".snbt".equals(result.structureDataExtension())) {
                        helper.fail("Expected an SNBT export, got " + result.structureDataExtension());
                        return;
                    }
                    String snbt = new String(
                        Files.readAllBytes(new File(outputDirectory, "portable_item.snbt").toPath()),
                        StandardCharsets.UTF_8);
                    if (!snbt.contains("HorizonQAItemId: \"minecraft:spawn_egg\"")) {
                        helper.fail("Exported ItemStack did not contain its portable registry identity");
                    }
                } catch (IOException e) {
                    throw new AssertionError("Could not export structure", e);
                }
            })
            .thenSucceed();
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (!file.delete() && file.exists()) {
            throw new AssertionError("Could not delete temporary export path " + file);
        }
    }
}
