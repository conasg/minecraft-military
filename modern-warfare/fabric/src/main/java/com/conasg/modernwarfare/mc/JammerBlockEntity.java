package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.modernwarfare.mc.wiring.RadarLinks;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Electronic Warfare (EW) Point-Defence EM Jammer.
 *
 * <p>Controlled from the Air Defence Monitor ({@code ECM ON/OFF} + per-site {@code AUTO/MAN/OFF}).
 * Emits a {@value #RANGE}-block electromagnetic jamming bubble that probabilistically disrupts
 * hostile <b>cruise missiles</b> and <b>all UAV types</b> (FPV & OWA), while leaving ballistic
 * missiles unaffected. ECCM-hardened airframes reject ~85% of jamming attempts.
 */
public class JammerBlockEntity extends WireTerminalBlockEntity {

    public static final double RANGE = 96.0;
    public static final int ENERGY_PER_TICK = 25;
    private static final int RELINK_INTERVAL = 20;
    private static final int ROLL_INTERVAL_TICKS = 10;

    private static final Set<JammerBlockEntity> ACTIVE =
            Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Set<JammerBlockEntity> CLIENT_ACTIVE =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

    private final RadarLinks radarLinks;
    private LayerMode siteMode = LayerMode.AUTO;
    private boolean emitting;
    private int jamCount;
    private int tickCounter;
    private int empDisabledTicks;

    public JammerBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.JAMMER_BE, pos, state);
        this.radarLinks = new RadarLinks(this, RELINK_INTERVAL, true, this::setChanged);
    }

    public static List<JammerBlockEntity> activeJammers() {
        return List.copyOf(ACTIVE);
    }

    @Override
    public String networkDeviceType() {
        return "EW JAMMER";
    }

    @Override
    public com.conasg.modernengineering.api.DeviceStatus networkStatus() {
        if (empDisabledTicks > 0) {
            return com.conasg.modernengineering.api.DeviceStatus.JAMMED;
        }
        if (siteMode == LayerMode.OFF) {
            return com.conasg.modernengineering.api.DeviceStatus.OFFLINE;
        }
        return com.conasg.modernengineering.api.DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        if (empDisabledTicks > 0) {
            return "EMP DISABLED";
        }
        return (emitting ? "EMITTING" : "STANDBY") + "  " + siteMode.shortLabel();
    }

    public void applyEmpDisable(int ticks) {
        if (ticks > 0) {
            empDisabledTicks = Math.max(empDisabledTicks, ticks);
        }
    }

    public boolean isEmpDisabled() {
        return empDisabledTicks > 0;
    }

    public static List<JammerBlockEntity> clientJammers() {
        return List.copyOf(CLIENT_ACTIVE);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, JammerBlockEntity be) {
        if (level instanceof ServerLevel server) {
            com.conasg.modernwarfare.mc.radar.SiteMemory.note(server, pos, RANGE);
            be.tickServer(server);
        }
    }

    private void tickServer(ServerLevel level) {
        if (DimensionInterference.isScrambled(level)) {
            if (emitting) {
                emitting = false;
                sendVisualUpdate(level);
            }
            return;
        }
        if (empDisabledTicks > 0) {
            empDisabledTicks--;
            if (empDisabledTicks % 10 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        getBlockPos().getX() + 0.5, getBlockPos().getY() + 1.0, getBlockPos().getZ() + 0.5,
                        4, 0.35, 0.25, 0.35, 0.04);
            }
            if (emitting) {
                emitting = false;
                sendVisualUpdate(level);
            }
            return;
        }
        List<RadarBlockEntity> radars = radarLinks.tickAndResolve(level);
        boolean allowed = shouldEmit(radars);
        if (allowed && ModernWarfareConfig.requirePower() && !radars.isEmpty()) {
            allowed = radars.getFirst().drainEnergy(ENERGY_PER_TICK);
        }
        if (emitting != allowed) {
            emitting = allowed;
            sendVisualUpdate(level);
        }
        if (!emitting) {
            return;
        }

        tickCounter++;
        Vec3 origin = Vec3.atCenterOf(getBlockPos()).add(0.0, 0.85, 0.0);
        if (tickCounter % 8 == 0) {
            level.sendParticles(ParticleTypes.WITCH, origin.x, origin.y + 0.35, origin.z,
                    2, 0.35, 0.2, 0.35, 0.01);
        }

        AABB bubble = new AABB(getBlockPos()).inflate(RANGE);
        boolean rollTick = (tickCounter % ROLL_INTERVAL_TICKS) == 0;

        // 1. Jam hostile FPV Drones inside the bubble
        for (DroneEntity drone : level.getEntitiesOfClass(DroneEntity.class, bubble,
                d -> d.isAlive() && !d.isRemoved() && d.isFlying() && !d.hasLostLink() && !d.isCrippled())) {
            if (isFriendlyToNetwork(radars, drone.iffCode())) {
                continue;
            }
            double dist = origin.distanceTo(drone.position());
            if (dist > RANGE) {
                continue;
            }
            double intensity = Math.max(0.18, 1.0 - dist / RANGE);
            double ewRes = drone.ewResistance();
            // Continuously degrade FPV radio/SATCOM link quality (visible static on operator's HUD)
            float interference = (float) (intensity * (0.88 * (1.0 - ewRes) + 0.08 * ewRes));
            drone.applyJamInterference(interference);

            if (rollTick) {
                double baseChance = 0.24 * intensity;
                double effectiveChance = baseChance * (1.0 - ewRes);
                if (level.getRandom().nextDouble() < effectiveChance) {
                    drone.loseLink();
                    jamCount++;
                    setChanged();
                    level.sendParticles(ParticleTypes.WITCH,
                            drone.getX(), drone.getY() + 0.2, drone.getZ(), 8, 0.3, 0.3, 0.3, 0.05);
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                            drone.getX(), drone.getY() + 0.2, drone.getZ(), 10, 0.4, 0.4, 0.4, 0.10);
                }
            }
        }

        if (!rollTick) {
            return;
        }

        // 2. Jam hostile Cruise Missiles & OWA Strike Drones (NEVER Ballistic Missiles, NEVER Interceptors)
        for (CruiseMissileEntity missile : level.getEntitiesOfClass(CruiseMissileEntity.class, bubble,
                m -> m.isAlive() && !m.isRemoved() && !m.isInterceptor()
                        && !(m instanceof BallisticMissileEntity)
                        && !m.isCrippled() && !m.isJamSpoofed())) {
            if (isFriendlyToNetwork(radars, missile.iffCode())) {
                continue;
            }
            double dist = origin.distanceTo(missile.position());
            if (dist > RANGE) {
                continue;
            }
            double intensity = Math.max(0.15, 1.0 - dist / RANGE);
            boolean isOwa = missile instanceof OwaDroneEntity;
            double baseChance = (isOwa ? 0.24 : 0.16) * intensity;
            double ewRes = missile.munitionConfig().ewResistance();
            double effectiveChance = baseChance * (1.0 - ewRes);
            if (level.getRandom().nextDouble() < effectiveChance) {
                boolean hardKill = level.getRandom().nextDouble() < 0.45;
                if (missile.applyJamDisruption(level, hardKill)) {
                    jamCount++;
                    setChanged();
                }
            }
        }
    }

    private boolean shouldEmit(List<RadarBlockEntity> radars) {
        if (siteMode == LayerMode.OFF) {
            return false;
        }
        if (radars.isEmpty()) {
            // Standalone powered jammer can still emit in AUTO/MANUAL if no radar is linked
            return siteMode == LayerMode.AUTO;
        }
        RadarBlockEntity primary = radars.getFirst();
        if (primary.doctrine() == FireDoctrine.HOLD || !primary.jammerEnabled()) {
            return false;
        }
        return true;
    }

    private static boolean isFriendlyToNetwork(List<RadarBlockEntity> radars, String entityIff) {
        if (entityIff == null || entityIff.isEmpty()) {
            return false;
        }
        for (RadarBlockEntity radar : radars) {
            if (!radar.iffCode().isEmpty() && radar.iffCode().equals(entityIff)) {
                return true;
            }
        }
        return false;
    }

    private void sendVisualUpdate(ServerLevel level) {
        BlockState state = getBlockState();
        level.sendBlockUpdated(getBlockPos(), state, state, Block.UPDATE_CLIENTS);
    }

    public boolean isEmitting() {
        return emitting;
    }

    public int jamCount() {
        return jamCount;
    }

    public LayerMode siteMode() {
        return siteMode;
    }

    public void setSiteMode(LayerMode mode) {
        this.siteMode = mode != null ? mode : LayerMode.AUTO;
        setChangedAndSync();
    }

    public boolean isLinkedTo(BlockPos radarPos) {
        return radarLinks.contains(radarPos);
    }

    public void relinkRadar() {
        radarLinks.refresh();
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level != null) {
            if (level.isClientSide()) {
                CLIENT_ACTIVE.add(this);
            } else {
                ACTIVE.add(this);
            }
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        ACTIVE.remove(this);
        CLIENT_ACTIVE.remove(this);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        radarLinks.save(out);
        out.putString("SiteMode", siteMode.id());
        out.putInt("JamCount", jamCount);
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        out.putString("SiteMode", siteMode.id());
        out.putBoolean("Emitting", emitting);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        radarLinks.load(in);
        siteMode = LayerMode.byId(in.getStringOr("SiteMode", LayerMode.AUTO.id()));
        jamCount = in.getIntOr("JamCount", jamCount);
        emitting = in.getBooleanOr("Emitting", false);
    }
}
