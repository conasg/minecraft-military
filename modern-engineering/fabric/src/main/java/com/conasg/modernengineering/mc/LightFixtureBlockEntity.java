package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.PowerTelemetry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/**
 * Shared BlockEntity for Electric Panel Lights, Industrial Bulbs, and Auto-On Emergency Red Lights.
 * <ul>
 *   <li>Normal fixtures draw 1 E/t when powered (0 E/t when switched off) and darken on outage/EMP.</li>
 *   <li>Emergency Red Lights draw 1 E/t trickle while grid power is live (staying OFF in standby)
 *       and auto-ignite dim red light within ~0.25s whenever grid power dies or EMP hits!</li>
 * </ul>
 */
public final class LightFixtureBlockEntity extends BlockEntity implements PowerTelemetry {

    private static final long BUFFER_CAPACITY = 6L;
    private static final long DRAW_PER_TICK = 1L;

    // 6 E smoothing capacitor is refilled in 1 tick on reload; no need to dirty chunks 20x/sec on 1 E/t trickle.
    private final SimpleEnergyStorage buffer = new SimpleEnergyStorage(BUFFER_CAPACITY, 8L, 0L);
    private int empDisabledTicks;

    public LightFixtureBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.LIGHT_FIXTURE_BE, pos, state);
    }

    public EnergyStorage energyStorage() {
        return buffer;
    }

    public void applyEmpDisable(int ticks) {
        if (ticks > 0) {
            this.empDisabledTicks = Math.max(this.empDisabledTicks, ticks);
            this.buffer.amount = 0L;
            setChanged();
        }
    }

    public boolean isEmpDisabled() {
        return empDisabledTicks > 0;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LightFixtureBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || !(state.getBlock() instanceof LightFixtureBlock block)) {
            return;
        }
        be.tickServer(serverLevel, pos, state, block.kind());
    }

    private void tickServer(ServerLevel level, BlockPos pos, BlockState state, LightFixtureBlock.Kind kind) {
        boolean emp = empDisabledTicks > 0;
        if (emp) {
            empDisabledTicks--;
            buffer.amount = 0L;
        }

        boolean shouldLight;
        if (kind == LightFixtureBlock.Kind.EMERGENCY) {
            if (emp) {
                shouldLight = true; // Auto-ignite red emergency light during EMP blackout
            } else if (buffer.amount >= 2L) {
                buffer.amount -= DRAW_PER_TICK;
                shouldLight = false; // Grid power healthy -> standby charging
            } else {
                buffer.amount = 0L;
                shouldLight = true; // Grid power lost -> auto-ignite dim red backup light
            }
        } else {
            if (emp) {
                shouldLight = false;
            } else if (buffer.amount >= DRAW_PER_TICK) {
                buffer.amount -= DRAW_PER_TICK;
                shouldLight = true;
            } else {
                shouldLight = false;
            }
        }

        if (state.hasProperty(LightFixtureBlock.LIT) && state.getValue(LightFixtureBlock.LIT) != shouldLight) {
            level.setBlock(pos, state.setValue(LightFixtureBlock.LIT, shouldLight), Block.UPDATE_ALL);
        }
    }

    @Override
    public Role powerRole() {
        return Role.CONSUMER;
    }

    @Override
    public long generationPerTick() {
        return 0L;
    }

    @Override
    public long powerStored() {
        return buffer.amount;
    }

    @Override
    public long powerCapacity() {
        return BUFFER_CAPACITY;
    }

    @Override
    public String powerStatusDetail() {
        BlockState st = getBlockState();
        boolean lit = st.hasProperty(LightFixtureBlock.LIT) && st.getValue(LightFixtureBlock.LIT);
        if (st.getBlock() instanceof LightFixtureBlock lb && lb.kind() == LightFixtureBlock.Kind.EMERGENCY) {
            return lit ? "EMERG RED ON" : "STANDBY";
        }
        return lit ? "-1 E/t ON" : "OFF";
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putLong("Energy", buffer.amount);
        out.putInt("Emp", empDisabledTicks);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        buffer.amount = Math.max(0L, Math.min(BUFFER_CAPACITY, in.getLongOr("Energy", 0L)));
        empDisabledTicks = Math.max(0, in.getIntOr("Emp", 0));
    }
}
