package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.sensing.FarSpark;
import com.conasg.modernwarfare.mc.flight.FarSparks;
import com.conasg.modernwarfare.core.intercept.WeaponPriority;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.GunCover;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.wiring.RadarLinks;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Phalanx / C-RAM Close-In Weapon System (CIWS) 20mm rotary cannon turret. Solves ballistic lead
 * against incoming UAVs and cruise missiles inside {@value #RANGE} blocks with strict clear
 * line-of-sight, consumes 20mm rounds, shreds targets with M940 self-destruct airburst sparks,
 * and drives client-side BRRRRRRT audio and glowing night-sky tracer streaks.
 */
public class CiwsBlockEntity extends WireTerminalBlockEntity {

    /** Close-in defensive gun engagement radius in blocks. */
    public static final double RANGE = 110.0;
    /** 20mm muzzle speed (blocks/s) for true lead prediction. */
    public static final double PROJECTILE_SPEED = 140.0;
    /** Internal 20mm ammo belt capacity (4 drums, realistic Phalanx high-capacity drum). */
    public static final int MAX_AMMO = 1200;
    /** Rounds added per 20mm CIWS Ammo Drum. */
    public static final int DRUM_ROUNDS = 300;
    /** Belt consumption per firing tick (40 rounds/s game cadence). */
    public static final int ROUNDS_PER_TICK = 2;
    /** Effective burst damage per tick (~23 HP/s — shreds drones in ~0.4s, Phantoms/missiles in ~0.9s). */
    public static final float DAMAGE_PER_TICK = 1.15f;
    /** How much more a tick of its fire does to a helicopter, which has far more to lose than a drone. */
    private static final double SHELLS_ON_HULLS = 6;
    /** Power draw per firing tick when requirePower is enabled. */
    public static final int ENERGY_PER_TICK = 20;
    /** World offset from block origin to the 6-barrel gun gimbal pivot. */
    public static final Vec3 MUZZLE_OFFSET = new Vec3(0.5, 1.02, 0.5);

    /** Fast non-firing traverse slew (~230°/s = 0.20 rad/tick) so acquisition spin is visibly smooth. */
    private static final float SLEW_FAST_RAD_PER_TICK = 0.20f;
    /** Walking-fire sweep slew (~183°/s = 0.16 rad/tick) so tracer arcs visibly sweep between nearby threats. */
    private static final float SLEW_SWEEP_RAD_PER_TICK = 0.16f;
    /** Maximum angular jump (radians) across which the turret keeps the barrels hot while sweeping. */
    private static final float WALK_FIRE_MAX_ANGLE_RAD = (float) Math.toRadians(36.0);
    /** Barrel alignment cone (radians) required before opening fire on a newly acquired target. */
    private static final float ON_TARGET_CONE_RAD = (float) Math.toRadians(8.0);
    /** M940 airburst shrapnel splash radius around the active intercept point. */
    private static final double FLAK_SPLASH_RADIUS = 2.6;

    private static final int RELINK_INTERVAL = 20;
    private static final double LEAVE_TO_LASER_RANGE = 35.0;
    private static final int MANUAL_LOCK_TIMEOUT = 100;
    private static final double MIN_ELEVATION_DELTA_Y = -6.0;

    private static final Set<CiwsBlockEntity> ACTIVE =
            Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Set<CiwsBlockEntity> CLIENT_ACTIVE =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

    private final RadarLinks radarLinks;
    private LayerMode siteMode = LayerMode.AUTO;
    private int ammoRounds;

    // Live firing telemetry (synced to clients for spinning barrels, tracers, and BRRRRRRT sound)
    private boolean firing;
    private int activeTargetId = -1;
    private double aimX;
    private double aimY;
    private double aimZ;
    private float turretYawRad;
    private float turretPitchRad;
    private int manualTargetId = -1;
    private int manualLockTimer;
    private int fireTicks;
    private int killCount;
    private int empDisabledTicks;

    public CiwsBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.CIWS_BE, pos, state);
        this.radarLinks = new RadarLinks(this, RELINK_INTERVAL, true, this::setChanged);
    }

    public static List<CiwsBlockEntity> activeCiws() {
        return List.copyOf(ACTIVE);
    }

    @Override
    public String networkDeviceType() {
        return "CIWS TURRET";
    }

    @Override
    public com.conasg.modernengineering.api.DeviceStatus networkStatus() {
        if (empDisabledTicks > 0) {
            return com.conasg.modernengineering.api.DeviceStatus.JAMMED;
        }
        if (siteMode == LayerMode.OFF) {
            return com.conasg.modernengineering.api.DeviceStatus.OFFLINE;
        }
        return ammoRounds > 0
                ? com.conasg.modernengineering.api.DeviceStatus.ONLINE
                : com.conasg.modernengineering.api.DeviceStatus.LOW_POWER;
    }

    @Override
    public String networkStatusDetail() {
        if (empDisabledTicks > 0) {
            return "EMP DISABLED";
        }
        return siteMode.shortLabel() + "  " + ammoRounds + "/" + MAX_AMMO + " RDS";
    }

    public void applyEmpDisable(int ticks) {
        if (ticks > 0) {
            empDisabledTicks = Math.max(empDisabledTicks, ticks);
        }
    }

    public boolean isEmpDisabled() {
        return empDisabledTicks > 0;
    }

    public static List<CiwsBlockEntity> clientCiws() {
        return List.copyOf(CLIENT_ACTIVE);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CiwsBlockEntity be) {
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
        if (radars.isEmpty() || ammoRounds <= 0) {
            stopFiring(level);
            return;
        }

        TargetSolution solution = resolveTarget(level, radars);
        if (solution == null) {
            stopFiring(level);
            return;
        }

        RadarBlockEntity powerRadar = radars.getFirst();
        if (ModernWarfareConfig.requirePower() && !powerRadar.drainEnergy(ENERGY_PER_TICK)) {
            stopFiring(level);
            return;
        }

        Entity target = solution.target;
        Vec3 muzzle = muzzleWorldPos();
        Vec3 lead = solution.leadPoint;
        float desiredYaw = (float) Math.atan2(lead.x - muzzle.x, lead.z - muzzle.z);
        double horiz = Math.sqrt((lead.x - muzzle.x) * (lead.x - muzzle.x)
                + (lead.z - muzzle.z) * (lead.z - muzzle.z));
        float desiredPitch = (float) Math.atan2(lead.y - muzzle.y, Math.max(1.0E-4, horiz));

        boolean wasFiring = firing;
        float angErr = angularError(turretYawRad, turretPitchRad, desiredYaw, desiredPitch);
        // Keep the barrels hot and walk the glowing tracer curtain across closely spaced threats (<= 48°).
        // For wider slews or initial acquisition, whip the dome quickly and open up once aligned.
        boolean walkingFire = wasFiring && angErr <= WALK_FIRE_MAX_ANGLE_RAD;
        float slewRate = walkingFire ? SLEW_SWEEP_RAD_PER_TICK : SLEW_FAST_RAD_PER_TICK;
        slewAnglesToward(desiredYaw, desiredPitch, slewRate);
        float postErr = angularError(turretYawRad, turretPitchRad, desiredYaw, desiredPitch);
        boolean onTarget = postErr <= ON_TARGET_CONE_RAD;
        boolean shouldFire = onTarget || walkingFire;

        // Project live barrel aim point at target distance so sweeping bursts visibly rake across the sky
        double leadDist = Math.max(2.0, muzzle.distanceTo(lead));
        Vec3 barrelAim = onTarget
                ? lead
                : muzzle.add(
                        Math.sin(turretYawRad) * Math.cos(turretPitchRad) * leadDist,
                        Math.sin(turretPitchRad) * leadDist,
                        Math.cos(turretYawRad) * Math.cos(turretPitchRad) * leadDist);

        boolean stateChanged = firing != shouldFire || activeTargetId != target.getId();
        firing = shouldFire;
        activeTargetId = target.getId();
        aimX = barrelAim.x;
        aimY = barrelAim.y;
        aimZ = barrelAim.z;
        fireTicks++;

        if (!shouldFire) {
            // Broadcast every tick while slewing onto a target so clients see smooth rapid rotation before firing.
            sendVisualUpdate(level);
            return;
        }

        ammoRounds = Math.max(0, ammoRounds - ROUNDS_PER_TICK);
        setChanged();

        // Spawn iconic C-RAM M940 self-destruct flak puffs near the live burst zone
        if (fireTicks % 2 == 0) {
            double jitterX = (level.getRandom().nextDouble() - 0.5) * 1.4;
            double jitterY = (level.getRandom().nextDouble() - 0.5) * 1.4;
            double jitterZ = (level.getRandom().nextDouble() - 0.5) * 1.4;
            level.sendParticles(ParticleTypes.FLAME,
                    barrelAim.x + jitterX, barrelAim.y + jitterY, barrelAim.z + jitterZ,
                    1, 0.08, 0.08, 0.08, 0.02);
            level.sendParticles(ParticleTypes.SMOKE,
                    barrelAim.x + jitterX, barrelAim.y + jitterY, barrelAim.z + jitterZ,
                    2, 0.25, 0.25, 0.25, 0.01);
        }

        FarSparks.add(level, FarSpark.STREAM, muzzle, barrelAim.subtract(muzzle).normalize().scale(PROJECTILE_SPEED), RANGE * 2);

        if (onTarget) {
            applyGunDamage(level, radars, target, lead);
        }

        if (ammoRounds <= 0) {
            stopFiring(level);
        } else if (stateChanged || fireTicks % 2 == 0) {
            sendVisualUpdate(level);
        }
    }

    @Nullable
    private TargetSolution resolveTarget(ServerLevel level, List<RadarBlockEntity> radars) {
        // 1. Operator-designated manual target (WPN TIGHT or WPN FREE)
        if (manualTargetId >= 0 && allowsManualFire(radars, true)) {
            Entity manual = level.getEntity(manualTargetId);
            if (isValidTarget(manual)) {
                Vec3 lead = solveLeadWithLos(level, manual);
                if (lead != null) {
                    return new TargetSolution(manual, lead);
                }
            }
            if (manual == null || !manual.isAlive()) {
                manualTargetId = -1;
                manualLockTimer = 0;
            }
        }

        // 2. Automatic CIWS point defence (WPN FREE + CWS:AUTO + Site:AUTO)
        if (!allowsAutoFire(radars)) {
            return null;
        }

        // Sticky lock on active threat so bursts finish the kill cleanly
        if (activeTargetId >= 0) {
            Entity current = level.getEntity(activeTargetId);
            if (isValidTarget(current) && isTrackedHostile(radars, current.getId())) {
                Vec3 lead = solveLeadWithLos(level, current);
                if (lead != null) {
                    return new TargetSolution(current, lead);
                }
            }
        }

        TargetSolution best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        Set<Integer> seen = new HashSet<>();
        Vec3 muzzle = muzzleWorldPos();

        // Collect targets already being actively engaged by sibling CIWS turrets so batteries fan out across swarms
        Set<Integer> siblingTargets = new HashSet<>();
        for (CiwsBlockEntity other : ACTIVE) {
            if (other != this && !other.isRemoved() && other.getLevel() == level && other.activeTargetId >= 0) {
                siblingTargets.add(other.activeTargetId);
            }
        }

        boolean saveRounds = radars.getFirst().weaponPriority() != WeaponPriority.ALL;
        for (RadarBlockEntity radar : radars) {
            for (Track track : radar.tracks()) {
                int id = (int) track.id();
                if (id < 0 || !seen.add(id) || radar.isFriendly(id)) {
                    continue;
                }
                Entity candidate = level.getEntity(id);
                if (!isValidTarget(candidate) || (saveRounds && isLaserBurning(level, candidate, muzzle))) {
                    continue;
                }
                Vec3 lead = solveLeadWithLos(level, candidate);
                if (lead == null) {
                    continue;
                }
                Vec3 toTarget = candidate.position().subtract(muzzle);
                double dist = toTarget.length();
                double weight = candidate instanceof CruiseMissileEntity ? 0.80
                        : candidate instanceof DroneEntity ? 0.90 : 1.25;
                // Prioritize targets rapidly closing in toward the defended installation
                double closingSpeed = dist > 0.5
                        ? -candidate.getDeltaMovement().scale(20.0).dot(toTarget) / dist
                        : 0.0;
                double closingBonus = closingSpeed > 1.0 ? Math.min(24.0, closingSpeed * 1.4) : 0.0;
                // Prefer targets close to the current barrel direction so sweeping flows smoothly across a swarm
                float candYaw = (float) Math.atan2(lead.x - muzzle.x, lead.z - muzzle.z);
                double candHoriz = Math.sqrt((lead.x - muzzle.x) * (lead.x - muzzle.x)
                        + (lead.z - muzzle.z) * (lead.z - muzzle.z));
                float candPitch = (float) Math.atan2(lead.y - muzzle.y, Math.max(1.0E-4, candHoriz));
                double slewPenalty = firing
                        ? angularError(turretYawRad, turretPitchRad, candYaw, candPitch) * 14.0
                        : 0.0;
                double siblingPenalty = siblingTargets.contains(id) ? 120.0 : 0.0;
                double score = dist * weight - closingBonus + slewPenalty + siblingPenalty;
                if (score < bestScore) {
                    bestScore = score;
                    best = new TargetSolution(candidate, lead);
                }
            }
        }
        return best;
    }

    /** A laser costs nothing to fire, so it may finish a small target alone while that is still well away. */
    private static boolean isLaserBurning(ServerLevel level, Entity target, Vec3 muzzle) {
        if (!GunCover.isSmall(target) || target.position().distanceTo(muzzle) < LEAVE_TO_LASER_RANGE) {
            return false;
        }
        for (LaserTurretBlockEntity laser : LaserTurretBlockEntity.activeLasers()) {
            if (laser.getLevel() == level && laser.isFiring() && laser.activeTargetId() == target.getId()) {
                return true;
            }
        }
        return false;
    }

    /** Whether this gun would shoot at it now: a proper target, in reach and in clear sight. */
    public boolean canHit(ServerLevel level, Entity target) {
        return isValidTarget(target) && solveLeadWithLos(level, target) != null;
    }

    @Nullable
    public Vec3 solveLeadWithLos(ServerLevel level, Entity target) {
        Vec3 muzzle = muzzleWorldPos();
        Vec3 pos = target.getBoundingBox().getCenter();
        Vec3 vel = target.getDeltaMovement().scale(20.0);
        if (muzzle.distanceToSqr(pos) > RANGE * RANGE || pos.y - muzzle.y < MIN_ELEVATION_DELTA_Y) {
            return null;
        }
        Optional<InterceptSolver.Solution> sol = InterceptSolver.solve(
                Conv.core(muzzle), PROJECTILE_SPEED, Conv.core(pos), Conv.core(vel));
        Vec3 lead = sol.isPresent() ? Conv.mc(sol.get().point()) : pos;
        if (muzzle.distanceToSqr(lead) > (RANGE + 20.0) * (RANGE + 20.0)
                || lead.y - muzzle.y < MIN_ELEVATION_DELTA_Y) {
            return null;
        }
        // Check clear LOS to both current target and predicted lead aimpoint
        if (!hasRayClear(level, muzzle, pos) || !hasRayClear(level, muzzle, lead)) {
            return null;
        }
        return lead;
    }

    private static boolean hasRayClear(ServerLevel level, Vec3 origin, Vec3 dest) {
        Vec3 delta = dest.subtract(origin);
        double dist = delta.length();
        if (dist < 0.5) {
            return false;
        }
        Vec3 start = dist > 0.85 ? origin.add(delta.scale(0.70 / dist)) : origin;
        BlockHitResult hit = level.clip(new ClipContext(
                start, dest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS;
    }

    private void applyGunDamage(ServerLevel level, List<RadarBlockEntity> radars, Entity target, Vec3 lead) {
        double dist = muzzleWorldPos().distanceTo(target.position());
        // Closer targets absorb denser 20mm burst fire; long-range targets near 110m take slight spread falloff
        float rangeFactor = (float) Math.max(0.65, Math.min(1.25, 1.25 - (dist / RANGE) * 0.55));
        float dmg = DAMAGE_PER_TICK * rangeFactor;
        double tumbleChance = ModernWarfareConfig.ciwsTumbleChance();

        applyDirectHit(level, target, lead, dmg, tumbleChance);

        // M940 airburst shrapnel splash hits any other tightly clustered tracked hostile within FLAK_SPLASH_RADIUS
        AABB splashBox = AABB.ofSize(target.getBoundingBox().getCenter(),
                FLAK_SPLASH_RADIUS * 2.0, FLAK_SPLASH_RADIUS * 2.0, FLAK_SPLASH_RADIUS * 2.0);
        for (Entity nearby : level.getEntities(target, splashBox, CiwsBlockEntity::isValidTarget)) {
            if (isTrackedHostile(radars, nearby.getId())
                    && nearby.getBoundingBox().getCenter().distanceToSqr(target.getBoundingBox().getCenter())
                    <= FLAK_SPLASH_RADIUS * FLAK_SPLASH_RADIUS) {
                applyDirectHit(level, nearby, nearby.getBoundingBox().getCenter(), dmg * 0.55f, tumbleChance);
            }
        }
    }

    private void applyDirectHit(ServerLevel level, Entity target, Vec3 fxPos, float dmg, double tumbleChance) {
        boolean wasAlive = target.isAlive();
        boolean wasCrippled = isCrippled(target);

        if (target instanceof DroneEntity drone) {
            drone.applyPointDefenseDamage(level, dmg, tumbleChance);
        } else if (target instanceof CruiseMissileEntity missile) {
            missile.applyPointDefenseDamage(level, dmg, tumbleChance);
        } else if (target instanceof VehicleEntity vehicle) {
            vehicle.strafe(level, muzzleWorldPos(), dmg * SHELLS_ON_HULLS);
            level.sendParticles(ParticleTypes.CRIT, fxPos.x, fxPos.y, fxPos.z, 2, 0.6, 0.4, 0.6, 0.1);
        } else if (target instanceof LivingEntity living) {
            // Reset Minecraft's 10-tick damageCooldownTime so continuous 4,500 RPM 20mm fire shreds flyers cleanly
            living.damageCooldownTime = 0;
            living.hurtServer(level, level.damageSources().generic(), dmg);
            level.sendParticles(ParticleTypes.CRIT, fxPos.x, fxPos.y, fxPos.z, 2, 0.25, 0.25, 0.25, 0.08);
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
        float r = rad % ((float) Math.PI * 2f);
        if (r > Math.PI) {
            r -= (float) Math.PI * 2f;
        } else if (r < -Math.PI) {
            r += (float) Math.PI * 2f;
        }
        return r;
    }

    public Vec3 muzzleWorldPos() {
        return Vec3.atLowerCornerOf(getBlockPos()).add(MUZZLE_OFFSET);
    }

    private static boolean isValidTarget(@Nullable Entity entity) {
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

    // --- Ammo, Doctrine & Air Defence Monitor API ---

    public int ammoRounds() {
        return ammoRounds;
    }

    public int loadDrum(int rounds) {
        int before = ammoRounds;
        ammoRounds = Math.min(MAX_AMMO, ammoRounds + Math.max(0, rounds));
        int added = ammoRounds - before;
        if (added > 0) {
            setChangedAndSync();
        }
        return added;
    }

    public LayerMode siteMode() {
        return siteMode;
    }

    public void setSiteMode(LayerMode mode) {
        this.siteMode = mode != null ? mode : LayerMode.AUTO;
        setChangedAndSync();
    }

    public boolean allowsAutoFire(List<RadarBlockEntity> radars) {
        if (siteMode != LayerMode.AUTO || ammoRounds <= 0 || radars.isEmpty()) {
            return false;
        }
        RadarBlockEntity primary = radars.getFirst();
        return primary.doctrine() == FireDoctrine.FREE && primary.ciwsMode() == LayerMode.AUTO;
    }

    public boolean allowsManualFire(List<RadarBlockEntity> radars, boolean explicitSingleSite) {
        if (siteMode == LayerMode.OFF || ammoRounds <= 0 || radars.isEmpty()) {
            return false;
        }
        RadarBlockEntity primary = radars.getFirst();
        if (primary.doctrine() == FireDoctrine.HOLD) {
            return false;
        }
        return explicitSingleSite || primary.ciwsMode() != LayerMode.OFF;
    }

    public double manualEngagementScore(ServerLevel level, List<RadarBlockEntity> radars,
                                        int trackId, boolean explicitSingleSite) {
        if (trackId < 0 || !allowsManualFire(radars, explicitSingleSite)) {
            return Double.POSITIVE_INFINITY;
        }
        Entity target = level.getEntity(trackId);
        if (!isValidTarget(target) || solveLeadWithLos(level, target) == null) {
            return Double.POSITIVE_INFINITY;
        }
        return muzzleWorldPos().distanceTo(target.position());
    }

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

    // --- Client visual/audio getters ---

    public boolean isFiring() {
        return firing;
    }

    public int activeTargetId() {
        return activeTargetId;
    }

    public Vec3 aimPoint() {
        return new Vec3(aimX, aimY, aimZ);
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
        out.putInt("Ammo", ammoRounds);
        out.putBoolean("Firing", firing);
        out.putInt("TargetId", activeTargetId);
        out.putDouble("AimX", aimX);
        out.putDouble("AimY", aimY);
        out.putDouble("AimZ", aimZ);
        out.putFloat("Yaw", turretYawRad);
        out.putFloat("Pitch", turretPitchRad);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        radarLinks.save(out);
        out.putString("SiteMode", siteMode.id());
        out.putInt("Ammo", ammoRounds);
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
        ammoRounds = Math.max(0, Math.min(MAX_AMMO, in.getIntOr("Ammo", 0)));
        killCount = in.getIntOr("KillCount", killCount);
        firing = in.getBooleanOr("Firing", false);
        activeTargetId = in.getIntOr("TargetId", -1);
        aimX = in.getDoubleOr("AimX", getBlockPos().getX() + 0.5);
        aimY = in.getDoubleOr("AimY", getBlockPos().getY() + 2.0);
        aimZ = in.getDoubleOr("AimZ", getBlockPos().getZ() + 0.5);
        turretYawRad = in.getFloatOr("Yaw", 0f);
        turretPitchRad = in.getFloatOr("Pitch", 0f);
    }

    private record TargetSolution(Entity target, Vec3 leadPoint) {
    }
}
