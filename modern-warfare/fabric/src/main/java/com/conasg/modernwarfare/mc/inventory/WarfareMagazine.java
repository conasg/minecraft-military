package com.conasg.modernwarfare.mc.inventory;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.function.Predicate;

/**
 * Fixed-capacity, one-round-per-slot {@link Container} shared by missile launchers, MLRS racks,
 * and SAM/ABM batteries. Compatible with vanilla hoppers, GUI slots, and Fabric Transfer API.
 */
public final class WarfareMagazine implements Container {

    private final NonNullList<ItemStack> items;
    private final Predicate<ItemStack> accepts;
    private final Runnable onChanged;

    public WarfareMagazine(int capacity, Predicate<ItemStack> accepts, Runnable onChanged) {
        this.items = NonNullList.withSize(capacity, ItemStack.EMPTY);
        this.accepts = accepts;
        this.onChanged = onChanged;
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    public int getSlots() {
        return items.size();
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    public ItemStack getStackInSlot(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (!stack.isEmpty() && stack.getCount() > 1) {
            stack = stack.copyWithCount(1);
        }
        items.set(slot, stack);
        setChanged();
    }

    public void setStackInSlot(int slot, ItemStack stack) {
        setItem(slot, stack);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return accepts.test(stack) && items.get(slot).isEmpty();
    }

    public boolean isItemValid(int slot, ItemStack stack) {
        return accepts.test(stack);
    }

    /** Insert one item into the specified slot; returns remainder (EMPTY on full insert). */
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !accepts.test(stack) || !items.get(slot).isEmpty()) {
            return stack;
        }
        if (!simulate) {
            items.set(slot, stack.copyWithCount(1));
            setChanged();
        }
        if (stack.getCount() <= 1) {
            return ItemStack.EMPTY;
        }
        return stack.copyWithCount(stack.getCount() - 1);
    }

    /** Extract up to {@code amount} from {@code slot}. */
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (amount <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack existing = items.get(slot);
        if (existing.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int toExtract = Math.min(amount, existing.getCount());
        if (simulate) {
            return existing.copyWithCount(toExtract);
        }
        return removeItem(slot, toExtract);
    }

    @Override
    public void setChanged() {
        onChanged.run();
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    public int loadedCount() {
        int loaded = 0;
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                loaded++;
            }
        }
        return loaded;
    }

    /** Consume one round from the first occupied slot. */
    public boolean consumeOne() {
        for (int slot = 0; slot < items.size(); slot++) {
            if (!items.get(slot).isEmpty()) {
                items.set(slot, ItemStack.EMPTY);
                setChanged();
                return true;
            }
        }
        return false;
    }

    public void dropContents(Level level, BlockPos pos) {
        for (int slot = 0; slot < items.size(); slot++) {
            ItemStack stack = items.get(slot);
            if (!stack.isEmpty()) {
                Block.popResource(level, pos, stack);
                items.set(slot, ItemStack.EMPTY);
            }
        }
    }

    public void save(ValueOutput output) {
        ContainerHelper.saveAllItems(output, items);
    }

    public void load(ValueInput input) {
        items.clear();
        ContainerHelper.loadAllItems(input, items);
    }
}
