package com.gtnewhorizons.horizonqa.api;

import static org.junit.Assert.*;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;
import org.junit.function.ThrowingRunnable;

public class InventoryHelperTest {

    @Test
    public void nullArgumentsAreRejectedByName() {
        SidedInventory inventory = new SidedInventory();
        ItemStack stack = new ItemStack(new Item());
        String noInventory = "inventory must not be null";
        String noStack = "stack must not be null";
        String noTemplate = "template must not be null";

        assertIllegalArgument(noInventory, () -> InventoryHelper.insert(null, stack));
        assertIllegalArgument(noStack, () -> InventoryHelper.insert(inventory, null));
        assertIllegalArgument(noInventory, () -> InventoryHelper.extract(null, stack, 1));
        assertIllegalArgument(noTemplate, () -> InventoryHelper.extract(inventory, null, 1));
        assertIllegalArgument(noInventory, () -> InventoryHelper.contains(null, stack));
        assertIllegalArgument(noStack, () -> InventoryHelper.contains(inventory, null));
        assertIllegalArgument(noInventory, () -> InventoryHelper.count(null, stack));
        assertIllegalArgument(noTemplate, () -> InventoryHelper.count(inventory, null));
        assertIllegalArgument(noInventory, () -> InventoryHelper.isEmpty(null));
        assertIllegalArgument(noInventory, () -> InventoryHelper.getSlot(null, 0));
        assertIllegalArgument(noInventory, () -> InventoryHelper.setSlot(null, 0, stack));
        assertIllegalArgument(noStack, () -> InventoryHelper.setSlot(inventory, 0, null));
        assertIllegalArgument(noInventory, () -> InventoryHelper.clearSlot(null, 0));
    }

    @Test
    public void getSlotRejectsSlotOutsideInventory() {
        SidedInventory inventory = new SidedInventory();
        IndexOutOfBoundsException exception = assertThrows(
            IndexOutOfBoundsException.class,
            () -> InventoryHelper.getSlot(inventory, 0));
        assertEquals("slot must be in range [0, 0), got 0", exception.getMessage());
    }

    @Test
    public void countSumsMatchingStacksAcrossEverySlot() {
        Item expectedItem = new Item();
        Item otherItem = new Item();
        SidedInventory inventory = new SidedInventory(
            stack(expectedItem, 3, 2, "expected"),
            stack(otherItem, 11, 2, "expected"),
            stack(expectedItem, 5, 3, "expected"),
            stack(expectedItem, 7, 2, "expected"),
            stack(expectedItem, 13, 2, "other"));

        assertEquals(10L, InventoryHelper.count(inventory, stack(expectedItem, 64, 2, "expected")));
        assertEquals(0L, InventoryHelper.count(inventory, new ItemStack(new Item())));
    }

    @Test
    public void directSlotMutationCopiesStackAndMarksInventoryDirty() {
        SidedInventory inventory = new SidedInventory((ItemStack) null);
        ItemStack supplied = new ItemStack(new Item(), 3);

        InventoryHelper.setSlot(inventory, 0, supplied);

        assertEquals(3, inventory.getStackInSlot(0).stackSize);
        assertNotSame(supplied, inventory.getStackInSlot(0));
        assertEquals(1, inventory.dirtyCount);

        InventoryHelper.clearSlot(inventory, 0);

        assertNull(inventory.getStackInSlot(0));
        assertEquals(2, inventory.dirtyCount);
    }

    @Test
    public void extractRespectsSidedInventoryRules() {
        Item item = new Item();
        SidedInventory inventory = new SidedInventory(new ItemStack(item, 3), new ItemStack(item, 4));

        int extracted = InventoryHelper.extract(inventory, new ItemStack(item), 5);

        assertEquals(4, extracted);
        assertEquals(3, inventory.getStackInSlot(0).stackSize);
        assertNull(inventory.getStackInSlot(1));
    }

    private static void assertIllegalArgument(String message, ThrowingRunnable action) {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, action);
        assertEquals(message, exception.getMessage());
    }

    private static ItemStack stack(Item item, int size, int damage, String marker) {
        ItemStack stack = new ItemStack(item, size, damage);
        NBTTagCompound nbt = new NBTTagCompound();
        nbt.setString("marker", marker);
        stack.setTagCompound(nbt);
        return stack;
    }

    private static final class SidedInventory implements ISidedInventory {

        private final ItemStack[] stacks;
        private int dirtyCount;

        private SidedInventory(ItemStack... stacks) {
            this.stacks = stacks;
        }

        @Override
        public int[] getAccessibleSlotsFromSide(int side) {
            return side == 0 ? new int[] { 0, 1 } : new int[0];
        }

        @Override
        public boolean canInsertItem(int slot, ItemStack stack, int side) {
            return false;
        }

        @Override
        public boolean canExtractItem(int slot, ItemStack stack, int side) {
            return slot == 1;
        }

        @Override
        public int getSizeInventory() {
            return stacks.length;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return stacks[slot];
        }

        @Override
        public ItemStack decrStackSize(int slot, int amount) {
            ItemStack stack = stacks[slot];
            if (stack == null) return null;
            int removed = Math.min(amount, stack.stackSize);
            ItemStack result = stack.copy();
            result.stackSize = removed;
            stack.stackSize -= removed;
            if (stack.stackSize == 0) stacks[slot] = null;
            return result;
        }

        @Override
        public ItemStack getStackInSlotOnClosing(int slot) {
            return stacks[slot];
        }

        @Override
        public void setInventorySlotContents(int slot, ItemStack stack) {
            stacks[slot] = stack;
        }

        @Override
        public String getInventoryName() {
            return "sided";
        }

        @Override
        public boolean hasCustomInventoryName() {
            return false;
        }

        @Override
        public int getInventoryStackLimit() {
            return 64;
        }

        @Override
        public void markDirty() {
            dirtyCount++;
        }

        @Override
        public boolean isUseableByPlayer(EntityPlayer player) {
            return false;
        }

        @Override
        public void openInventory() {}

        @Override
        public void closeInventory() {}

        @Override
        public boolean isItemValidForSlot(int slot, ItemStack stack) {
            return false;
        }
    }
}
