package com.gtnewhorizons.horizonqa.api.gt;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.world.WorldServer;
import net.minecraft.world.gen.structure.StructureBoundingBox;

import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.internal.TestCell;
import com.gtnewhorizons.horizonqa.structure.StructureExporter;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Crops a dedicated construction cell and labels its GT parts in stable bottom-to-top order. */
final class GTStructureCapture {

    private final StructureBoundingBox bounds;
    private final Map<String, int[]> labels = new LinkedHashMap<>();

    static void requireEmpty(WorldServer world, TestCell cell) {
        for (int y = cell.minY(); y <= cell.maxY(); y++) {
            for (int z = cell.minZ(); z <= cell.maxZ(); z++) {
                for (int x = cell.minX(); x <= cell.maxX(); x++) {
                    if (!world.isAirBlock(x, y, z)) {
                        throw new GameTestAssertException("Construction requires an empty cell", TestPos.at(x, y, z));
                    }
                }
            }
        }
    }

    GTStructureCapture(WorldServer world, TestCell cell, TestPos controller, Map<Integer, String> components,
        Map<String, String> renames) {
        bounds = new StructureBoundingBox(
            controller.x(),
            controller.y(),
            controller.z(),
            controller.x(),
            controller.y(),
            controller.z());
        labels.put("controller", new int[] { controller.x(), controller.y(), controller.z() });
        labelParts(collectParts(world, cell, controller, components), renames);
    }

    private Map<String, List<int[]>> collectParts(WorldServer world, TestCell cell, TestPos controller,
        Map<Integer, String> components) {
        Map<String, List<int[]>> parts = new LinkedHashMap<>();
        for (int y = cell.minY(); y <= cell.maxY(); y++) {
            for (int z = cell.minZ(); z <= cell.maxZ(); z++) {
                for (int x = cell.minX(); x <= cell.maxX(); x++) {
                    if (world.isAirBlock(x, y, z)) continue;
                    bounds.expandTo(new StructureBoundingBox(x, y, z, x, y, z));
                    if (world.getTileEntity(x, y, z) instanceof IGregTechTileEntity part
                        && !controller.equals(TestPos.at(x, y, z))) {
                        int id = part.getMetaTileID();
                        String role = components.getOrDefault(id, "mte_" + id);
                        parts.computeIfAbsent(role, ignored -> new ArrayList<>())
                            .add(new int[] { x, y, z });
                    }
                }
            }
        }
        return parts;
    }

    private void labelParts(Map<String, List<int[]>> parts, Map<String, String> renames) {
        Map<String, String> unused = new LinkedHashMap<>(renames);
        parts.forEach((role, positions) -> {
            for (int i = 0; i < positions.size(); i++) {
                String part = positions.size() == 1 ? role : role + "_" + (i + 1);
                String label = renames.getOrDefault(part, part);
                unused.remove(part);
                if (labels.put(label, positions.get(i)) != null) {
                    throw new IllegalArgumentException("Duplicate component label " + label);
                }
            }
        });
        if (!unused.isEmpty()) throw new IllegalArgumentException("Missing component labels " + unused.keySet());
    }

    GTStructureBuilder.Layout layout() {
        Map<String, TestPos> relative = new LinkedHashMap<>();
        labels.forEach(
            (label, pos) -> relative
                .put(label, TestPos.at(pos[0] - bounds.minX, pos[1] - bounds.minY, pos[2] - bounds.minZ)));
        return new GTStructureBuilder.Layout(bounds.getXSize(), bounds.getYSize(), bounds.getZSize(), relative);
    }

    StructureExporter.ExportResult export(WorldServer world, File directory, String name) throws IOException {
        return StructureExporter.export(
            world,
            bounds.minX,
            bounds.minY,
            bounds.minZ,
            bounds.maxX,
            bounds.maxY,
            bounds.maxZ,
            directory,
            name,
            labels);
    }
}
