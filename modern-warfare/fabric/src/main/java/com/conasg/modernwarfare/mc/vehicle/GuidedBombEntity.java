package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.strike.GuidedBomb;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.strike.StrikeDrone;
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

/** A small bomb on its way to whatever the camera of its drone is kept on. {@link GuidedBomb} does the flying. */
public final class GuidedBombEntity extends Entity {

    private static final int LAND = 2;

    @Nullable
    private GuidedBomb flight;
    @Nullable
    private VehicleEntity drone;
    @Nullable
    private Entity gunner;

    public GuidedBombEntity(EntityType<? extends GuidedBombEntity> type, Level level) {
        super(type, level);
    }

    static GuidedBombEntity drop(ServerLevel level, VehicleEntity drone, Entity gunner, com.conasg.modernwarfare.core.math.Vec3 rack) {
        GuidedBombEntity bomb = new GuidedBombEntity(ModernWarfareRegistries.GUIDED_BOMB_ENTITY, level);
        VehicleState now = drone.state();
        GuidedBomb flying = new GuidedBomb(rack, now.velocity());
        bomb.flight = flying;
        bomb.drone = drone;
        bomb.gunner = gunner;
        bomb.setPos(Conv.mc(rack));
        bomb.setDeltaMovement(Conv.mc(flying.velocity().scale(0.05)));
        bomb.point(Conv.mc(flying.velocity()));
        level.addFreshEntity(bomb);
        return bomb;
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
        GuidedBomb flying = flight;
        VehicleEntity from = drone;
        if (flying == null || from == null || tickCount > GuidedBomb.LONGEST) {
            discard();
            return;
        }
        FlightChunkTickets.keepMissileLoaded(this, LAND);
        StrikeDrone guide = from.remote() instanceof StrikeDrone one ? one : null;
        flying.step(guide == null ? null : guide.guide(), guide == null ? com.conasg.modernwarfare.core.math.Vec3.ZERO : guide.guided());
        Vec3 before = position();
        Vec3 now = Conv.mc(flying.position());
        if (MissileWarhead.meets(level, this, from, gunner == null ? from : gunner, flying.isArmed(), before, now)) {
            return;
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
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
    }
}
