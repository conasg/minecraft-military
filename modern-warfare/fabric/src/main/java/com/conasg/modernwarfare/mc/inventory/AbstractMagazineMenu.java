package com.conasg.modernwarfare.mc.inventory;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Shared ammunition slots, player inventory layout, and shift-click behavior for weapon menus. */
public abstract class AbstractMagazineMenu extends AbstractContainerMenu {

    protected final ContainerLevelAccess access;
    private final int magazineSlots;

    protected AbstractMagazineMenu(MenuType<?> type, int containerId, Inventory playerInventory,
                                   BlockPos pos, @Nullable Container magazine,
                                   int magazineSlots, int firstMagazineX) {
        super(type, containerId);
        this.access = ContainerLevelAccess.create(playerInventory.player.level(), pos);
        this.magazineSlots = magazineSlots;
        Container resolved = magazine != null ? magazine : new SimpleContainer(magazineSlots);

        for (int slot = 0; slot < magazineSlots; slot++) {
            addSlot(new MagazineSlot(resolved, slot, firstMagazineX + slot * 18, 20));
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(playerInventory, 9 + row * 9 + column,
                        8 + column * 18, 84 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(playerInventory, column, 8 + column * 18, 142));
        }
    }

    @Override
    public final ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack result = stack.copy();
        if (index < magazineSlots) {
            if (!moveItemStackTo(stack, magazineSlots, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, magazineSlots, false)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return result;
    }

    private static final class MagazineSlot extends Slot {
        MagazineSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return container.canPlaceItem(getContainerSlot(), stack);
        }

        @Override
        public int getMaxStackSize() {
            return container.getMaxStackSize();
        }
    }
}
