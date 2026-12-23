package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.PowerTelemetry;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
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

/**
 * What the generators share: a fuel slot, a buffer and an on/off switch. Each feeds Modern Engineering Power/Combined
 * circuits, meters exact committed output draw (E/t), reports real {@link PowerTelemetry} to
 * Power Monitors over Data cables, and malfunctions temporarily when struck by an EMP pulse.
 */
public abstract class GeneratorBlockEntity extends BlockEntity
        implements ExtendedMenuProvider<BlockPos>, NetworkDevice, PowerTelemetry {

    public static final long PUSH_RATE = 256L;
    private static final int RELINK_INTERVAL = 20;

    private final class GeneratorBuffer extends ThrottledEnergyStorage {
        private long extractedAccumulated;

        GeneratorBuffer(long capacity) {
            super(GeneratorBlockEntity.this, capacity, 0L, PUSH_RATE);
        }

        @Override
        public long extract(long maxAmount, TransactionContext transaction) {
            if (empDisabledTicks > 0 || !enabled) {
                return 0L;
            }
            long extracted = super.extract(maxAmount, transaction);
            if (extracted > 0L) {
                long committed = extracted;
                transaction.addOuterCloseCallback(result -> {
                    if (result.wasCommitted()) {
                        extractedAccumulated += committed;
                    }
                });
            }
            return extracted;
        }

        long drainExtractedMeter() {
            long val = extractedAccumulated;
            extractedAccumulated = 0L;
            return val;
        }

        void fill(long delta) {
            long filled = Math.min(delta, capacity - amount);
            if (filled > 0L) {
                amount += filled;
                markEnergyChanged();
            }
        }
    }

    private final GeneratorBuffer buffer;
    private final long generationRate;
    private boolean enabled = true;
    private int burnTicksLeft;
    private int burnTicksTotal;
    private int empDisabledTicks;
    private int connectedConsumers;
    private int consumerRefreshTicks = RELINK_INTERVAL;
    private double smoothedDrawFePerTick;
    private int clientDrawFePerTick;
    private int clientFuelCount;
    private int clientConsumers;
    private boolean clientEmpDisabled;
    private boolean clientEnabled = true;
    private int syncTicks;
    private boolean lastSyncedBurning;
    private boolean lastSyncedEmp;
    private boolean lastSyncedEnabled = true;
    private int lastSyncedPct = -1;
    private int lastSyncedDraw = -1;
    private int lastSyncedFuel = -1;
    private int lastSyncedConsumers = -1;
    protected final NonNullList<ItemStack> fuelItems = NonNullList.withSize(1, ItemStack.EMPTY);

    private final WorldlyContainer fuelContainer = new WorldlyContainer() {
        @Override
        public int getContainerSize() {
            return 1;
        }

        @Override
        public boolean isEmpty() {
            return fuelItems.get(0).isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            return fuelItems.get(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack removed = ContainerHelper.removeItem(fuelItems, slot, amount);
            if (!removed.isEmpty()) {
                GeneratorBlockEntity.this.setChanged();
            }
            return removed;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            return ContainerHelper.takeItem(fuelItems, slot);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            fuelItems.set(slot, stack);
            GeneratorBlockEntity.this.setChanged();
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return isFuel(stack);
        }

        @Override
        public int[] getSlotsForFace(Direction side) {
            return new int[] {0};
        }

        @Override
        public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
            return isFuel(stack);
        }

        @Override
        public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return isSpent(stack);
        }

        @Override
        public void setChanged() {
            GeneratorBlockEntity.this.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void clearContent() {
            fuelItems.clear();
            GeneratorBlockEntity.this.setChanged();
        }
    };

    protected GeneratorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state,
                                   long generationRate, long capacity) {
        super(type, pos, state);
        this.generationRate = generationRate;
        this.buffer = new GeneratorBuffer(capacity);
    }

    /** Whether this can go in the fuel slot. */
    public abstract boolean isFuel(ItemStack stack);

    /** Whether hoppers may take this back out of the fuel slot. */
    protected abstract boolean isSpent(ItemStack stack);

    /** Uses up the next piece of fuel, and says how many ticks it burns for. 0 if there is none. */
    protected abstract int nextFuel(ServerLevel level);

    /** Takes fuel from someone's hand, and says what happened. */
    abstract Component load(Player player, ItemStack held);

    /** How much is waiting to be burnt, in whatever unit it comes in. */
    protected abstract int storedFuel();

    /** Moves fuel about inside, every tick. */
    protected void tickFuel(ServerLevel level) {
    }

    public int generationRate() {
        return (int) generationRate;
    }

    public void applyEmpDisable(int ticks) {
        if (ticks > 0) {
            this.empDisabledTicks = Math.max(this.empDisabledTicks, ticks);
            this.smoothedDrawFePerTick = 0.0;
            if (level != null && !level.isClientSide()) {
                BlockState st = getBlockState();
                if (st.hasProperty(GeneratorBlock.LIT) && st.getValue(GeneratorBlock.LIT)) {
                    level.setBlock(worldPosition, st.setValue(GeneratorBlock.LIT, false), Block.UPDATE_ALL);
                }
                setChangedAndSync();
            }
        }
    }

    public boolean isEmpDisabled() {
        return (level != null && level.isClientSide()) ? clientEmpDisabled : empDisabledTicks > 0;
    }

    public boolean isEnabled() {
        return (level != null && level.isClientSide()) ? clientEnabled : enabled;
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled != enabled) {
            this.enabled = enabled;
            if (!enabled) {
                this.smoothedDrawFePerTick = 0.0;
                if (level != null && !level.isClientSide()) {
                    BlockState st = getBlockState();
                    if (st.hasProperty(GeneratorBlock.LIT) && st.getValue(GeneratorBlock.LIT)) {
                        level.setBlock(worldPosition, st.setValue(GeneratorBlock.LIT, false), Block.UPDATE_ALL);
                    }
                }
            }
            setChangedAndSync();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GeneratorBlockEntity gen) {
        if (level instanceof ServerLevel server) {
            gen.tickServer(server, state);
        }
    }

    private void tickServer(ServerLevel level, BlockState state) {
        if (empDisabledTicks > 0) {
            empDisabledTicks--;
            buffer.drainExtractedMeter();
            smoothedDrawFePerTick = 0.0;
            if (empDisabledTicks % 10 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        worldPosition.getX() + 0.5, worldPosition.getY() + 1.0, worldPosition.getZ() + 0.5,
                        4, 0.35, 0.25, 0.35, 0.04);
            }
            if (!lastSyncedEmp || empDisabledTicks == 0) {
                lastSyncedEmp = empDisabledTicks > 0;
                setChangedAndSync();
            }
            return;
        }

        tickFuel(level);
        boolean wasBurning = state.hasProperty(GeneratorBlock.LIT) && state.getValue(GeneratorBlock.LIT);

        if (enabled) {
            if (burnTicksLeft > 0) {
                burnTicksLeft--;
                buffer.fill(generationRate);
            } else if (buffer.getAmount() < buffer.getCapacity()) {
                int burnTime = nextFuel(level);
                if (burnTime > 0) {
                    burnTicksLeft = burnTicksTotal = burnTime;
                    setChanged();
                }
            }
            PowerGridRouter.pushToTouching(level, worldPosition, buffer, false);
        }

        if (++consumerRefreshTicks >= RELINK_INTERVAL) {
            consumerRefreshTicks = 0;
            int count = 0;
            for (BlockPos node : EngineeringNetworkApi.reachablePowerNodes(level, worldPosition)) {
                if (node.equals(worldPosition) || !level.hasChunkAt(node)) {
                    continue;
                }
                EnergyStorage target = EnergyStorage.SIDED.find(level, node, null);
                if (target != null && target.supportsInsertion()) {
                    count++;
                }
            }
            connectedConsumers = count;
        }

        long extracted = buffer.drainExtractedMeter();
        smoothedDrawFePerTick = enabled ? (smoothedDrawFePerTick * 0.8 + extracted * 0.2) : 0.0;
        if (extracted == 0 && smoothedDrawFePerTick < 0.4) {
            smoothedDrawFePerTick = 0.0;
        }

        boolean burning = enabled && burnTicksLeft > 0;
        if (burning != wasBurning && state.hasProperty(GeneratorBlock.LIT)) {
            level.setBlock(worldPosition, state.setValue(GeneratorBlock.LIT, burning), Block.UPDATE_ALL);
        }

        int pct = (int) Math.min(100, (buffer.getAmount() * 100L) / buffer.getCapacity());
        int drawInt = drawFePerTick();
        int fuelCnt = storedFuel();
        boolean changed = burning != lastSyncedBurning
                || lastSyncedEmp
                || enabled != lastSyncedEnabled
                || pct != lastSyncedPct
                || Math.abs(drawInt - lastSyncedDraw) >= 2
                || (drawInt == 0) != (lastSyncedDraw == 0)
                || fuelCnt != lastSyncedFuel
                || connectedConsumers != lastSyncedConsumers;
        if (changed || (burning && ++syncTicks >= 20)) {
            syncTicks = 0;
            lastSyncedBurning = burning;
            lastSyncedEmp = false;
            lastSyncedEnabled = enabled;
            lastSyncedPct = pct;
            lastSyncedDraw = drawInt;
            lastSyncedFuel = fuelCnt;
            lastSyncedConsumers = connectedConsumers;
            syncVisualOnly();
        }
    }

    public Container fuelContainer() {
        return fuelContainer;
    }

    public EnergyStorage getEnergy() {
        return buffer;
    }

    public boolean isBurning() {
        return !isEmpDisabled() && isEnabled() && burnTicksLeft > 0;
    }

    public int energyStored() {
        return (int) Math.min(Integer.MAX_VALUE, buffer.getAmount());
    }

    public int energyCapacity() {
        return (int) buffer.getCapacity();
    }

    public int burnTicksLeft() {
        return burnTicksLeft;
    }

    public int burnTicksTotal() {
        return burnTicksTotal;
    }

    public int connectedConsumerCount() {
        return (level != null && level.isClientSide()) ? clientConsumers : connectedConsumers;
    }

    public int drawFePerTick() {
        return (level != null && level.isClientSide())
                ? clientDrawFePerTick
                : (int) Math.round(smoothedDrawFePerTick);
    }

    public int fuelCount() {
        return (level != null && level.isClientSide()) ? clientFuelCount : storedFuel();
    }

    // --- NetworkDevice & PowerTelemetry ---

    @Override
    public String networkDeviceType() {
        return "generator";
    }

    @Override
    public DeviceStatus networkStatus() {
        if (empDisabledTicks > 0) return DeviceStatus.JAMMED;
        if (!enabled) return DeviceStatus.OFFLINE;
        if (burnTicksLeft > 0 || buffer.getAmount() > 0L) return DeviceStatus.ONLINE;
        return DeviceStatus.LOW_POWER;
    }

    @Override
    public String networkStatusDetail() {
        if (empDisabledTicks > 0) return "EMP FAULT";
        if (!enabled) return "SWITCHED OFF";
        if (burnTicksLeft > 0) return "+" + generationRate + " E/t  DRAW " + drawFePerTick();
        if (buffer.getAmount() > 0L) return "STANDBY " + (buffer.getAmount() / 1000L) + "kE";
        return "NO FUEL";
    }

    @Override
    public Role powerRole() {
        return Role.SOURCE;
    }

    @Override
    public long generationPerTick() {
        return (empDisabledTicks <= 0 && enabled && burnTicksLeft > 0) ? generationRate : 0L;
    }

    @Override
    public long powerStored() {
        return buffer.getAmount();
    }

    @Override
    public long powerCapacity() {
        return buffer.getCapacity();
    }

    @Override
    public String powerStatusDetail() {
        if (empDisabledTicks > 0) return "EMP FAULT";
        if (!enabled) return "SWITCHED OFF";
        if (burnTicksLeft > 0) return "+" + generationRate + " E/t";
        return storedFuel() == 0 ? "NO FUEL" : "STANDBY";
    }

    // --- Menu ---

    @Override
    public BlockPos getScreenOpeningData(ServerPlayer player) {
        return worldPosition;
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new GeneratorMenu(containerId, playerInventory, worldPosition);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null && !level.isClientSide()) {
            ItemStack stack = fuelItems.get(0);
            if (!stack.isEmpty()) {
                Block.popResource(level, pos, stack);
                fuelItems.set(0, ItemStack.EMPTY);
            }
        }
    }

    private void setChangedAndSync() {
        setChanged();
        syncVisualOnly();
    }

    private void syncVisualOnly() {
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        out.putInt("BurnLeft", burnTicksLeft);
        out.putInt("BurnTotal", burnTicksTotal);
        out.putLong("Energy", buffer.getAmount());
        out.putInt("DrawRate", drawFePerTick());
        out.putInt("FuelCount", storedFuel());
        out.putInt("Consumers", connectedConsumers);
        out.putBoolean("Emp", empDisabledTicks > 0);
        out.putBoolean("Enabled", enabled);
        return out.buildResult();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, fuelItems);
        out.putInt("BurnLeft", burnTicksLeft);
        out.putInt("BurnTotal", burnTicksTotal);
        out.putLong("Energy", buffer.getAmount());
        out.putBoolean("Enabled", enabled);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        if (level == null || !level.isClientSide()) {
            fuelItems.clear();
            ContainerHelper.loadAllItems(in, fuelItems);
            this.enabled = in.getBooleanOr("Enabled", true);
        }
        this.burnTicksLeft = in.getIntOr("BurnLeft", 0);
        this.burnTicksTotal = in.getIntOr("BurnTotal", 0);
        buffer.setStored(in.getLongOr("Energy", 0L));
        this.clientDrawFePerTick = in.getIntOr("DrawRate", 0);
        this.clientFuelCount = in.getIntOr("FuelCount", 0);
        this.clientConsumers = in.getIntOr("Consumers", 0);
        this.clientEmpDisabled = in.getBooleanOr("Emp", false);
        this.clientEnabled = in.getBooleanOr("Enabled", true);
    }
}
