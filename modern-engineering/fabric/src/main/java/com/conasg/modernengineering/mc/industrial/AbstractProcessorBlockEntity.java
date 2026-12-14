package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.PowerTelemetry;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

import java.util.Locale;

/**
 * Shared base for all FE-powered industrial processing machines across Modern Engineering
 * (Ore Crusher, Chemical Mixer, Induction Smelter) and downstream mods (e.g. Modern Warfare's
 * Gas Centrifuge). Exposes {@link WorldlyContainer} for hoppers, {@link EnergyStorage} +
 * {@link PowerTelemetry} for power networks, {@link NetworkDevice} for data monitors,
 * {@link ExtendedMenuProvider} for the shared industrial GUI, and EMP malfunction support.
 */
public abstract class AbstractProcessorBlockEntity extends BlockEntity
        implements WorldlyContainer, ExtendedMenuProvider<BlockPos>, NetworkDevice, PowerTelemetry {

    protected final class MachineEnergy extends SimpleEnergyStorage {
        MachineEnergy(long capacity, long maxInsert) {
            super(capacity, maxInsert, 0L);
        }

        @Override
        protected void onFinalCommit() {
            setChanged();
        }

        boolean consume(long delta) {
            if (amount < delta) {
                return false;
            }
            amount -= delta;
            setChanged();
            return true;
        }

        void setStored(long v) {
            this.amount = Math.max(0L, Math.min(capacity, v));
        }
    }

    protected final NonNullList<ItemStack> items;
    protected final MachineEnergy energy;
    protected final long fePerTick;
    protected int progress;
    protected int maxProgress;
    protected boolean active;
    protected boolean powerStarved;
    protected int empDisabledTicks;
    private boolean clientEmpDisabled;
    private int litHoldTicks;
    private int syncTicks;
    private int lastSyncedPct = -1;
    private boolean lastSyncedActive;
    private boolean lastSyncedStarved;
    private boolean lastSyncedHasOutput;
    private boolean lastSyncedEmp;
    private boolean clientHasOutput;

    protected AbstractProcessorBlockEntity(
            BlockEntityType<?> type, BlockPos pos, BlockState state,
            int slotCount, long energyCapacity, long maxInsert, long fePerTick) {
        super(type, pos, state);
        this.items = NonNullList.withSize(slotCount, ItemStack.EMPTY);
        this.energy = new MachineEnergy(energyCapacity, maxInsert);
        this.fePerTick = fePerTick;
    }

    public EnergyStorage getEnergy() {
        return energy;
    }

    /** Override in downstream mods if power requirement is config-gated (defaults to true). */
    public boolean requiresPower() {
        return true;
    }

    public void applyEmpDisable(int ticks) {
        if (ticks <= 0) {
            return;
        }
        boolean wasEmp = empDisabledTicks > 0;
        empDisabledTicks = Math.max(empDisabledTicks, ticks);
        active = false;
        if (!wasEmp) {
            setChanged();
            syncToClients();
        }
    }

    public boolean isEmpDisabled() {
        return (level != null && level.isClientSide()) ? clientEmpDisabled : empDisabledTicks > 0;
    }

    // --- NetworkDevice & PowerTelemetry ---

    @Override
    public String networkDeviceType() {
        return getDisplayName().getString().toUpperCase(Locale.ROOT);
    }

    @Override
    public String networkDisplayName() {
        return getDisplayName().getString();
    }

    @Override
    public DeviceStatus networkStatus() {
        if (isEmpDisabled()) {
            return DeviceStatus.JAMMED;
        }
        if (powerStarved) {
            return DeviceStatus.LOW_POWER;
        }
        return DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        if (isEmpDisabled()) {
            return "EMP FAULT";
        }
        if (powerStarved) {
            return "LOW POWER";
        }
        if (active) {
            int pct = maxProgress > 0 ? (progress * 100) / maxProgress : 0;
            return "RUNNING " + pct + "%";
        }
        return "IDLE  " + (energyStored() / 1000) + "kE";
    }

    @Override
    public Role powerRole() {
        return Role.CONSUMER;
    }

    @Override
    public long consumptionPerTick() {
        return (active && !isEmpDisabled()) ? fePerTick : 0L;
    }

    @Override
    public long powerStored() {
        return energy.getAmount();
    }

    @Override
    public long powerCapacity() {
        return energy.getCapacity();
    }

    @Override
    public String powerStatusDetail() {
        if (isEmpDisabled()) return "EMP FAULT";
        if (powerStarved) return "LOW PWR";
        return active ? ("-" + fePerTick + " E/t") : "IDLE";
    }

    // --- Machine telemetry accessors ---

    public int energyStored() {
        return (int) Math.min(Integer.MAX_VALUE, energy.getAmount());
    }

    public int energyCapacity() {
        return (int) Math.min(Integer.MAX_VALUE, energy.getCapacity());
    }

    public int fePerTick() {
        return (int) fePerTick;
    }

    public int progress() {
        return progress;
    }

    public int maxProgress() {
        return maxProgress;
    }

    public int progressPercent() {
        return maxProgress > 0 ? Math.min(100, (progress * 100) / maxProgress) : 0;
    }

    public int remainingSeconds() {
        return maxProgress > progress ? (maxProgress - progress) / 20 : 0;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isPowerStarved() {
        return powerStarved;
    }

    public boolean hasWaitingOutput() {
        if (level != null && level.isClientSide()) {
            return clientHasOutput;
        }
        for (int s = 1; s < items.size(); s++) {
            if (!items.get(s).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** Optional fluid level exposed to shared GUI and in-world LCD renderers (Mixer overrides). */
    public int fluidMb() {
        return 0;
    }

    /** Optional fluid capacity exposed to shared GUI and in-world LCD renderers (Mixer overrides). */
    public int maxFluidMb() {
        return 0;
    }

    protected abstract boolean canAcceptInput(ItemStack stack);

    protected abstract int computeProcessDuration(ServerLevel level);

    protected abstract boolean canProcessNow(ServerLevel level);

    protected abstract void finishProcess(ServerLevel level);

    protected void onActiveTick(ServerLevel level) {
    }

    public abstract Component statusLine();

    public abstract IndustrialMachineMenu.MachineKind machineKind();

    @Override
    public BlockPos getScreenOpeningData(ServerPlayer player) {
        return getBlockPos();
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new IndustrialMachineMenu(containerId, playerInventory, getBlockPos());
    }

    public void syncToClients() {
        if (level instanceof ServerLevel server) {
            BlockState state = getBlockState();
            server.sendBlockUpdated(getBlockPos(), state, state, Block.UPDATE_CLIENTS);
        }
    }

    public void tickServer(ServerLevel level, BlockState state) {
        if (empDisabledTicks > 0) {
            empDisabledTicks--;
            active = false;
            powerStarved = false;
            if (empDisabledTicks % 14 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        getBlockPos().getX() + 0.5, getBlockPos().getY() + 1.02, getBlockPos().getZ() + 0.5,
                        3, 0.25, 0.1, 0.25, 0.03);
            }
            if (state.hasProperty(IndustrialMachineBlock.LIT) && state.getValue(IndustrialMachineBlock.LIT)) {
                level.setBlock(getBlockPos(), state.setValue(IndustrialMachineBlock.LIT, false), Block.UPDATE_ALL);
            }
            if (empDisabledTicks == 0 || !lastSyncedEmp) {
                lastSyncedEmp = empDisabledTicks > 0;
                syncToClients();
            }
            return;
        }

        if (canProcessNow(level)) {
            int duration = computeProcessDuration(level);
            if (maxProgress != duration) {
                maxProgress = duration;
            }
            boolean powered = !requiresPower() || energy.consume(fePerTick);
            if (powered) {
                active = true;
                powerStarved = false;
                litHoldTicks = 10;
                progress++;
                onActiveTick(level);
                if (progress >= maxProgress) {
                    progress = 0;
                    finishProcess(level);
                }
                setChanged();
            } else {
                active = false;
                powerStarved = true;
            }
        } else {
            active = false;
            powerStarved = false;
            if (progress > 0) {
                progress = Math.max(0, progress - 2);
                setChanged();
            }
        }

        if (!active && litHoldTicks > 0) {
            litHoldTicks--;
        }
        boolean shouldBeLit = active || litHoldTicks > 0;
        if (state.hasProperty(IndustrialMachineBlock.LIT) && state.getValue(IndustrialMachineBlock.LIT) != shouldBeLit) {
            level.setBlock(getBlockPos(), state.setValue(IndustrialMachineBlock.LIT, shouldBeLit), Block.UPDATE_ALL);
        }

        int pct = progressPercent();
        boolean hasOut = hasWaitingOutput();
        boolean empNow = empDisabledTicks > 0;
        boolean changed = pct != lastSyncedPct
                || active != lastSyncedActive
                || powerStarved != lastSyncedStarved
                || hasOut != lastSyncedHasOutput
                || empNow != lastSyncedEmp;
        if (changed || (active && ++syncTicks >= 20)) {
            syncTicks = 0;
            lastSyncedPct = pct;
            lastSyncedActive = active;
            lastSyncedStarved = powerStarved;
            lastSyncedHasOutput = hasOut;
            lastSyncedEmp = empNow;
            syncToClients();
        }
    }

    /** Inserts as many items from {@code stack} as fit into input slot 0; returns count moved. */
    public int insertInput(ItemStack stack) {
        if (stack.isEmpty() || !canAcceptInput(stack)) {
            return 0;
        }
        ItemStack existing = items.get(0);
        if (existing.isEmpty()) {
            int moved = Math.min(stack.getCount(), stack.getMaxStackSize());
            items.set(0, stack.copyWithCount(moved));
            setChanged();
            return moved;
        }
        if (ItemStack.isSameItemSameComponents(existing, stack)) {
            int space = existing.getMaxStackSize() - existing.getCount();
            int moved = Math.min(stack.getCount(), space);
            if (moved > 0) {
                existing.grow(moved);
                setChanged();
            }
            return moved;
        }
        return 0;
    }

    public void dropAllContents(Level level, BlockPos pos) {
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.get(i);
            if (!s.isEmpty()) {
                Block.popResource(level, pos, s);
                items.set(i, ItemStack.EMPTY);
            }
        }
    }

    protected boolean canInsertOutput(int slot, ItemStack toAdd) {
        if (toAdd.isEmpty()) {
            return true;
        }
        ItemStack cur = items.get(slot);
        if (cur.isEmpty()) {
            return true;
        }
        return ItemStack.isSameItemSameComponents(cur, toAdd)
                && cur.getCount() + toAdd.getCount() <= cur.getMaxStackSize();
    }

    protected void addOutput(int slot, ItemStack toAdd) {
        if (toAdd.isEmpty()) {
            return;
        }
        ItemStack cur = items.get(slot);
        if (cur.isEmpty()) {
            items.set(slot, toAdd.copy());
        } else {
            cur.grow(toAdd.getCount());
        }
    }

    // --- WorldlyContainer ---

    @Override
    public int[] getSlotsForFace(Direction side) {
        if (side == Direction.DOWN) {
            int[] outs = new int[items.size() - 1];
            for (int i = 0; i < outs.length; i++) {
                outs[i] = i + 1;
            }
            return outs;
        }
        return new int[]{0};
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) {
        return slot == 0 && canAcceptInput(stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) {
        return slot >= 1;
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) {
            if (!s.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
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
        items.set(slot, stack);
        setChanged();
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 0 && canAcceptInput(stack);
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null && !level.isClientSide()) {
            dropAllContents(level, pos);
        }
    }

    // --- Serialization & Client Sync ---

    protected void writeClientData(ValueOutput out) {
        out.putInt("Progress", progress);
        out.putInt("MaxProgress", maxProgress);
        out.putLong("Energy", energy.getAmount());
        out.putBoolean("Active", active);
        out.putBoolean("PowerStarved", powerStarved);
        out.putBoolean("HasOutput", hasWaitingOutput());
        out.putBoolean("Emp", empDisabledTicks > 0);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        writeClientData(out);
        return out.buildResult();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
        out.putInt("Progress", progress);
        out.putInt("MaxProgress", maxProgress);
        out.putLong("Energy", energy.getAmount());
        out.putInt("EmpTicks", empDisabledTicks);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        if (level == null || !level.isClientSide()) {
            items.clear();
            ContainerHelper.loadAllItems(in, items);
            this.empDisabledTicks = Math.max(0, in.getIntOr("EmpTicks", 0));
        } else {
            this.clientEmpDisabled = in.getBooleanOr("Emp", false);
        }
        this.progress = in.getIntOr("Progress", 0);
        this.maxProgress = in.getIntOr("MaxProgress", 0);
        this.energy.setStored(in.getLongOr("Energy", 0L));
        this.active = in.getBooleanOr("Active", false);
        this.powerStarved = in.getBooleanOr("PowerStarved", false);
        this.clientHasOutput = in.getBooleanOr("HasOutput", false);
    }
}
