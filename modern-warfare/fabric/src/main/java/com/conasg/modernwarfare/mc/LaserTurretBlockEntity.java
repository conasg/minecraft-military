package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.wiring.RadarLinks;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import com.conasg.overpressure.mc.api.OverpressureQueries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * High-Energy Laser (HEL) point-defence turret. Wired into the air-defence radar network, it tracks
 * incoming UAVs and cruise missiles inside its inner defensive bubble ({@value #RANGE} blocks),
 * enforces strict clear line-of-sight every tick, and continuously burns target airframe health
 * with visible thermal ablation and a synced glowing red beam.
 */
public class LaserTurretBlockEntity extends WireTerminalBlockEntity {

    /** Short point-defence engagement radius in blocks. */
    public static final double RANGE = 72.0;
    /** Continuous thermal damage applied per tick (10 HP/s: ~0.8s UAV kill, ~1.0s OWA, ~2.0s cruise). */
    public static final float DAMAGE_PER_TICK = 0.5f;
    /** Energy drawn per tick from the linked radar buffer while firing (when requirePower is on). */
    public static final int ENERGY_PER_TICK = 40;
    /** World offset from block origin to the optical emitter center inside the dome turret. */
    public static final Vec3 APERTURE_OFFSET = new Vec3(0.5, 1.02, 0.5);

    private static final int RELINK_INTERVAL = 20;
    private static final int MANUAL_LOCK_TIMEOUT = 100;
    private static final double MIN_ELEVATION_DELTA_Y = -8.0;
    /** Fast optical gimbal slew rate (~275°/s = 0.24 rad/tick) for crisp target acquisition. */
    private static final float SLEW_RAD_PER_TICK = 0.24f;
    /** Alignment cone (radians) required before energizing the high-energy laser beam. */
    private static final float ON_TARGET_CONE_RAD = (float) Math.toRadians(9.0);

    private static final Set<LaserTurretBlockEntity> ACTIVE =
            Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Set<LaserTurretBlockEntity> CLIENT_ACTIVE =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

    private final RadarLinks radarLinks;
    private LayerMode siteMode = LayerMode.AUTO;

    // Live engagement state (authoritative on server, synced to client for smooth turret & beam rendering)
    private boolean firing;
    private int activeTargetId = -1;
    private double beamEndX;
    private double beamEndY;
    private double beamEndZ;
    private float turretYawRad;
    private float turretPitchRad = 0.15f;
    private int manualTargetId = -1;
    private int manualLockTimer;
    private int fireTicks;
    private int killCount;
    private int empDisabledTicks;

    public LaserTurretBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.LASER_TURRET_BE, pos, state);
        this.radarLinks = new RadarLinks(this, RELINK_INTERVAL, true, this::setChanged);
    }

    public static List<LaserTurretBlockEntity> activeLasers() {
        return List.copyOf(ACTIVE);
    }

    @Override
    public String networkDeviceType() {
        return "HEL LASER";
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
        return firing ? "ENGAGING" : (siteMode.shortLabel() + "  KILLS:" + killCount);
    }

    public void applyEmpDisable(int ticks) {
        if (ticks > 0) {
            empDisabledTicks = Math.max(empDisabledTicks, ticks);
        }
    }

    public boolean isEmpDisabled() {
        return empDisabledTicks > 0;
    }

    public static List<LaserTurretBlockEntity> clientLasers() {
        return List.copyOf(CLIENT_ACTIVE);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LaserTurretBlockEntity be) {
        if (level instanceof ServerLevel server) {
            com.conasg.modernwarfare.mc.radar.SiteMemory.note(server, pos, RANGE);
            be.tickServer(server);
        }
    }

    private void tickServer(ServerLevel level) {
        if (DimensionInterference.isScrambled(level)) {
            stopFiring(level);
            return;
        }
        if (empDisabledTicks > 0) {
            empDisabledTicks--;
            if (empDisabledTicks % 10 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        getBlockPos().getX() + 0.5, getBlockPos().getY() + 1.0, getBlockPos().getZ() + 0.5,
                        4, 0.35, 0.25, 0.35, 0.04);
            }
            stopFiring(level);
            return;
        }
        List<RadarBlockEntity> radars = radarLinks.tickAndResolve(level);
        if (manualLockTimer > 0) {
            manualLockTimer--;
            if (manualLockTimer == 0) {
                manualTargetId = -1;
            }
        }
        if (radars.isEmpty()) {
            stopFiring(level);
            return;
        }

        Entity target = resolveTarget(level, radars);
        if (target == null) {
            stopFiring(level);
            return;
        }

        Vec3 origin = apertureWorldPos();
        Vec3 aim = targetAimPoint(target);
        double dx = aim.x - origin.x;
        double dy = aim.y - origin.y;
        double dz = aim.z - origin.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float desiredYaw = (float) Math.atan2(dx, dz);
        float desiredPitch = (float) Math.atan2(dy, Math.max(1.0E-4, horiz));

        slewAnglesToward(desiredYaw, desiredPitch, SLEW_RAD_PER_TICK);
        float postErr = angularError(turretYawRad, turretPitchRad, desiredYaw, desiredPitch);
        boolean onTarget = postErr <= ON_TARGET_CONE_RAD;

        if (!onTarget) {
            // Gimbal is still slewing onto the target — keep beam off until optically aligned.
            firing = false;
            activeTargetId = target.getId();
            beamEndX = aim.x;
            beamEndY = aim.y;
            beamEndZ = aim.z;
            fireTicks++;
            sendVisualUpdate(level);
            return;
        }

        RadarBlockEntity powerRadar = radars.getFirst();
        if (ModernWarfareConfig.requirePower() && !powerRadar.drainEnergy(ENERGY_PER_TICK)) {
            stopFiring(level);
            return;
        }

        boolean stateChanged = !firing || activeTargetId != target.getId();
        firing = true;
        activeTargetId = target.getId();
        beamEndX = aim.x;
        beamEndY = aim.y;
        beamEndZ = aim.z;
        fireTicks++;

        applyLaserDamage(level, target, aim);

        if (fireTicks % 5 == 1) {
            level.playSound(null, getBlockPos(), SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.35f, 1.95f);
            level.playSound(null, target.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.45f, 1.8f);
        }
        if (stateChanged || fireTicks % 2 == 0) {
            sendVisualUpdate(level);
        }
    }

    @Nullable
    private Entity resolveTarget(ServerLevel level, List<RadarBlockEntity> radars) {
        // 1. Explicit operator-designated target (works in WPN TIGHT & WPN FREE)
        if (manualTargetId >= 0 && allowsManualFire(radars, true)) {
            Entity manual = level.getEntity(manualTargetId);
            if (isValidLaserTarget(manual) && hasClearLineOfSight(level, manual)) {
                return manual;
            }
            if (manual == null || !manual.isAlive()) {
                manualTargetId = -1;
                manualLockTimer = 0;
            }
        }

        // 2. Automatic point-defence engagement (requires WPN FREE + LSR:AUTO + Site:AUTO)
        if (!allowsAutoFire(radars)) {
            return null;
        }

        // Sticky lock on current target if still tracked, valid, and in clear LOS
        if (activeTargetId >= 0) {
            Entity current = level.getEntity(activeTargetId);
            if (isValidLaserTarget(current) && isTrackedHostile(radars, current.getId())
                    && hasClearLineOfSight(level, current)) {
                return current;
            }
        }

        // Pick highest-priority visible threat: UAVs > OWA drones > Cruise missiles > other flyers, closest first
        Entity best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        Set<Integer> seen = new HashSet<>();
        Vec3 origin = apertureWorldPos();

        for (RadarBlockEntity radar : radars) {
            for (Track track : radar.tracks()) {
                int id = (int) track.id();
                if (id < 0 || !seen.add(id) || radar.isFriendly(id)) {
                    continue;
                }
                Entity candidate = level.getEntity(id);
                if (!isValidLaserTarget(candidate) || !hasClearLineOfSight(level, candidate)) {
                    continue;
                }
                double dist = origin.distanceTo(targetAimPoint(candidate));
                double weight = candidate instanceof DroneEntity ? 0.55
                        : candidate instanceof OwaDroneEntity ? 0.70
                        : candidate instanceof CruiseMissileEntity ? 1.0
                        : 1.35;
                double score = dist * weight;
                if (score < bestScore) {
                    bestScore = score;
                    best = candidate;
                }
            }
        }
        return best;
    }

    private void applyLaserDamage(ServerLevel level, Entity target, Vec3 aim) {
        double tumbleChance = ModernWarfareConfig.laserTumbleChance();
        boolean wasAlive = target.isAlive();
        boolean wasCrippled = isCrippled(target);

        if (target instanceof DroneEntity drone) {
            drone.applyPointDefenseDamage(level, DAMAGE_PER_TICK, tumbleChance);
        } else if (target instanceof CruiseMissileEntity missile) {
            missile.applyPointDefenseDamage(level, DAMAGE_PER_TICK, tumbleChance);
        } else if (target instanceof VehicleEntity vehicle) {
            vehicle.burn(level, apertureWorldPos(), DAMAGE_PER_TICK);
            level.sendParticles(ParticleTypes.SMOKE, aim.x, aim.y, aim.z, 2, 0.3, 0.3, 0.3, 0.02);
        } else if (target instanceof LivingEntity living) {
            living.setRemainingFireTicks(40);
            // Reset damageCooldownTime so continuous laser heating deals its full 10 HP/s burn to flyers
            living.damageCooldownTime = 0;
            living.hurtServer(level, level.damageSources().inFire(), DAMAGE_PER_TICK);
            level.sendParticles(ParticleTypes.FLAME, aim.x, aim.y, aim.z, 2, 0.2, 0.2, 0.2, 0.03);
            level.sendParticles(ParticleTypes.SMOKE, aim.x, aim.y, aim.z, 2, 0.2, 0.2, 0.2, 0.02);
        }

        if ((wasAlive && !target.isAlive()) || (!wasCrippled && isCrippled(target))) {
            killCount++;
            if (target.getId() == manualTargetId) {
                manualTargetId = -1;
                manualLockTimer = 0;
            }
        }
    }

    private void stopFiring(ServerLevel level) {
        if (firing || activeTargetId != -1) {
            firing = false;
            activeTargetId = -1;
            sendVisualUpdate(level);
        }
    }

    private void sendVisualUpdate(ServerLevel level) {
        BlockState state = getBlockState();
        level.sendBlockUpdated(getBlockPos(), state, state, Block.UPDATE_CLIENTS);
    }

    private void slewAnglesToward(float desiredYaw, float desiredPitch, float maxStepRad) {
        float dYaw = wrapRadians(desiredYaw - turretYawRad);
        float dPitch = desiredPitch - turretPitchRad;
        float dist = (float) Math.sqrt(dYaw * dYaw + dPitch * dPitch);
        if (dist <= maxStepRad || dist < 1.0E-5f) {
            this.turretYawRad = desiredYaw;
            this.turretPitchRad = desiredPitch;
        } else {
            float scale = maxStepRad / dist;
            this.turretYawRad = wrapRadians(turretYawRad + dYaw * scale);
            this.turretPitchRad = turretPitchRad + dPitch * scale;
        }
    }

    private static float angularError(float yawA, float pitchA, float yawB, float pitchB) {
        float dYaw = wrapRadians(yawB - yawA);
        float dPitch = pitchB - pitchA;
        return (float) Math.sqrt(dYaw * dYaw + dPitch * dPitch);
    }

    private static float wrapRadians(float rad) {
        float twoPi = (float) (Math.PI * 2.0);
        float r = rad % twoPi;
        if (r > Math.PI) {
            r -= twoPi;
        } else if (r < -Math.PI) {
            r += twoPi;
        }
        return r;
    }

    public Vec3 apertureWorldPos() {
        return Vec3.atLowerCornerOf(getBlockPos()).add(APERTURE_OFFSET);
    }

    public static Vec3 targetAimPoint(Entity target) {
        return target.getBoundingBox().getCenter();
    }

    /** Strict clear line-of-sight raycast from the optical dome to the target within {@link #RANGE}. */
    public boolean hasClearLineOfSight(ServerLevel level, Entity target) {
        Vec3 origin = apertureWorldPos();
        Vec3 aim = targetAimPoint(target);
        Vec3 delta = aim.subtract(origin);
        double distSq = delta.lengthSqr();
        if (distSq > RANGE * RANGE || distSq < 0.25 || delta.y < MIN_ELEVATION_DELTA_Y) {
            return false;
        }
        double dist = Math.sqrt(distSq);
        // Step just outside the turret's own 1x1x1 block so its pedestal never blocks the beam
        Vec3 rayStart = dist > 0.75 ? origin.add(delta.scale(0.65 / dist)) : origin;
        BlockHitResult hit = level.clip(new ClipContext(
                rayStart, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.MISS) {
            return false;
        }
        // Dense Overpressure tactical smoke & gas clouds scatter optical beams and break laser lock!
        return !OverpressureQueries.isSmokeOccluded(level, rayStart, aim);
    }

    /** Whether this laser would fire at it now: a proper target, in reach and in clear sight. */
    public boolean canHit(ServerLevel level, Entity target) {
        return isValidLaserTarget(target) && hasClearLineOfSight(level, target);
    }

    private static boolean isValidLaserTarget(@Nullable Entity entity) {
        if (entity == null || !entity.isAlive() || entity.isRemoved()) {
            return false;
        }
        if (entity instanceof BallisticMissileEntity) {
            return false;
        }
        if (entity instanceof CruiseMissileEntity missile) {
            return !missile.isInterceptor() && !missile.isCrippled();
        }
        if (entity instanceof DroneEntity drone) {
            return !drone.isCrippled();
        }
        if (entity instanceof VehicleEntity vehicle) {
            return vehicle.isWorthShootingDown();
        }
        return entity instanceof LivingEntity;
    }

    private static boolean isCrippled(Entity entity) {
        if (entity instanceof CruiseMissileEntity m) {
            return m.isCrippled();
        }
        if (entity instanceof DroneEntity d) {
            return d.isCrippled();
        }
        if (entity instanceof VehicleEntity vehicle) {
            return !vehicle.isWorthShootingDown();
        }
        return false;
    }

    private static boolean isTrackedHostile(List<RadarBlockEntity> radars, int entityId) {
        for (RadarBlockEntity radar : radars) {
            if (radar.isFriendly(entityId)) {
                return false;
            }
            for (Track t : radar.tracks()) {
                if ((int) t.id() == entityId) {
                    return true;
                }
            }
        }
        return false;
    }

    // --- Doctrine, manual console engagement, and Air Defence Monitor hooks ---

    public LayerMode siteMode() {
        return siteMode;
    }

    public void setSiteMode(LayerMode mode) {
        this.siteMode = mode != null ? mode : LayerMode.AUTO;
        setChangedAndSync();
    }

    public boolean allowsAutoFire(List<RadarBlockEntity> radars) {
        if (siteMode != LayerMode.AUTO || radars.isEmpty()) {
            return false;
        }
        RadarBlockEntity primary = radars.getFirst();
        return primary.doctrine() == FireDoctrine.FREE && primary.laserMode() == LayerMode.AUTO;
    }

    public boolean allowsManualFire(List<RadarBlockEntity> radars, boolean explicitSingleSite) {
        if (siteMode == LayerMode.OFF || radars.isEmpty()) {
            return false;
        }
        RadarBlockEntity primary = radars.getFirst();
        if (primary.doctrine() == FireDoctrine.HOLD) {
            return false;
        }
        return explicitSingleSite || primary.laserMode() != LayerMode.OFF;
    }

    /** Can this laser engage {@code trackId} right now? Returns distance score or +Infinity if out of range/LOS. */
    public double manualEngagementScore(ServerLevel level, List<RadarBlockEntity> radars,
                                        int trackId, boolean explicitSingleSite) {
        if (trackId < 0 || !allowsManualFire(radars, explicitSingleSite)) {
            return Double.POSITIVE_INFINITY;
        }
        Entity target = level.getEntity(trackId);
        if (!isValidLaserTarget(target) || !hasClearLineOfSight(level, target)) {
            return Double.POSITIVE_INFINITY;
        }
        return apertureWorldPos().distanceTo(targetAimPoint(target));
    }

    /** Operator command from Air Defence Monitor: assign this laser onto {@code trackId}. */
    public boolean engageTrackManually(ServerLevel level, List<RadarBlockEntity> radars,
                                       int trackId, boolean explicitSingleSite) {
        if (!Double.isFinite(manualEngagementScore(level, radars, trackId, explicitSingleSite))) {
            return false;
        }
        this.manualTargetId = trackId;
        this.manualLockTimer = MANUAL_LOCK_TIMEOUT;
        return true;
    }

    public boolean isLinkedTo(BlockPos radarPos) {
        return radarLinks.contains(radarPos);
    }

    public void relinkRadar() {
        radarLinks.refresh();
    }

    // --- Client render accessors ---

    public boolean isFiring() {
        return firing;
    }

    public int activeTargetId() {
        return activeTargetId;
    }

    public Vec3 beamEndFallback() {
        return new Vec3(beamEndX, beamEndY, beamEndZ);
    }

    public float turretYawRad() {
        return turretYawRad;
    }

    public float turretPitchRad() {
        return turretPitchRad;
    }

    public int killCount() {
        return killCount;
    }

    // --- Lifecycle & persistence ---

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

    private void writeRuntime(ValueOutput out) {
        out.putString("SiteMode", siteMode.id());
        out.putBoolean("Firing", firing);
        out.putInt("TargetId", activeTargetId);
        out.putDouble("BeamX", beamEndX);
        out.putDouble("BeamY", beamEndY);
        out.putDouble("BeamZ", beamEndZ);
        out.putFloat("Yaw", turretYawRad);
        out.putFloat("Pitch", turretPitchRad);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        radarLinks.save(out);
        out.putString("SiteMode", siteMode.id());
        out.putInt("KillCount", killCount);
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        writeRuntime(out);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        radarLinks.load(in);
        siteMode = LayerMode.byId(in.getStringOr("SiteMode", LayerMode.AUTO.id()));
        killCount = in.getIntOr("KillCount", killCount);
        firing = in.getBooleanOr("Firing", false);
        activeTargetId = in.getIntOr("TargetId", -1);
        beamEndX = in.getDoubleOr("BeamX", getBlockPos().getX() + 0.5);
        beamEndY = in.getDoubleOr("BeamY", getBlockPos().getY() + 2.0);
        beamEndZ = in.getDoubleOr("BeamZ", getBlockPos().getZ() + 0.5);
        turretYawRad = in.getFloatOr("Yaw", 0f);
        turretPitchRad = in.getFloatOr("Pitch", 0.15f);
    }
}
