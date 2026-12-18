package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.PowerTelemetry;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * Coal-fired Team Reborn Energy generator (+40 E/t): feeds Modern Engineering Power/Combined
 * circuits, meters exact committed output draw (E/t), reports real {@link PowerTelemetry} to
 * Power Monitors over Data cables, and malfunctions temporarily when struck by an EMP pulse.
 */
public final class CoalGeneratorBlockEntity extends BlockEntity
        implements ExtendedMenuProvider<BlockPos>, NetworkDevice, PowerTelemetry {

    public static final long GEN_RATE = 40L;
    public static final long CAPACITY = 40_000L;
    public static final long PUSH_RATE = 256L;
    private static final int RELINK_INTERVAL = 20;

    private final class GeneratorBuffer extends SimpleEnergyStorage {
        private long extractedAccumulated;

        GeneratorBuffer() {
            super(CAPACITY, 0L, PUSH_RATE);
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

        @Override
        protected void onFinalCommit() {
            setChanged();
        }

        void fill(long delta) {
            long filled = Math.min(delta, capacity - amount);
            if (filled > 0L) {
                amount += filled;
                setChanged();
            }
        }

        void setStored(long value) {
            this.amount = Math.max(0L, Math.min(capacity, value));
        }
    }

    private final GeneratorBuffer buffer = new GeneratorBuffer();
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
    private final NonNullList<ItemStack> fuelItems = NonNullList.withSize(1, ItemStack.EMPTY);

    private final Container fuelContainer = new Container() {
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
                CoalGeneratorBlockEntity.this.setChanged();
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
            CoalGeneratorBlockEntity.this.setChanged();
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return stack.has(DataComponents.COOKING_FUEL);
        }

        @Override
        public void setChanged() {
            CoalGeneratorBlockEntity.this.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void clearContent() {
            fuelItems.clear();
            CoalGeneratorBlockEntity.this.setChanged();
        }
    };

    public CoalGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.COAL_GENERATOR_BE, pos, state);
    }

    public void applyEmpDisable(int ticks) {
        if (ticks > 0) {
            this.empDisabledTicks = Math.max(this.empDisabledTicks, ticks);
            this.smoothedDrawFePerTick = 0.0;
            if (level != null && !level.isClientSide()) {
                BlockState st = getBlockState();
                if (st.hasProperty(CoalGeneratorBlock.LIT) && st.getValue(CoalGeneratorBlock.LIT)) {
                    level.setBlock(worldPosition, st.setValue(CoalGeneratorBlock.LIT, false), Block.UPDATE_ALL);
                }
                setChangedAndSync();
            }
        }
    }

    public boolean isEmpDisabled() {
        return level != null && level.isClientSide() ? clientEmpDisabled : empDisabledTicks > 0;
    }

    public boolean isEnabled() {
        return level != null && level.isClientSide() ? clientEnabled : enabled;
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled != enabled) {
            this.enabled = enabled;
            if (!enabled) {
                this.smoothedDrawFePerTick = 0.0;
                if (level != null && !level.isClientSide()) {
                    BlockState st = getBlockState();
                    if (st.hasProperty(CoalGeneratorBlock.LIT) && st.getValue(CoalGeneratorBlock.LIT)) {
                        level.setBlock(worldPosition, st.setValue(CoalGeneratorBlock.LIT, false), Block.UPDATE_ALL);
                    }
                }
            }
            setChangedAndSync();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CoalGeneratorBlockEntity gen) {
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

        boolean wasBurning = state.hasProperty(CoalGeneratorBlock.LIT) && state.getValue(CoalGeneratorBlock.LIT);

        if (enabled) {
            if (burnTicksLeft > 0) {
                burnTicksLeft--;
                buffer.fill(GEN_RATE);
            } else if (buffer.getAmount() < buffer.getCapacity()) {
                ItemStack next = fuelItems.get(0);
                int burnTime = next.isEmpty() ? 0 : burnDuration(level, next);
                if (burnTime > 0) {
                    next.shrink(1);
                    if (next.isEmpty()) {
                        fuelItems.set(0, ItemStack.EMPTY);
                    }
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
        if (burning != wasBurning && state.hasProperty(CoalGeneratorBlock.LIT)) {
            level.setBlock(worldPosition, state.setValue(CoalGeneratorBlock.LIT, burning), Block.UPDATE_ALL);
        }

        int pct = (int) Math.min(100, (buffer.getAmount() * 100L) / CAPACITY);
        int drawInt = drawFePerTick();
        int fuelCnt = fuelItems.get(0).getCount();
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

    private static int burnDuration(ServerLevel level, ItemStack stack) {
        if (!stack.has(DataComponents.COOKING_FUEL)) {
            return 0;
        }
        LootParams params = new LootParams.Builder(level).create(LootContextParamSets.EMPTY);
        LootContext ctx = new LootContext.Builder(params).create(java.util.Optional.empty());
        return ResolvableInt.getFromItem(stack, DataComponents.COOKING_FUEL, CookingFuel::burnTime, ctx, 0);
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
        return (int) CAPACITY;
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
        return (level != null && level.isClientSide()) ? clientFuelCount : fuelItems.get(0).getCount();
    }

    // --- NetworkDevice & PowerTelemetry ---

    @Override
    public String networkDeviceType() {
        return "generator";
    }

    @Override
    public String networkDisplayName() {
        return "Coal Generator";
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
        if (burnTicksLeft > 0) return "+" + GEN_RATE + " E/t  DRAW " + drawFePerTick();
        if (buffer.getAmount() > 0L) return "STANDBY " + (buffer.getAmount() / 1000L) + "kE";
        return "NO FUEL";
    }

    @Override
    public Role powerRole() {
        return Role.SOURCE;
    }

    @Override
    public long generationPerTick() {
        return (empDisabledTicks <= 0 && enabled && burnTicksLeft > 0) ? GEN_RATE : 0L;
    }

    @Override
    public long powerStored() {
        return buffer.getAmount();
    }

    @Override
    public long powerCapacity() {
        return CAPACITY;
    }

    @Override
    public String powerStatusDetail() {
        if (empDisabledTicks > 0) return "EMP FAULT";
        if (!enabled) return "SWITCHED OFF";
        if (burnTicksLeft > 0) return "+" + GEN_RATE + " E/t";
        return fuelItems.get(0).isEmpty() ? "NO FUEL" : "STANDBY";
    }

    // --- Menu ---

    @Override
    public BlockPos getScreenOpeningData(ServerPlayer player) {
        return worldPosition;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.modern_engineering.coal_generator");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new CoalGeneratorMenu(containerId, playerInventory, worldPosition);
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
        out.putInt("FuelCount", fuelItems.get(0).getCount());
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
