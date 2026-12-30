package com.gtnewhorizons.horizonqa.internal;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizons.horizonqa.api.TestPos;

@Desugar
public record TestCell(String testId, int originX, int originY, int originZ, int minX, int minY, int minZ, int maxX,
    int maxY, int maxZ) {

    /** Cell reserved for a test whose template occupies the given size after rotation, zero without a template. */
    static TestCell reserve(String testId, TestPos origin, int sizeX, int sizeY, int sizeZ) {
        return new TestCell(
            testId,
            origin.x(),
            origin.y(),
            origin.z(),
            origin.x(),
            origin.y(),
            origin.z(),
            origin.x() + Math.max(sizeX, GameTestGridLayout.DEFAULT_CELL_SIZE) - 1,
            origin.y() + Math.max(sizeY, GameTestGridLayout.DEFAULT_CELL_SIZE) - 1,
            origin.z() + Math.max(sizeZ, GameTestGridLayout.DEFAULT_CELL_SIZE) - 1);
    }
}
