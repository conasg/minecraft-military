package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.PowerTelemetry;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.EnergyStorageUtil;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * Heavy-duty field Battery Bank storing 100,000 E for overnight outpost operation.
 * Updates its visible 4-bar front charge gauge and reports live charge percentage to any
 * connected Network Monitor.
 */
public final class BatteryBankBlockEntity extends BlockEntity implements NetworkDevice, PowerTelemetry {

    public static final long CAPACITY = 100_000L;
    public static final long MAX_IO = 256L;

    private final class BatteryBuffer extends ThrottledEnergyStorage {
        BatteryBuffer() {
            super(BatteryBankBlockEntity.this, CAPACITY, MAX_IO, MAX_IO);
        }
    }

    private final BatteryBuffer buffer = new BatteryBuffer();
    private int gaugeTick = 0;

    public BatteryBankBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.BATTERY_BANK_BE, pos, state);
    }

    public EnergyStorage energyStorage() {
        return buffer;
    }

    public long storedEnergy() {
        return buffer.getAmount();
    }

    public int chargePercent() {
        return (int) Math.round((buffer.getAmount() * 100.0) / CAPACITY);
    }

    /** Takes out up to this much at once, for something that is held against it. Returns how much there was. */
    public long draw(long wanted) {
        long taken = Math.min(wanted, buffer.getAmount());
        if (taken > 0L) {
            buffer.setStored(buffer.getAmount() - taken);
            setChanged();
        }
        return taken;
    }

    /** Drains the entire battery bank to zero (triggered by an EMP pulse). */
    public void drainByEmp() {
        if (buffer.getAmount() > 0L) {
            buffer.setStored(0L);
            setChanged();
        }
        if (level instanceof ServerLevel sl && getBlockState().getBlock() instanceof BatteryBankBlock
                && getBlockState().getValue(BatteryBankBlock.CHARGE) != 0) {
            sl.setBlock(worldPosition, getBlockState().setValue(BatteryBankBlock.CHARGE, 0), 3);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BatteryBankBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        be.tickServer(serverLevel, pos, state);
    }

    private void tickServer(ServerLevel level, BlockPos pos, BlockState state) {
        PowerGridRouter.pushToTouching(level, pos, buffer, true);
        // Update front LED charge bar (0..4) every 10 ticks
        if (++gaugeTick >= 10) {
            gaugeTick = 0;
            int levelBar = computeChargeBar();
            if (state.getBlock() instanceof BatteryBankBlock && state.getValue(BatteryBankBlock.CHARGE) != levelBar) {
                level.setBlock(pos, state.setValue(BatteryBankBlock.CHARGE, levelBar), 3);
            }
        }
    }

    private int computeChargeBar() {
        long amt = buffer.getAmount();
        if (amt <= 0L) return 0;
        if (amt < CAPACITY / 4) return 1;
        if (amt < CAPACITY / 2) return 2;
        if (amt < (CAPACITY * 3) / 4) return 3;
        return 4;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putLong("Energy", buffer.getAmount());
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        buffer.setStored(in.getLongOr("Energy", 0L));
    }

    @Override
    public String networkDeviceType() {
        return "battery";
    }

    @Override
    public boolean bridgesTouchingSameBlock() {
        return true;
    }

    @Override
    public String networkDisplayName() {
        return "Battery Bank";
    }

    @Override
    public DeviceStatus networkStatus() {
        int pct = chargePercent();
        if (pct <= 0) return DeviceStatus.OFFLINE;
        if (pct < 15) return DeviceStatus.LOW_POWER;
        return DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        return chargePercent() + "% (" + (buffer.getAmount() / 1000L) + "k/" + (CAPACITY / 1000L) + "k E)";
    }

    @Override
    public Role powerRole() {
        return Role.BATTERY;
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
        return chargePercent() + "%";
    }
}
