package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.sensing.Radar;
import com.conasg.modernwarfare.core.sensing.RadarSensor;
import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.core.sensing.TrackStore;
import com.conasg.modernwarfare.mc.radar.ActiveRadars;
import com.conasg.modernwarfare.mc.radar.Emitters;
import com.conasg.modernwarfare.mc.radar.RadarMemory;
import com.conasg.modernwarfare.core.sensing.Emission;
import com.conasg.modernwarfare.mc.radar.LevelLineOfSight;
import com.conasg.modernwarfare.mc.radar.RadarControlState;
import com.conasg.modernwarfare.mc.radar.RadarPicture;
import com.conasg.modernwarfare.mc.radar.RadarSpec;
import com.conasg.modernwarfare.mc.radar.RadarWorldContacts;
import com.conasg.modernwarfare.mc.radar.ScopeBlip;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import team.reborn.energy.api.EnergyStorage;

import java.util.Collection;
import java.util.List;

/** Drives the pure-Java {@link Radar} from the world, managing tracks, IFF, energy, and client scope snapshots. */
public class RadarBlockEntity extends WireTerminalBlockEntity implements com.conasg.modernengineering.api.PowerTelemetry {

    private static final double TICK_SECONDS = 1.0 / 20.0;
    /** Ticks between listening, and between noting down that it is on. */
    private static final int LISTENS = 10;
    private static final int REMEMBERS = 20;
    private static final int ENERGY_CAPACITY = 100_000;
    private static final int ENERGY_RECEIVE = 4096;

    private final Radar radar;
    private final RadarPicture picture = new RadarPicture(this);
    private int syncCounter;
    private int empDisabledTicks;
    private List<Emitters.Emitter> audible = List.of();
    private final RadarControlState controls =
            new RadarControlState(ENERGY_CAPACITY, ENERGY_RECEIVE, this::setChanged);
    private final RadarSpec spec;

    public RadarBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.spec = state.getBlock() instanceof RadarBlock rb ? rb.spec() : RadarSpec.SHORT;
        double floor = pos.getY();
        double boresight = spec.directional() && state.getBlock() instanceof ArrayRadarBlock
                ? ArrayRadarBlock.boresight(state) : 0.0;
        this.radar = new Radar(
                new RadarSensor(spec.range(), spec.beamHalfWidthRad(), spec.sweepRateRadPerSec(),
                        floor, true, boresight),
                new TrackStore(6.0, 0.15));
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RadarBlockEntity be) {
        if (level instanceof ServerLevel server) {
            be.tickServer(server);
        }
    }

    private void tickServer(ServerLevel level) {
        if (level.getGameTime() % REMEMBERS == 0) {
            if (isEmitting()) {
                RadarMemory.get(level).put(getBlockPos(), spec.range(), facing(), beamWidth(), iffCode());
            } else {
                RadarMemory.get(level).remove(getBlockPos());
            }
        }
        if (level.getGameTime() % LISTENS == 0) {
            audible = isListening() ? Emitters.heardFrom(level, RadarMemory.dish(getBlockPos())) : List.of();
        }
        if (DimensionInterference.isScrambled(level)) {
            goDark(level);
            return;
        }
        if (empDisabledTicks > 0) {
            empDisabledTicks--;
            if (empDisabledTicks % 10 == 0) {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK,
                        getBlockPos().getX() + 0.5, getBlockPos().getY() + 1.1, getBlockPos().getZ() + 0.5,
                        4, 0.35, 0.25, 0.35, 0.04);
            }
            goDark(level);
            return;
        }
        if (!controls.beginSweep(ModernWarfareConfig.requirePower(), spec.upkeepFePerTick())) {
            goDark(level);
            return;
        }

        net.minecraft.world.phys.Vec3 dish = net.minecraft.world.phys.Vec3.atCenterOf(getBlockPos()).add(0, 1.0, 0);
        radar.tick(com.conasg.modernwarfare.mc.flight.Conv.core(dish),
                RadarWorldContacts.collect(level, getBlockPos(), spec, controls.categoryMask()),
                new LevelLineOfSight(level), TICK_SECONDS);
        picture.update(level, radar.tracks(), iffCode());

        if (++syncCounter % 5 == 0) {
            picture.snapshot(level, radar.tracks(), spec.range());
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Whether it is on, so that others can hear it. */
    public boolean isEmitting() {
        return !isRemoved() && operational();
    }

    /** It listens with its dish even while it is silent, as long as it has any power. */
    private boolean isListening() {
        return empDisabledTicks <= 0 && !DimensionInterference.isScrambled(level) && (!ModernWarfareConfig.requirePower() || energyStored() > 0);
    }

    private double facing() {
        return spec.directional() ? Math.toRadians(180 - boresightDeg()) : 0;
    }

    private double beamWidth() {
        return spec.directional() ? spec.beamHalfWidthRad() : Math.PI;
    }

    public Emission emission() {
        double facing = facing();
        return new Emission(RadarMemory.dish(getBlockPos()), spec.range(), new com.conasg.modernwarfare.core.math.Vec3(Math.sin(facing), 0, Math.cos(facing)), beamWidth());
    }

    /** The radars it hears at the moment, its own among them. */
    public List<Emitters.Emitter> audible() {
        return audible;
    }

    public boolean isFriendly(int trackId) {
        return picture.isFriendly(trackId);
    }

    @Override
    public String networkDeviceType() {
        return spec.directional() ? "PHASED ARRAY RADAR" : (spec.range() > 100.0 ? "MEDIUM RADAR" : "SHORT RADAR");
    }

    @Override
    public com.conasg.modernengineering.api.DeviceStatus networkStatus() {
        if (DimensionInterference.isScrambled(level) || isEmpDisabled()) {
            return com.conasg.modernengineering.api.DeviceStatus.JAMMED;
        }
        if (!isActive()) {
            return com.conasg.modernengineering.api.DeviceStatus.OFFLINE;
        }
        if (ModernWarfareConfig.requirePower() && !isPowered()) {
            return com.conasg.modernengineering.api.DeviceStatus.LOW_POWER;
        }
        return com.conasg.modernengineering.api.DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        if (DimensionInterference.isScrambled(level)) {
            return "SCRAMBLED";
        }
        if (isEmpDisabled()) {
            return "EMP DISABLED";
        }
        if (!isActive()) {
            return "EMCON SILENT";
        }
        return "TRK:" + tracks().size() + "  " + (energyStored() / 1000) + "kE";
    }

    @Override
    public Role powerRole() {
        return Role.CONSUMER;
    }

    @Override
    public long consumptionPerTick() {
        return operational() && ModernWarfareConfig.requirePower() ? spec.upkeepFePerTick() : 0L;
    }

    @Override
    public long powerStored() {
        return energyStored();
    }

    @Override
    public long powerCapacity() {
        return ENERGY_CAPACITY;
    }

    @Override
    public String powerStatusDetail() {
        if (isEmpDisabled()) return "EMP FAULT";
        if (!isActive()) return "EMCON";
        long draw = consumptionPerTick();
        return draw > 0L ? ("-" + draw + " E/t") : (energyStored() / 1000 + "kE");
    }

    public String iffCode() {
        String explicit = controls.iffCode();
        return !explicit.isEmpty() ? explicit : teamId();
    }

    public void setIffCode(String code) {
        if (code != null && code.startsWith("t_")) {
            setTeamId(code);
            controls.setIffCode("");
        } else {
            controls.setIffCode(code);
        }
        setChangedAndSync();
    }

    private void goDark(ServerLevel level) {
        radar.clearTracks();
        picture.clear(level);
        if (++syncCounter % 5 == 0) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public int ammoLoaded() {
        return picture.ammoLoaded();
    }

    public int ammoCapacity() {
        return picture.ammoCapacity();
    }

    public Collection<Track> tracks() {
        return operational() ? radar.tracks() : List.of();
    }

    public boolean operational() {
        return !DimensionInterference.isScrambled(level) && empDisabledTicks <= 0 && controls.operational();
    }

    /** Temporarily knocks this radar offline due to an Overpressure EMP pulse. */
    public void applyEmpDisable(int ticks, int energyDrain) {
        if (ticks <= 0) {
            return;
        }
        empDisabledTicks = Math.max(empDisabledTicks, ticks);
        if (energyDrain > 0) {
            controls.drainEnergy(energyDrain);
        }
        radar.clearTracks();
        if (getLevel() instanceof ServerLevel sl) {
            picture.clear(sl);
            sl.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public boolean isEmpDisabled() {
        return empDisabledTicks > 0;
    }

    public EnergyStorage getEnergy() {
        return controls.energy();
    }

    public boolean drainEnergy(int amount) {
        return controls.drainEnergy(amount);
    }

    public int energyStored() {
        return controls.energyStored();
    }

    public int energyCapacity() {
        return ENERGY_CAPACITY;
    }

    public boolean isPowered() {
        return controls.powered();
    }

    public boolean requiresPower() {
        return controls.requiresPower();
    }

    public boolean isActive() {
        return controls.active();
    }

    public int categoryMask() {
        return controls.categoryMask();
    }

    public com.conasg.modernwarfare.mc.airdefense.FireDoctrine doctrine() {
        return controls.doctrine();
    }

    public com.conasg.modernwarfare.mc.airdefense.LayerMode samMode() {
        return controls.samMode();
    }

    public com.conasg.modernwarfare.mc.airdefense.LayerMode abmMode() {
        return controls.abmMode();
    }

    public com.conasg.modernwarfare.mc.airdefense.LayerMode laserMode() {
        return controls.laserMode();
    }

    public com.conasg.modernwarfare.mc.airdefense.LayerMode ciwsMode() {
        return controls.ciwsMode();
    }

    public boolean jammerEnabled() {
        return controls.jammerEnabled();
    }

    public void applyDoctrine(com.conasg.modernwarfare.mc.airdefense.FireDoctrine doctrine,
                              com.conasg.modernwarfare.mc.airdefense.LayerMode samMode,
                              com.conasg.modernwarfare.mc.airdefense.LayerMode abmMode,
                              com.conasg.modernwarfare.mc.airdefense.LayerMode laserMode,
                              com.conasg.modernwarfare.mc.airdefense.LayerMode ciwsMode,
                              boolean jammerEnabled) {
        controls.applyDoctrine(doctrine, samMode, abmMode, laserMode, ciwsMode, jammerEnabled);
        setChangedAndSync();
    }

    public WeaponPriority weaponPriority() {
        return controls.weaponPriority();
    }

    public void setWeaponPriority(WeaponPriority priority) {
        controls.setWeaponPriority(priority);
        setChangedAndSync();
    }

    public RadarSpec spec() {
        return spec;
    }

    /** Compass bearing (0° = North, clockwise) of a directional array radar's boresight. */
    public float boresightDeg() {
        if (!spec.directional() || !(getBlockState().getBlock() instanceof ArrayRadarBlock)) {
            return 0f;
        }
        // Core boresight is atan2(dx, dz) where +Z=0; convert to compass bearing clockwise from North (-Z).
        double coreRad = ArrayRadarBlock.boresight(getBlockState());
        double dx = Math.sin(coreRad);
        double dz = Math.cos(coreRad);
        return (float) ((Math.toDegrees(Math.atan2(dx, -dz)) + 360.0) % 360.0);
    }

    public void applyConfig(boolean active, int categoryMask) {
        boolean invalidateTracks = controls.applyConfig(active, categoryMask);
        if (level instanceof ServerLevel server && invalidateTracks) {
            radar.clearTracks();
            picture.clear(server);
        }
        setChangedAndSync();
    }

    public double azimuth() {
        return radar.sensor() instanceof RadarSensor r ? r.azimuth() : 0.0;
    }

    public List<ScopeBlip> scopeBlips() {
        return picture.blips();
    }

    public double range() {
        return spec.range();
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        picture.saveClientSnapshot(out);
        controls.save(out);
        controls.saveRuntime(out);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        controls.save(out);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        controls.load(in);
        // Client update packets also route through loadAdditional via ClientboundBlockEntityDataPacket.
        if (in.getInt("AmmoCapacity").isPresent() || in.read("Blips", ScopeBlip.CODEC.listOf()).isPresent()) {
            picture.loadClientSnapshot(in);
        }
        controls.loadRuntime(in);
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level != null && !level.isClientSide()) {
            ActiveRadars.add(this);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) { // broken, and not only unloaded
            RadarMemory.get(server).remove(pos);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        ActiveRadars.remove(this);
        if (level instanceof ServerLevel server) {
            picture.clear(server);
        }
    }
}
