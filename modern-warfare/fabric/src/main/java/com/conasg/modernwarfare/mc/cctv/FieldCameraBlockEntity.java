package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernwarfare.core.comms.FieldPower;
import com.conasg.modernwarfare.core.comms.SolarBatteryCell;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsWorldRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

/**
 * A camera on its own battery. It sips power until someone watches it. The land around it is mostly not
 * loaded, so on waking it first makes up for the time it missed. Like a field relay it always lives on its
 * battery, whether or not the server makes wired machines need power.
 */
public class FieldCameraBlockEntity extends SecurityCameraBlockEntity {

    private static final double IDLE_DRAW = 0.15;
    private static final double WATCHED_DRAW = 1.0;
    private static final double THERMAL_DRAW = 0.5;
    /** Longer than this between ticks means it was unloaded. */
    private static final long GAP_TICKS = 40;
    private static final int SKY_DARKEST = 11;

    private double charge = FieldPower.CAPACITY;
    /** Game time {@link #charge} belongs to, or -1 for a camera just placed. */
    private long asOf = -1;
    private boolean solar;
    private double overburden;
    private double sunlight;

    public FieldCameraBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.FIELD_CAMERA_BE, pos, state);
    }

    public double charge() {
        return charge;
    }

    public void setCharge(double held) {
        charge = Double.isFinite(held) ? Math.clamp(held, 0.0, FieldPower.CAPACITY) : 0.0;
        asOf = -1;
        setChanged();
    }

    public boolean hasSolar() {
        return solar;
    }

    /** How much open sky its panel sees, 0 to 1. Leaves let most of it through. */
    double sunlight() {
        return sunlight;
    }

    /** @return false if it already has a panel */
    boolean fitSolar() {
        if (solar) {
            return false;
        }
        solar = true;
        if (level instanceof ServerLevel server) {
            sampleSurroundings(server);
        }
        publish();
        return true;
    }

    @Override
    ItemStack removeModule() {
        ItemStack thermal = super.removeModule();
        if (!thermal.isEmpty() || !solar) {
            return thermal;
        }
        solar = false;
        sunlight = 0;
        publish();
        return new ItemStack(ModernEngineeringRegistries.SOLAR_PANEL_ITEM);
    }

    private void sampleSurroundings(ServerLevel server) {
        BlockPos pos = getBlockPos();
        overburden = CommsWorldRegistry.sampleOverburden(server, pos);
        int sky = server.dimensionType().hasSkyLight() ? server.getBrightness(LightLayer.SKY, pos) : 0;
        sunlight = solar ? Math.clamp((sky - 4) / (double) SKY_DARKEST, 0.0, 1.0) : 0.0;
    }

    @Override
    protected boolean drawPower(ServerLevel server, BlockPos pos, boolean check) {
        long now = server.getGameTime();
        if (asOf >= 0 && now - asOf > GAP_TICKS) {
            charge = power(asOf).chargeAt(now, server.getDefaultClockTime());
            check = true;
        }
        asOf = now;
        if (check) {
            sampleSurroundings(server);
            register(server);
            setChanged();
        }
        double sun = sunlight * (1.0 - server.getSkyDarken() / (double) SKY_DARKEST);
        charge += sun * SolarBatteryCell.DEFAULT_SOLAR_CHARGE_PER_TICK;
        charge += takeFromCable(FieldPower.CAPACITY - charge);
        if (isPowered()) {
            charge -= !FeedSessions.isWatched(server, pos) ? IDLE_DRAW
                    : WATCHED_DRAW + (optics() == CameraRegistry.Optics.THERMAL_ON ? THERMAL_DRAW : 0.0);
        }
        charge = Math.clamp(charge, 0.0, FieldPower.CAPACITY);
        return FieldPower.runs(charge, isPowered());
    }

    private FieldPower power(long at) {
        return new FieldPower(charge, at, sunlight, IDLE_DRAW);
    }

    @Override
    public void applyEmpDisable(int ticks) {
        charge *= 0.25;
        super.applyEmpDisable(ticks);
    }

    @Nullable
    @Override
    protected CameraRegistry.Field fieldKit(ServerLevel server) {
        return new CameraRegistry.Field(power(asOf >= 0 ? asOf : server.getGameTime()), overburden);
    }

    @Override
    public String networkDeviceType() {
        return "FIELD CAMERA";
    }

    @Override
    public String networkStatusDetail() {
        return Math.round(charge / FieldPower.CAPACITY * 100.0) + "%";
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putDouble("Charge", charge);
        out.putLong("ChargeAsOf", asOf);
        out.putBoolean("Solar", solar);
        out.putDouble("Sunlight", sunlight);
        out.putDouble("Overburden", overburden);
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        out.putBoolean("Solar", solar);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        charge = in.getDoubleOr("Charge", FieldPower.CAPACITY);
        asOf = in.getLongOr("ChargeAsOf", -1L);
        solar = in.getBooleanOr("Solar", false);
        sunlight = in.getDoubleOr("Sunlight", 0.0);
        overburden = in.getDoubleOr("Overburden", 0.0);
    }
}
