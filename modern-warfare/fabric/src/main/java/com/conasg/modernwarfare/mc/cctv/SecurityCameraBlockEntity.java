package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import com.conasg.modernwarfare.core.cctv.CameraDrive;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.EnergyStorage;
import org.jetbrains.annotations.Nullable;

/** A placed security camera: its name, group, aim and power. Keeps {@link CameraRegistry} up to date. */
public class SecurityCameraBlockEntity extends WireTerminalBlockEntity {

    public static final int MAX_NAME = 16;
    private static final long CAPACITY = 1_200L;
    private static final long DRAW_PER_TICK = 1L;
    private static final int CHECK_INTERVAL = 10;
    private static final int HEAD_SYNC_INTERVAL = 2;
    private static final double HEAD_EASE = 14.0;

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
    private CameraDrive.Aim aim = new CameraDrive.Aim(0, 0, CameraDrive.WIDE_FOV);
    private CameraRegistry.Optics optics = CameraRegistry.Optics.DAYLIGHT;
    @Nullable
    private CameraDrive.Aim shownAim;
    private long shownAtNanos;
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

    public CameraDrive.Aim aim() {
        return aim;
    }

    /** Where to draw the head: it follows the real aim smoothly between updates from the server. */
    public CameraDrive.Aim shownAim(long nanos) {
        CameraDrive.Aim last = shownAim;
        double seconds = (nanos - shownAtNanos) / 1e9;
        shownAtNanos = nanos;
        shownAim = last == null ? aim : last.easedTo(aim, seconds * HEAD_EASE);
        return shownAim;
    }

    public CameraRegistry.Optics optics() {
        return optics;
    }

    public boolean isPowered() {
        return powered;
    }

    void aim(float newYaw, float newPitch) {
        aim = new CameraDrive.Aim(newYaw, newPitch, aim.fov());
        publish();
    }

    /** One step of a turn. Viewers get it at once; players near the camera see its head follow. */
    void turnTo(CameraDrive.Aim next) {
        aim = next;
        if (level instanceof ServerLevel server) {
            register(server);
            FeedSessions.refresh(server, getBlockPos());
            if (server.getGameTime() % HEAD_SYNC_INTERVAL == 0) {
                setChangedAndSync();
            }
        }
    }

    /** Shows players near the camera exactly where its head came to rest. */
    void showHead() {
        setChangedAndSync();
    }

    /** @return false if it already has one */
    boolean fitThermal() {
        if (optics.hasThermal()) {
            return false;
        }
        setOptics(CameraRegistry.Optics.THERMAL_OFF);
        return true;
    }

    /** Takes the thermal module out, or returns nothing if there is none. */
    ItemStack removeThermal() {
        if (!optics.hasThermal()) {
            return ItemStack.EMPTY;
        }
        setOptics(CameraRegistry.Optics.DAYLIGHT);
        return new ItemStack(ModernWarfareRegistries.MOD_THERMAL_OPTICS);
    }

    void toggleThermal() {
        if (optics.hasThermal()) {
            setOptics(optics == CameraRegistry.Optics.THERMAL_ON
                    ? CameraRegistry.Optics.THERMAL_OFF : CameraRegistry.Optics.THERMAL_ON);
        }
    }

    private void setOptics(CameraRegistry.Optics now) {
        optics = now;
        publish();
        if (level instanceof ServerLevel server) {
            FeedSessions.refresh(server, getBlockPos());
        }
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
            register(server);
        }
    }

    private void register(ServerLevel server) {
        CameraRegistry.get(server).put(new CameraRegistry.Entry(getBlockPos().immutable(), callsign(), group,
                teamId(), aim, powered, optics));
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) {
            Block.popResource(server, pos, removeThermal());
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
        out.putDouble("Yaw", aim.yaw());
        out.putDouble("Pitch", aim.pitch());
        out.putDouble("Fov", aim.fov());
        out.putString("Optics", optics.name());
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
        aim = new CameraDrive.Aim(in.getDoubleOr("Yaw", 0), in.getDoubleOr("Pitch", 0),
                in.getDoubleOr("Fov", CameraDrive.WIDE_FOV));
        optics = CameraRegistry.Optics.byName(in.getStringOr("Optics", ""));
        powered = in.getBooleanOr("Powered", true);
        energy.setStored(in.getLongOr("Energy", 0L));
        empTicks = in.getIntOr("Emp", 0);
    }
}
