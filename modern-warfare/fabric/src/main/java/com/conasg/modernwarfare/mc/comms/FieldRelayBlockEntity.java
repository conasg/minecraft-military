package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.comms.CommsNode;
import com.conasg.modernwarfare.core.comms.FieldPower;
import com.conasg.modernwarfare.core.comms.SolarBatteryCell;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Deployable tactical VHF/UHF radio &amp; drone relay mast powered by the shared
 * {@link SolarBatteryCell} (~25 min dark runtime, solar daylight recharge, cave drain).
 */
public class FieldRelayBlockEntity extends WireTerminalBlockEntity {

    public static final double RELAY_RANGE = CommsNode.NodeKind.FIELD_RELAY.defaultRange();
    private static final int TICK_STEP = 10;
    private static final int REMEMBER_INTERVAL = 40;
    /** Longer than this between ticks means it was unloaded. */
    private static final long GAP_TICKS = 40;

    private final SolarBatteryCell battery = new SolarBatteryCell();
    private int tickCounter;
    /** Game time the battery's charge belongs to, or -1 for a relay just placed. */
    private long asOf = -1;
    private boolean openSky;
    private int empDisabledTicks;
    private boolean chargingSolar;
    private int clientPercent = 100;
    private boolean clientOperational = true;

    public FieldRelayBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.FIELD_RELAY_BE, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, FieldRelayBlockEntity be) {
        if (level instanceof ServerLevel server) {
            be.tickServer(server);
        }
    }

    private void tickServer(ServerLevel level) {
        if (++tickCounter % TICK_STEP != 0) {
            return;
        }
        if (empDisabledTicks > 0) {
            empDisabledTicks = Math.max(0, empDisabledTicks - TICK_STEP);
        }
        long now = level.getGameTime();
        if (asOf >= 0 && now - asOf > GAP_TICKS) {
            battery.setCharge(power(asOf).chargeAt(now, level.getDefaultClockTime()));
        }
        asOf = now;
        openSky = level.dimensionType().hasSkyLight() && level.canSeeSky(getBlockPos().above());
        double solar = computeSolarFactor(level, getBlockPos());
        chargingSolar = solar > 0.25;
        boolean wasOp = isOperational();
        int prevPct = battery.percent();
        battery.tick(solar, empDisabledTicks <= 0, TICK_STEP);
        boolean nowOp = isOperational();
        int nowPct = battery.percent();
        if (wasOp != nowOp || Math.abs(nowPct - prevPct) >= 2) {
            setChangedAndSync();
        }
        if (tickCounter % REMEMBER_INTERVAL == 0 || tickCounter == TICK_STEP) {
            setChanged();
            RadioRegistry.get(level).put(new RadioRegistry.Relay(getBlockPos().immutable(), teamId(), power(now),
                    nowOp, CommsWorldRegistry.sampleOverburden(level, getBlockPos().above())));
        }
    }

    private FieldPower power(long at) {
        return new FieldPower(battery.charge(), at, openSky ? 1.0 : 0.0, SolarBatteryCell.DEFAULT_DRAW_PER_TICK);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) {
            RadioRegistry.get(server).removeRelay(pos);
        }
    }

    public static double computeSolarFactor(ServerLevel level, BlockPos pos) {
        BlockPos top = pos.above();
        if (!level.dimensionType().hasSkyLight() || !level.canSeeSky(top)) {
            return 0.0;
        }
        int effectiveSky = Math.max(0, level.getBrightness(LightLayer.SKY, top) - level.getSkyDarken());
        if (effectiveSky <= 4) {
            return 0.0;
        }
        double factor = (effectiveSky - 4) / 11.0;
        if (level.isThundering()) {
            factor *= 0.25;
        } else if (level.isRaining()) {
            factor *= 0.55;
        }
        return factor;
    }

    public boolean isOperational() {
        if (DimensionInterference.isScrambled(level)) {
            return false;
        }
        return (level != null && level.isClientSide())
                ? clientOperational
                : (empDisabledTicks <= 0 && battery.isPowered());
    }

    public int batteryPercent() {
        return (level != null && level.isClientSide()) ? clientPercent : battery.percent();
    }

    public double batteryCharge() {
        return battery.charge();
    }

    public void setBatteryCharge(double charge) {
        battery.setCharge(charge);
        setChangedAndSync();
    }

    public boolean isChargingSolar() {
        return chargingSolar;
    }

    public void applyEmpDisable(int ticks) {
        empDisabledTicks = Math.max(empDisabledTicks, ticks);
        battery.setCharge(battery.charge() * 0.25);
        setChangedAndSync();
    }

    @Override
    public String networkDeviceType() {
        return "FIELD RELAY";
    }

    @Override
    public DeviceStatus networkStatus() {
        if (DimensionInterference.isScrambled(level) || empDisabledTicks > 0) {
            return DeviceStatus.JAMMED;
        }
        return isOperational() ? DeviceStatus.ONLINE : DeviceStatus.LOW_POWER;
    }

    @Override
    public String networkStatusDetail() {
        if (DimensionInterference.isScrambled(level)) {
            return "SCRAMBLED";
        }
        return batteryPercent() + "%" + (chargingSolar ? " SOL" : " BAT");
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level != null && !level.isClientSide()) {
            CommsWorldRegistry.registerRelay(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        CommsWorldRegistry.unregisterRelay(this);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putDouble("BatteryCharge", battery.charge());
        out.putLong("BatteryAsOf", asOf);
        out.putBoolean("OpenSky", openSky);
        if (empDisabledTicks > 0) {
            out.putInt("EmpTicks", empDisabledTicks);
        }
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        battery.setCharge(in.getDoubleOr("BatteryCharge", SolarBatteryCell.DEFAULT_CAPACITY));
        asOf = in.getLongOr("BatteryAsOf", -1L);
        openSky = in.getBooleanOr("OpenSky", false);
        empDisabledTicks = in.getIntOr("EmpTicks", 0);
        clientPercent = in.getIntOr("ClientPct", battery.percent());
        clientOperational = in.getBooleanOr("ClientOp", battery.isPowered());
        chargingSolar = in.getBooleanOr("ClientSol", false);
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        out.putInt("ClientPct", battery.percent());
        out.putBoolean("ClientOp", isOperational());
        out.putBoolean("ClientSol", chargingSolar);
    }
}
