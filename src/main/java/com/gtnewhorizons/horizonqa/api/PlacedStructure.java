package com.gtnewhorizons.horizonqa.api;

import java.util.Set;

import com.gtnewhorizons.horizonqa.structure.HybridStructureTemplate;
import com.gtnewhorizons.horizonqa.structure.StructureAnnotations;
import com.gtnewhorizons.horizonqa.structure.StructurePlacer;

/** Coordinates of one structure after placement. Labels follow the same rotation as its blocks. */
public final class PlacedStructure {

    private final String name;
    private final TestPos origin;
    private final StructureAnnotations labels;
    private final int sizeX;
    private final int sizeZ;
    private final int rotation;

    /** Describes the coordinate transform at an existing placement; does not mutate the world. */
    public PlacedStructure(String name, TestPos origin, HybridStructureTemplate template, int rotation) {
        this.name = name;
        this.origin = origin;
        this.labels = template == null ? StructureAnnotations.EMPTY : template.getAnnotations();
        this.sizeX = template == null ? 0 : template.getSizeX();
        this.sizeZ = template == null ? 0 : template.getSizeZ();
        this.rotation = rotation;
    }

    /** Returns the available label names in alphabetical order. */
    public Set<String> labelNames() {
        return labels.labels()
            .keySet();
    }

    /** Resolves a label relative to the origin, after rotation. */
    public TestPos pos(String label) {
        TestPos pos = labels.get(label);
        if (pos == null) throw new LabelResolutionException(
            "Unknown label '" + label + "' in " + name + "; available: " + labels.availableLabels());
        return TestPos.at(
            StructurePlacer.rotatedLocalX(pos.x(), pos.z(), sizeX, sizeZ, rotation),
            pos.y(),
            StructurePlacer.rotatedLocalZ(pos.x(), pos.z(), sizeX, sizeZ, rotation));
    }

    /** Resolves a label to its position in the world. */
    public TestPos absolute(String label) {
        TestPos pos = pos(label);
        return absolute(pos.x(), pos.y(), pos.z());
    }

    /** Converts an already rotated local offset into a world position. */
    public TestPos absolute(int x, int y, int z) {
        return TestPos.at(origin.x() + x, origin.y() + y, origin.z() + z);
    }
}
