package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.EnergyStorage;

/** A placed security camera: its name, group, aim and power. Keeps {@link CameraRegistry} up to date. */
public class SecurityCameraBlockEntity extends WireTerminalBlockEntity {

    public static final int MAX_NAME = 16;
    private static final long CAPACITY = 1_200L;
    private static final long DRAW_PER_TICK = 1L;
    private static final int CHECK_INTERVAL = 10;

    private static final class Energy extends ThrottledEnergyStorage {
        Energy(SecurityCameraBlockEntity owner) {
            super(owner, CAPACITY, 64L, 0L);
        }

        boolean consume() {
            if (amount < DRAW_PER_TICK) {
                return false;
            }
            amount -= DRAW_PER_TICK;
            markEnergyChanged();
            return true;
        }
    }

    private final Energy energy = new Energy(this);
    private String group = "";
    private float yaw;
    private float pitch;
    private boolean powered = true;
    private int empTicks;

    public SecurityCameraBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.SECURITY_CAMERA_BE, pos, state);
    }

    public EnergyStorage energy() {
        return energy;
    }

    public String group() {
        return group;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public boolean isPowered() {
        return powered;
    }

    void aim(float newYaw, float newPitch) {
        yaw = Mth.wrapDegrees(newYaw);
        pitch = Mth.clamp(newPitch, -90f, 90f);
        publish();
    }

    /** Names a camera just placed. An empty name gives it the next free number. */
    void nameNew(String name) {
        String wanted = name.trim();
        if (wanted.isEmpty() && level instanceof ServerLevel server) {
            wanted = CameraRegistry.get(server).freshName(teamId());
        }
        setCallsign(wanted);
        publish();
    }

    public void rename(String name, String newGroup) {
        group = newGroup.trim();
        if (group.length() > MAX_NAME) {
            group = group.substring(0, MAX_NAME).trim();
        }
        if (!name.isBlank()) {
            setCallsign(name);
        }
        publish();
    }

    public void applyEmpDisable(int ticks) {
        empTicks = Math.max(empTicks, ticks);
        energy.setStored(0L);
        setPowered(false);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SecurityCameraBlockEntity camera) {
        if (level instanceof ServerLevel server) {
            camera.tick(server, pos, state);
        }
    }

    private void tick(ServerLevel level, BlockPos pos, BlockState state) {
        boolean check = (level.getGameTime() + pos.asLong()) % CHECK_INTERVAL == 0;
        // Large blasts remove blocks without telling their neighbours.
        if (check && !state.canSurvive(level, pos)) {
            level.destroyBlock(pos, true);
            return;
        }
        if (empTicks > 0) {
            empTicks--;
            if (empTicks % 12 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5,
                        pos.getZ() + 0.5, 2, 0.15, 0.15, 0.15, 0.02);
            }
            return;
        }
        boolean fed = !ModernWarfareConfig.requirePower() || energy.consume();
        if (fed) {
            setPowered(true);
        } else if (check) {
            setPowered(isSupplyOutOfSight(level, pos));
        }
        if (check && CameraRegistry.get(level).at(pos) == null) {
            publish();
        }
    }

    /**
     * A watched camera can be loaded while the generator feeding it is not. Its power line then ends in land
     * that is not running, which says nothing about whether the power is on.
     */
    private static boolean isSupplyOutOfSight(ServerLevel level, BlockPos pos) {
        for (BlockPos node : EngineeringNetworkApi.reachablePowerNodes(level, pos)) {
            if (!level.isLoaded(node)) {
                return true;
            }
        }
        return false;
    }

    private void setPowered(boolean now) {
        if (powered != now) {
            powered = now;
            publish();
        }
    }

    private void publish() {
        setChangedAndSync();
        if (level instanceof ServerLevel server && !isRemoved()) {
            CameraRegistry.get(server).put(new CameraRegistry.Entry(getBlockPos().immutable(), callsign(), group,
                    teamId(), yaw, pitch, powered));
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) {
            CameraRegistry.get(server).remove(pos);
        }
    }

    @Override
    public String networkDeviceType() {
        return "CAMERA";
    }

    @Override
    public DeviceStatus networkStatus() {
        return empTicks > 0 ? DeviceStatus.JAMMED : powered ? DeviceStatus.ONLINE : DeviceStatus.LOW_POWER;
    }

    @Override
    public String networkStatusDetail() {
        return group;
    }

    private void write(ValueOutput out) {
        out.putString("Group", group);
        out.putFloat("Yaw", yaw);
        out.putFloat("Pitch", pitch);
        out.putBoolean("Powered", powered);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        write(out);
        out.putLong("Energy", energy.getAmount());
        out.putInt("Emp", empTicks);
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        write(out);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        group = in.getStringOr("Group", "");
        yaw = in.getFloatOr("Yaw", 0f);
        pitch = in.getFloatOr("Pitch", 0f);
        powered = in.getBooleanOr("Powered", true);
        energy.setStored(in.getLongOr("Energy", 0L));
        empTicks = in.getIntOr("Emp", 0);
    }
}
