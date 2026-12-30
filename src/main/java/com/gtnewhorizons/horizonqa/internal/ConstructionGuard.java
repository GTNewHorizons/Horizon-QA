package com.gtnewhorizons.horizonqa.internal;

import java.util.function.Supplier;

import net.minecraft.world.World;

import com.gtnewhorizons.horizonqa.api.GameTestAssertException;

/** Limits synchronous world edits during one call into a survival builder. Never spans ticks or test cleanup. */
public final class ConstructionGuard {

    private static final ThreadLocal<ConstructionGuard> ACTIVE = new ThreadLocal<>();

    private final World world;
    private final TestCell cell;

    public ConstructionGuard(World world, TestCell cell) {
        this.world = world;
        this.cell = cell;
    }

    public <T> T run(Supplier<T> action) {
        if (ACTIVE.get() != null) throw new IllegalStateException("Nested structure construction");
        ACTIVE.set(this);
        try {
            return action.get();
        } finally {
            ACTIVE.remove();
        }
    }

    public static void checkWrite(World world, int x, int y, int z) {
        ConstructionGuard guard = ACTIVE.get();
        if (guard == null) return;
        TestCell cell = guard.cell;
        if (world != guard.world || x < cell.minX()
            || x > cell.maxX()
            || y < cell.minY()
            || y > cell.maxY()
            || z < cell.minZ()
            || z > cell.maxZ()) {
            throw new GameTestAssertException(
                "Blocked construction outside the reserved cell at (" + x
                    + ", "
                    + y
                    + ", "
                    + z
                    + "). Use a larger empty template or move its controller label. "
                    + cell,
                cell.originX(),
                cell.originY(),
                cell.originZ());
        }
    }
}
