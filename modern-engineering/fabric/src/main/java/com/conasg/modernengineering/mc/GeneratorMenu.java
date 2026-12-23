package com.conasg.modernengineering.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Container menu for the generators. */
public final class GeneratorMenu extends AbstractContainerMenu {

    public static final int DATA_COUNT = 15;
    public static final int BTN_TOGGLE_POWER = 0;

    private final BlockPos pos;
    @Nullable
    private final GeneratorBlockEntity generator;
    private final ContainerData data;

    public GeneratorMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(ModernEngineeringRegistries.GENERATOR_MENU, containerId);
        this.pos = pos.immutable();
        Level level = playerInventory.player.level();
        this.generator = level.getBlockEntity(pos) instanceof GeneratorBlockEntity be ? be : null;
        Container fuelInv = generator != null ? generator.fuelContainer() : new SimpleContainer(1);

        if (generator != null && !level.isClientSide()) {
            this.data = new LiveGeneratorData(generator);
        } else {
            this.data = new SimpleContainerData(DATA_COUNT);
        }
        addDataSlots(this.data);

        addSlot(new Slot(fuelInv, 0, 56, 44) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return generator == null || generator.isFuel(stack);
            }
        });

        int invLeft = 18;
        int invTop = 104;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, invLeft + col * 18, invTop + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, invLeft + col * 18, invTop + 58));
        }
    }

    public int energyStored() {
        return unpack32(data.get(0), data.get(1));
    }

    public int energyCapacity() {
        return Math.max(1, unpack32(data.get(2), data.get(3)));
    }

    public int burnTicksLeft() {
        return unpack32(data.get(4), data.get(5));
    }

    public int burnTicksTotal() {
        return unpack32(data.get(6), data.get(7));
    }

    public int connectedConsumers() {
        return Math.max(0, data.get(8));
    }

    public int drawFePerTick() {
        return Math.max(0, data.get(9));
    }

    public boolean isEmpDisabled() {
        return data.get(10) != 0;
    }

    public BlockPos blockPos() {
        return pos;
    }

    public boolean isEnabled() {
        return data.get(11) != 0;
    }

    /** Optimistic client-side mirror while the server packet processes. */
    public void setClientEnabled(boolean enabled) {
        data.set(11, enabled ? 1 : 0);
    }

    public boolean isBurning() {
        return !isEmpDisabled() && isEnabled() && data.get(12) != 0;
    }

    /** What it makes while it runs, per tick. */
    public int generationRate() {
        return data.get(13);
    }

    public int fuelCount() {
        return data.get(14);
    }

    /** Whether the fuel is counted in litres. */
    public boolean burnsDiesel() {
        return generator instanceof DieselGeneratorBlockEntity;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BTN_TOGGLE_POWER && generator != null && !player.level().isClientSide()) {
            boolean next = !generator.isEnabled();
            generator.setEnabled(next);
            player.level().playSound(null, generator.getBlockPos(),
                    SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7f, next ? 1.2f : 0.8f);
            return true;
        }
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return generator != null && generator.fuelContainer().stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index == 0) {
            if (!moveItemStackTo(stack, 1, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (generator != null && generator.isFuel(stack)) {
            if (!moveItemStackTo(stack, 0, 1, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            int hotbarStart = 28;
            if (index < hotbarStart) {
                if (!moveItemStackTo(stack, hotbarStart, slots.size(), false)) {
                    return ItemStack.EMPTY;
                }
            } else if (!moveItemStackTo(stack, 1, hotbarStart, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    private static int lo16(int v) {
        return v & 0xFFFF;
    }

    private static int hi16(int v) {
        return (v >>> 16) & 0xFFFF;
    }

    private static int unpack32(int lo, int hi) {
        return (lo & 0xFFFF) | ((hi & 0xFFFF) << 16);
    }

    private static final class LiveGeneratorData implements ContainerData {
        private final GeneratorBlockEntity be;

        LiveGeneratorData(GeneratorBlockEntity be) {
            this.be = be;
        }

        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> lo16(be.energyStored());
                case 1 -> hi16(be.energyStored());
                case 2 -> lo16(be.energyCapacity());
                case 3 -> hi16(be.energyCapacity());
                case 4 -> lo16(be.burnTicksLeft());
                case 5 -> hi16(be.burnTicksLeft());
                case 6 -> lo16(be.burnTicksTotal());
                case 7 -> hi16(be.burnTicksTotal());
                case 8 -> be.connectedConsumerCount();
                case 9 -> be.drawFePerTick();
                case 10 -> be.isEmpDisabled() ? 1 : 0;
                case 11 -> be.isEnabled() ? 1 : 0;
                case 12 -> be.isBurning() ? 1 : 0;
                case 13 -> be.generationRate();
                case 14 -> be.fuelCount();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    }
}
