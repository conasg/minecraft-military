package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.api.PowerTelemetry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.EnergyStorageUtil;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * Photovoltaic solar generator block entity: produces clean daylight power for remote outposts
 * (cameras, seismic sensors, wireless transceivers, radars) and feeds both wired Power/Combined
 * cables and directly adjacent {@link EnergyStorage} blocks (such as a Battery Bank underneath).
 */
public final class SolarPanelBlockEntity extends BlockEntity implements NetworkDevice, PowerTelemetry {

    public static final long CAPACITY = 10_000L;
    public static final long MAX_EXTRACT = 256L;
    public static final long PEAK_GENERATION = 24L;

    private final class SolarBuffer extends SimpleEnergyStorage {
        SolarBuffer() {
            super(CAPACITY, 0L, MAX_EXTRACT);
        }

        @Override
        protected void onFinalCommit() {
            setChanged();
        }

        void generate(long delta) {
            if (delta <= 0L) {
                return;
            }
            long added = Math.min(delta, capacity - amount);
            if (added > 0L) {
                amount += added;
                setChanged();
            }
        }

        void setStored(long val) {
            this.amount = Math.max(0L, Math.min(capacity, val));
        }
    }

    private final SolarBuffer buffer = new SolarBuffer();
    private long lastGenPerTick = 0L;
    private boolean skyVisible = false;
    private int empDisabledTicks = 0;

    public void applyEmpDisable(int ticks) {
        if (ticks > 0) {
            this.empDisabledTicks = Math.max(this.empDisabledTicks, ticks);
            this.lastGenPerTick = 0L;
            buffer.setStored(0L);
            setChanged();
        }
    }

    public boolean isEmpDisabled() {
        return empDisabledTicks > 0;
    }

    public SolarPanelBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.SOLAR_PANEL_BE, pos, state);
    }

    public EnergyStorage energyStorage() {
        return buffer;
    }

    public long storedEnergy() {
        return buffer.getAmount();
    }

    public long currentGeneration() {
        return lastGenPerTick;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SolarPanelBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        be.tickServer(serverLevel, pos);
    }

    private void tickServer(ServerLevel level, BlockPos pos) {
        if (empDisabledTicks > 0) {
            empDisabledTicks--;
            this.lastGenPerTick = 0L;
            if (empDisabledTicks % 10 == 0) {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                        pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, 3, 0.3, 0.1, 0.3, 0.03);
            }
            return;
        }
        this.skyVisible = level.dimensionType().hasSkyLight() && level.canSeeSky(pos.above());
        long gen = 0L;
        if (skyVisible) {
            int effectiveSky = Math.max(0, level.getBrightness(LightLayer.SKY, pos.above()) - level.getSkyDarken());
            if (effectiveSky > 4) {
                double factor = (effectiveSky - 4) / 11.0; // smooth curve from dawn (5) to noon (15)
                if (level.isThundering()) {
                    factor *= 0.25;
                } else if (level.isRaining()) {
                    factor *= 0.55;
                }
                gen = Math.max(1L, Math.round(PEAK_GENERATION * factor));
            }
        }
        this.lastGenPerTick = gen;
        if (gen > 0L) {
            buffer.generate(gen);
        }

        // Direct touching convenience: feed any adjacent Battery Bank or machine directly
        PowerGridRouter.pushToTouching(level, pos, buffer, false);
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
        return "solar";
    }

    @Override
    public boolean bridgesTouchingSameBlock() {
        return true;
    }

    @Override
    public String networkDisplayName() {
        return "Solar Panel";
    }

    @Override
    public DeviceStatus networkStatus() {
        if (empDisabledTicks > 0) {
            return DeviceStatus.JAMMED;
        }
        if (!skyVisible) {
            return DeviceStatus.LOW_POWER;
        }
        return lastGenPerTick > 0L ? DeviceStatus.ONLINE : DeviceStatus.LOW_POWER;
    }

    @Override
    public String networkStatusDetail() {
        if (empDisabledTicks > 0) {
            return "EMP FAULT";
        }
        if (!skyVisible) {
            return "No Sky";
        }
        if (lastGenPerTick > 0L) {
            return "+" + lastGenPerTick + " E/t";
        }
        return "Night (0 E/t)";
    }

    @Override
    public Role powerRole() {
        return Role.SOURCE;
    }

    @Override
    public long generationPerTick() {
        return empDisabledTicks > 0 ? 0L : lastGenPerTick;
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
        if (empDisabledTicks > 0) {
            return "EMP FAULT";
        }
        return "+" + lastGenPerTick + " E/t";
    }
}
