package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.intercept.DecoyCloud;
import com.conasg.modernwarfare.core.vehicle.HunterFlight;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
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

/** A missile from a helicopter, on its way to something it has been shown. {@link HunterFlight} does the flying. */
public final class HunterMissileEntity extends Entity {

    private static final double TICK = 0.05;
    private static final int LONGEST_FLIGHT = 260;
    private static final int LAND = 2;
    /** A fooled one falls apart after this many ticks, well past what it was after. */
    private static final int BREAKS_UP = 25;
    /** It need only come this near to something that flies. */
    private static final double NEAR_ENOUGH = 2.6;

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
        HunterMissileEntity missile = new HunterMissileEntity(ModernWarfareRegistries.HUNTER_MISSILE_ENTITY, level);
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

    public boolean isBurning() {
        return entityData.get(DATA_BURNING);
    }

    /** The middle of something worth a missile. */
    static Vec3 middle(Entity of) {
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
        if (flying == null || from == null || tickCount > LONGEST_FLIGHT) {
            discard();
            return;
        }
        FlightChunkTickets.keepMissileLoaded(this, LAND);
        Entity hunted = target;
        if (hunted != null && (hunted.isRemoved() || !hunted.isAlive())) {
            target = null; // it goes on to where that was
            hunted = null;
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
        flying.step(Conv.core(spot), Conv.core(moving), !airborne && strayed == 0);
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
