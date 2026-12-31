package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.Blueprint;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** The controller's store and buttons. Everything but the energy reaches the screen through the block itself. */
public final class VehicleBayMenu extends AbstractContainerMenu {

    public static final int WIDTH = 294;
    public static final int STORE_X = 110;
    public static final int STORE_Y = 104;
    public static final int INVENTORY_Y = 148;

    /** Buttons, by number. */
    public static final int TURN_LEFT = 0;
    public static final int TURN_RIGHT = 1;
    public static final int BUILD = 2;
    public static final int CANCEL = 3;
    /** Add the number of a blueprint in {@link Blueprint#ALL}. */
    public static final int CHOOSE = 100;

    @Nullable
    private final VehicleBayBlockEntity bay;
    private final DataSlot energy;
    /** Set by the screen while it shows something else where the slots are. */
    private boolean slotsHidden;

    public VehicleBayMenu(int id, Inventory inventory, BlockPos pos) {
        super(ModernWarfareRegistries.VEHICLE_BAY_MENU, id);
        Level level = inventory.player.level();
        bay = level.getBlockEntity(pos) instanceof VehicleBayBlockEntity found ? found : null;
        Container store = bay != null && !level.isClientSide() ? bay.store() : new SimpleContainer(VehicleBayBlockEntity.SLOTS);
        for (int i = 0; i < VehicleBayBlockEntity.SLOTS; i++) {
            addSlot(new Slot(store, i, STORE_X + i % 9 * 18, STORE_Y + i / 9 * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return VehicleBayBlockEntity.isMaterial(stack);
                }

                @Override
                public boolean isActive() {
                    return !slotsHidden;
                }
            });
        }
        for (int i = 0; i < 27; i++) {
            addPlayerSlot(inventory, 9 + i, STORE_X + i % 9 * 18, INVENTORY_Y + i / 9 * 18);
        }
        for (int i = 0; i < 9; i++) {
            addPlayerSlot(inventory, i, STORE_X + i * 18, INVENTORY_Y + 58);
        }
        energy = addDataSlot(new DataSlot() {
            private int seen;

            @Override
            public int get() {
                return bay != null && !level.isClientSide() ? (int) bay.powerStored() : seen;
            }

            @Override
            public void set(int value) {
                seen = value;
            }
        });
    }

    private void addPlayerSlot(Inventory inventory, int index, int x, int y) {
        addSlot(new Slot(inventory, index, x, y) {
            @Override
            public boolean isActive() {
                return !slotsHidden;
            }
        });
    }

    public void hideSlots(boolean hidden) {
        slotsHidden = hidden;
    }

    @Nullable
    public VehicleBayBlockEntity bay() {
        return bay;
    }

    public int energy() {
        return energy.get();
    }

    /** How many of an item are in the store. */
    public int stored(net.minecraft.world.item.Item item) {
        int count = 0;
        for (int i = 0; i < VehicleBayBlockEntity.SLOTS; i++) {
            ItemStack stack = slots.get(i).getItem();
            count += stack.is(item) ? stack.getCount() : 0;
        }
        return count;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (bay == null || player.isSpectator()) {
            return false;
        }
        switch (button) {
            case TURN_LEFT -> bay.turn(-1);
            case TURN_RIGHT -> bay.turn(1);
            case BUILD -> bay.start(player);
            case CANCEL -> bay.cancel();
            default -> {
                if (button < CHOOSE || button >= CHOOSE + Blueprint.ALL.size()) {
                    return false;
                }
                bay.choose(Blueprint.ALL.get(button - CHOOSE));
            }
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack was = stack.copy();
        int store = VehicleBayBlockEntity.SLOTS;
        if (!(index < store ? moveItemStackTo(stack, store, slots.size(), true)
                : moveItemStackTo(stack, 0, store, false))) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return was;
    }

    @Override
    public boolean stillValid(Player player) {
        return bay != null && isInReach(player, bay);
    }

    static boolean isInReach(Player player, VehicleBayBlockEntity bay) {
        return !bay.isRemoved() && player.distanceToSqr(Vec3.atCenterOf(bay.getBlockPos())) <= 64.0;
    }
}
