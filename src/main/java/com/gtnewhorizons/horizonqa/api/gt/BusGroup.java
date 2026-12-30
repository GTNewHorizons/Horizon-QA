package com.gtnewhorizons.horizonqa.api.gt;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.item.ItemStack;

import com.gtnewhorizons.horizonqa.api.GameTestAssertException;
import com.gtnewhorizons.horizonqa.api.TestPos;

/**
 * Collection of {@link Bus} instances from {@link Multiblock#inputs()} or {@link Multiblock#outputs()}.
 */
public final class BusGroup {

    private final List<Bus> buses = new ArrayList<>();
    private final String label;
    private final TestPos controllerPos;

    BusGroup(String label, TestPos controllerPos) {
        this.label = label;
        this.controllerPos = controllerPos;
    }

    void add(Bus bus) {
        buses.add(bus);
    }

    /**
     * Passes when all buses together hold at least {@code stack.stackSize} items matching item, damage, and NBT. Use
     * {@link ItemMatcher#count} to require the amount in one slot.
     *
     * @throws IllegalArgumentException if the stack size is not positive
     */
    public void assertContains(ItemStack stack) {
        Bus.requireAmount(stack);
        long found = buses.stream()
            .mapToLong(bus -> bus.count(stack))
            .sum();
        if (found < stack.stackSize) {
            throw failure("found " + found + " of the expected " + stack);
        }
    }

    /** Passes when some slot in some bus matches {@code matcher}. */
    public void assertContains(ItemMatcher matcher) {
        for (Bus bus : buses) {
            for (int i = 0; i < bus.size(); i++) {
                ItemStack slot = bus.slot(i);
                if (slot != null && matcher.matches(slot)) return;
            }
        }
        throw failure("no slot matches " + matcher);
    }

    private GameTestAssertException failure(String problem) {
        return new GameTestAssertException(
            label + ": "
                + problem
                + "; contents by bus: "
                + buses.stream()
                    .map(Bus::describe)
                    .collect(Collectors.toList()),
            controllerPos.x(),
            controllerPos.y(),
            controllerPos.z());
    }

    /** Passes when no slot in any bus contains {@code stack} (item, damage, and NBT match; stack size ignored). */
    public void assertNotContains(ItemStack stack) {
        assertNotContains(ItemMatcher.of(stack));
    }

    /** Passes when no slot in any bus matches {@code matcher}. */
    public void assertNotContains(ItemMatcher matcher) {
        for (Bus bus : buses) {
            for (int i = 0; i < bus.size(); i++) {
                ItemStack slot = bus.slot(i);
                if (matcher.matches(slot)) {
                    throw new GameTestAssertException(
                        label + " unexpectedly contains " + matcher + " in one of its buses",
                        controllerPos.x(),
                        controllerPos.y(),
                        controllerPos.z());
                }
            }
        }
    }

    public void assertEmpty() {
        for (Bus bus : buses) {
            bus.assertEmpty();
        }
    }
}
