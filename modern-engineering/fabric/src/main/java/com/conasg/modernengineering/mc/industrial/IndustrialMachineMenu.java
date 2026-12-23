package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.mc.JerrycanItem;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Shared container menu for all Modern Engineering industrial machines (Ore Crusher, Chemical Mixer,
 * Induction Smelter) and downstream processing machines (e.g. Modern Warfare's Gas Centrifuge).
 */
public final class IndustrialMachineMenu extends AbstractContainerMenu {

    public enum MachineKind {
        CRUSHER,
        MIXER,
        SMELTER,
        REFINERY,
        CENTRIFUGE
    }

    public static final int DATA_COUNT = 12;
    public static final int FLAG_ACTIVE = 1;
    public static final int FLAG_POWER_STARVED = 2;
    public static final int FLAG_HAS_OUTPUT = 4;
    public static final int FLAG_POWER_REQUIRED = 8;
    public static final int FLAG_EMP_DISABLED = 16;

    @Nullable
    private final AbstractProcessorBlockEntity machine;
    private final MachineKind kind;
    private final ContainerData data;
    private final int machineSlotCount;
    private final int bucketSlotIndex;
    private final SimpleContainer bucketSlot = new SimpleContainer(1);

    public IndustrialMachineMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(ModernEngineeringRegistries.INDUSTRIAL_MACHINE_MENU, containerId);
        Level level = playerInventory.player.level();
        this.machine = level.getBlockEntity(pos) instanceof AbstractProcessorBlockEntity be ? be : null;
        this.kind = machine != null ? machine.machineKind() : MachineKind.CRUSHER;

        Container inv = machine != null ? machine : new SimpleContainer(3);
        if (machine != null && !level.isClientSide()) {
            this.data = new LiveMachineData(machine);
        } else {
            this.data = new SimpleContainerData(DATA_COUNT);
        }
        addDataSlots(this.data);

        if (kind == MachineKind.CRUSHER || kind == MachineKind.SMELTER) {
            addSlot(inputSlot(inv, 0, 58, 42));
            addSlot(outputSlot(inv, 1, 130, 42));
            this.machineSlotCount = 2;
            this.bucketSlotIndex = -1;
        } else if (kind == MachineKind.MIXER) {
            addSlot(inputSlot(inv, 0, 72, 42));
            addSlot(outputSlot(inv, 1, 140, 42));
            this.bucketSlotIndex = 2;
            addSlot(new Slot(bucketSlot, 0, 38, 70) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.is(Items.WATER_BUCKET);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public void setChanged() {
                    super.setChanged();
                    tryDrainWaterBucket(level, pos);
                }
            });
            this.machineSlotCount = 3;
        } else if (kind == MachineKind.REFINERY) {
            addSlot(inputSlot(inv, 0, 40, 42));
            addSlot(new Slot(inv, RefineryBlockEntity.CAN_SLOT, 158, 42) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.getItem() instanceof JerrycanItem;
                }
            });
            this.machineSlotCount = 2;
            this.bucketSlotIndex = -1;
        } else {
            // Dual-output centrifuge layout (1 input + 2 outputs)
            addSlot(inputSlot(inv, 0, 46, 44));
            addSlot(outputSlot(inv, 1, 152, 28));
            addSlot(outputSlot(inv, 2, 152, 60));
            this.machineSlotCount = 3;
            this.bucketSlotIndex = -1;
        }

        int invLeft = 18;
        int invTop = 108;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, invLeft + col * 18, invTop + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, invLeft + col * 18, invTop + 58));
        }
    }

    private Slot inputSlot(Container inv, int slot, int x, int y) {
        return new Slot(inv, slot, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return machine == null || machine.canAcceptInput(stack);
            }
        };
    }

    private Slot outputSlot(Container inv, int slot, int x, int y) {
        return new Slot(inv, slot, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        };
    }

    private void tryDrainWaterBucket(Level level, BlockPos pos) {
        if (level.isClientSide() || !(machine instanceof MixerBlockEntity mixer)) {
            return;
        }
        ItemStack stack = bucketSlot.getItem(0);
        if (stack.is(Items.WATER_BUCKET) && mixer.addWater(1_000)) {
            bucketSlot.setItem(0, new ItemStack(Items.BUCKET));
            level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.7f, 1.0f);
        }
    }

    public MachineKind kind() {
        return kind;
    }

    public int machineSlotCount() {
        return machineSlotCount;
    }

    public int bucketSlotIndex() {
        return bucketSlotIndex;
    }

    public int progress() {
        return unpack32(data.get(0), data.get(1));
    }

    public int maxProgress() {
        return unpack32(data.get(2), data.get(3));
    }

    public int energyStored() {
        return unpack32(data.get(4), data.get(5));
    }

    public int energyCapacity() {
        return Math.max(1, unpack32(data.get(6), data.get(7)));
    }

    public int waterMb() {
        return Math.max(0, data.get(8));
    }

    public int maxWaterMb() {
        return Math.max(0, data.get(9));
    }

    public boolean isActive() {
        return (data.get(10) & FLAG_ACTIVE) != 0;
    }

    public boolean isPowerStarved() {
        return (data.get(10) & FLAG_POWER_STARVED) != 0;
    }

    public boolean hasWaitingOutput() {
        return (data.get(10) & FLAG_HAS_OUTPUT) != 0;
    }

    public boolean isPowerRequired() {
        return (data.get(10) & FLAG_POWER_REQUIRED) != 0;
    }

    public boolean isEmpDisabled() {
        return (data.get(10) & FLAG_EMP_DISABLED) != 0;
    }

    public int fePerTick() {
        return Math.max(0, data.get(11));
    }

    public int progressPercent() {
        int max = maxProgress();
        return max > 0 ? Math.min(100, (progress() * 100) / max) : 0;
    }

    public int remainingSeconds() {
        int rem = Math.max(0, maxProgress() - progress());
        return rem / 20;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (bucketSlotIndex >= 0) {
            clearContainer(player, bucketSlot);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return machine != null && machine.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int playerStart = machineSlotCount;
        int playerEnd = slots.size();

        if (index < machineSlotCount) {
            if (!moveItemStackTo(stack, playerStart, playerEnd, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (bucketSlotIndex >= 0 && stack.is(Items.WATER_BUCKET)) {
                if (!moveItemStackTo(stack, bucketSlotIndex, bucketSlotIndex + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (kind == MachineKind.REFINERY && stack.getItem() instanceof JerrycanItem) {
                if (!moveItemStackTo(stack, RefineryBlockEntity.CAN_SLOT, RefineryBlockEntity.CAN_SLOT + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (machine != null && machine.canAcceptInput(stack)) {
                if (!moveItemStackTo(stack, 0, 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
                int hotbarStart = playerStart + 27;
                if (index < hotbarStart) {
                    if (!moveItemStackTo(stack, hotbarStart, playerEnd, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (!moveItemStackTo(stack, playerStart, hotbarStart, false)) {
                    return ItemStack.EMPTY;
                }
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    static int lo16(int v) {
        return v & 0xFFFF;
    }

    static int hi16(int v) {
        return (v >>> 16) & 0xFFFF;
    }

    static int unpack32(int lo, int hi) {
        return (lo & 0xFFFF) | ((hi & 0xFFFF) << 16);
    }

    private static final class LiveMachineData implements ContainerData {
        private final AbstractProcessorBlockEntity be;

        LiveMachineData(AbstractProcessorBlockEntity be) {
            this.be = be;
        }

        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> lo16(be.progress());
                case 1 -> hi16(be.progress());
                case 2 -> lo16(be.maxProgress());
                case 3 -> hi16(be.maxProgress());
                case 4 -> lo16(be.energyStored());
                case 5 -> hi16(be.energyStored());
                case 6 -> lo16(be.energyCapacity());
                case 7 -> hi16(be.energyCapacity());
                case 8 -> be.fluidMb();
                case 9 -> be.maxFluidMb();
                case 10 -> (be.isActive() ? FLAG_ACTIVE : 0)
                        | (be.isPowerStarved() ? FLAG_POWER_STARVED : 0)
                        | (be.hasWaitingOutput() ? FLAG_HAS_OUTPUT : 0)
                        | (be.requiresPower() ? FLAG_POWER_REQUIRED : 0)
                        | (be.isEmpDisabled() ? FLAG_EMP_DISABLED : 0);
                case 11 -> be.fePerTick();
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
