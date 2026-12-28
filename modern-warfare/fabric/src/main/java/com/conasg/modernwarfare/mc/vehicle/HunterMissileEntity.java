package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.intercept.DecoyCloud;
import com.conasg.modernwarfare.core.vehicle.HunterFlight;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.radar.RadarMemory;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * A missile on its way to something it has been shown: a helicopter's Hellfire, or a plane's HARM, which flies to a radar
 * for as long as that is switched on. {@link HunterFlight} does the flying.
 */
public final class HunterMissileEntity extends Entity {

    private static final double TICK = 0.05;
    private static final int LONGEST_FLIGHT = 260;
    private static final int LAND = 2;
    /** A fooled one falls apart after this many ticks, well past what it was after. */
    private static final int BREAKS_UP = 25;
    /** It need only come this near to something that flies. */
    private static final double NEAR_ENOUGH = 2.6;
    /** A radar that goes quiet is remembered, but only about this well. */
    private static final double REMEMBERS = 7;

    private static final EntityDataAccessor<Boolean> DATA_BURNING =
            SynchedEntityData.defineId(HunterMissileEntity.class, EntityDataSerializers.BOOLEAN);

    @Nullable
    private HunterFlight flight;
    @Nullable
    private VehicleEntity launcher;
    @Nullable
    private Entity gunner;
    @Nullable
    private Entity target;
    private Vec3 spot = Vec3.ZERO;
    /** The radar it listens to, or null. */
    @Nullable
    private BlockPos radar;
    private boolean topAttack = true;
    /** Ticks since a decoy fooled it, or 0. From then on it cannot go off, so that it does no harm where it comes down. */
    private int strayed;
    private final Set<Integer> metDecoys = new HashSet<>();

    public HunterMissileEntity(EntityType<? extends HunterMissileEntity> type, Level level) {
        super(type, level);
    }

    /**
     * @param way    one block long
     * @param target what to go for, or null to strike the ground at {@code spot}
     */
    static HunterMissileEntity launch(ServerLevel level, VehicleEntity launcher, Entity gunner, Vec3 rail, Vec3 way,
                                      @Nullable Entity target, Vec3 spot) {
        return launch(new HunterMissileEntity(ModernWarfareRegistries.HUNTER_MISSILE_ENTITY, level), level, launcher, gunner, rail, way, target, spot);
    }

    /** One that goes for a radar. */
    static HunterMissileEntity launchAtRadar(ServerLevel level, VehicleEntity launcher, Entity gunner, Vec3 rail, Vec3 way, BlockPos radar) {
        HunterMissileEntity missile = new HunterMissileEntity(ModernWarfareRegistries.RADAR_MISSILE_ENTITY, level);
        missile.radar = radar;
        return launch(missile, level, launcher, gunner, rail, way, null, Vec3.atCenterOf(radar));
    }

    /** Fired from somebody's shoulder. */
    public static HunterMissileEntity launchByHand(ServerLevel level, Entity gunner, Vec3 from, Vec3 way, Entity target, boolean topAttack) {
        HunterMissileEntity missile = new HunterMissileEntity(ModernWarfareRegistries.JAVELIN_MISSILE_ENTITY, level);
        HunterFlight flying = new HunterFlight(HunterFlight.Profile.SHOULDER, Conv.core(from), Conv.core(way), com.conasg.modernwarfare.core.math.Vec3.ZERO);
        missile.flight = flying;
        missile.launcher = null;
        missile.gunner = gunner;
        missile.target = target;
        missile.spot = middle(target);
        missile.topAttack = topAttack;
        missile.entityData.set(DATA_BURNING, flying.isBurning());
        missile.setPos(from);
        missile.setDeltaMovement(Conv.mc(flying.velocity().scale(TICK)));
        missile.point(way);
        level.addFreshEntity(missile);
        return missile;
    }

    private static HunterMissileEntity launch(HunterMissileEntity missile, ServerLevel level, VehicleEntity launcher, Entity gunner, Vec3 rail,
                                              Vec3 way, @Nullable Entity target, Vec3 spot) {
        HunterFlight flying = new HunterFlight(Conv.core(rail), Conv.core(way), launcher.state().velocity());
        missile.flight = flying;
        missile.launcher = launcher;
        missile.gunner = gunner;
        missile.target = target;
        missile.spot = spot;
        missile.setPos(rail);
        missile.setDeltaMovement(Conv.mc(flying.velocity().scale(TICK)));
        missile.point(way);
        level.addFreshEntity(missile);
        return missile;
    }

    /** Whether this is the big one that goes for radars. */
    public boolean huntsRadars() {
        return getType() == ModernWarfareRegistries.RADAR_MISSILE_ENTITY;
    }

    /** Whether this was fired from a shoulder launcher. */
    public boolean isJavelin() {
        return getType() == ModernWarfareRegistries.JAVELIN_MISSILE_ENTITY;
    }

    /** With the beam gone it goes on to where it thinks the radar is, which gives whoever switched it off a chance. */
    private void listen(ServerLevel level, BlockPos to) {
        if (!RadarMemory.isOn(level, to)) {
            radar = null;
            // To the left or right of its way: a spot before or behind the radar would still take it there
            Vec3 there = Vec3.atBottomCenterOf(to);
            double ahead = Math.atan2(there.x - getX(), there.z - getZ());
            double side = ahead + (random.nextBoolean() ? 1 : -1) * (Math.PI / 2 + (random.nextDouble() - 0.5) * 0.8);
            spot = there.add(Math.sin(side) * REMEMBERS, 0, Math.cos(side) * REMEMBERS);
        }
    }

    public boolean isBurning() {
        return entityData.get(DATA_BURNING);
    }

    /** The middle of something worth a missile. */
    public static Vec3 middle(Entity of) {
        return of instanceof VehicleEntity vehicle ? Conv.mc(vehicle.state().toWorld(vehicle.spec().balance())) : of.getBoundingBox().getCenter();
    }

    private static boolean flies(Entity one) {
        return one instanceof VehicleEntity vehicle ? vehicle.isFlying() : !one.onGround();
    }

    private void point(Vec3 way) {
        setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 2);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            if (getInterpolation().hasActiveInterpolation()) {
                getInterpolation().interpolate();
            } else {
                setPos(position().add(getDeltaMovement()));
            }
            return;
        }
        HunterFlight flying = flight;
        VehicleEntity from = launcher;
        if (flying == null || (from == null && gunner == null) || tickCount > LONGEST_FLIGHT) {
            discard();
            return;
        }
        FlightChunkTickets.keepMissileLoaded(this, LAND);
        Entity hunted = target;
        if (hunted != null && (hunted.isRemoved() || !hunted.isAlive())) {
            target = null; // it goes on to where that was
            hunted = null;
        }
        if (radar != null) {
            listen(level, radar);
        }
        Vec3 moving = Vec3.ZERO;
        boolean airborne = false;
        if (hunted != null) {
            spot = middle(hunted);
            moving = hunted instanceof VehicleEntity vehicle ? Conv.mc(vehicle.state().velocity()) : hunted.getDeltaMovement().scale(1 / TICK);
            airborne = flies(hunted);
            if (airborne && hunted instanceof VehicleEntity aircraft) {
                aircraft.warn(Threat.Kind.MISSILE, this, Conv.mc(flying.velocity()));
            }
            var fooled = airborne ? ChaffDecoyManager.rollInFlightDecoy(level, position(), DecoyCloud.REACH_FAST, metDecoys) : Optional.<Vec3>empty();
            if (fooled.isPresent()) {
                target = null;
                strayed = 1;
                spot = Conv.mc(flying.swerve(Conv.core(spot), Conv.core(fooled.get())));
                moving = Vec3.ZERO;
            }
        }
        flying.step(Conv.core(spot), Conv.core(moving), topAttack && !airborne && strayed == 0);
        entityData.set(DATA_BURNING, flying.isBurning());
        Vec3 before = position();
        Vec3 now = Conv.mc(flying.position());
        Entity who = gunner == null ? from : gunner;
        if (MissileWarhead.meets(level, this, from, who, flying.isArmed() && strayed == 0, before, now)) {
            return;
        }
        if (strayed > 0 && ++strayed > BREAKS_UP) {
            level.sendParticles(ParticleTypes.EXPLOSION, now.x, now.y, now.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.CLOUD, now.x, now.y, now.z, 8, 0.6, 0.4, 0.6, 0.05);
            discard();
            return;
        }
        if (airborne && strayed == 0 && flying.isArmed()) {
            Vec3 step = now.subtract(before);
            double share = Math.clamp(spot.subtract(before).dot(step) / step.lengthSqr(), 0, 1);
            Vec3 closest = before.add(step.scale(share));
            if (share < 1 && closest.distanceTo(spot) < NEAR_ENOUGH) {
                MissileWarhead.explode(level, this, from, who, closest, spot.subtract(closest).normalize());
                return;
            }
        }
        setPos(now);
        setDeltaMovement(now.subtract(before));
        point(now.subtract(before));
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_BURNING, true);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
    }
}
