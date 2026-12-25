package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.TowFlight;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** A missile on its wire. {@link TowFlight} does the flying; this finds out what it meets. */
public final class TowMissileEntity extends Entity {

    private static final double TICK = 0.05;
    private static final int LONGEST_FLIGHT = 240;
    /** How far the vehicle can roll before the wire tears, in blocks. */
    private static final double SLACK = 1.5;
    private static final int LAND = 2;
    /** The warhead goes off this far short, so that the thing it struck does not swallow the blast. */
    private static final double SHORT = 0.35;

    /** The vehicle at the other end of the wire, or -1 once that is cut. */
    private static final EntityDataAccessor<Integer> DATA_LAUNCHER =
            SynchedEntityData.defineId(TowMissileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_BURNING =
            SynchedEntityData.defineId(TowMissileEntity.class, EntityDataSerializers.BOOLEAN);

    @Nullable
    private TowFlight flight;
    @Nullable
    private VehicleEntity launcher;
    @Nullable
    private Entity gunner;
    private Vec3 pad = Vec3.ZERO;

    public TowMissileEntity(EntityType<? extends TowMissileEntity> type, Level level) {
        super(type, level);
    }

    /** @param way one block long */
    static TowMissileEntity launch(ServerLevel level, VehicleEntity launcher, Entity gunner, Vec3 mouth, Vec3 way) {
        TowMissileEntity missile = new TowMissileEntity(ModernWarfareRegistries.TOW_MISSILE_ENTITY, level);
        missile.flight = new TowFlight(Conv.core(mouth), Conv.core(way));
        missile.launcher = launcher;
        missile.gunner = gunner;
        missile.pad = launcher.position();
        missile.entityData.set(DATA_LAUNCHER, launcher.getId());
        missile.setPos(mouth);
        missile.setDeltaMovement(way.scale(TowFlight.EJECTED * TICK));
        missile.point(way);
        level.addFreshEntity(missile);
        return missile;
    }

    /** Whether the wire is whole. */
    public boolean isSteered() {
        return entityData.get(DATA_LAUNCHER) >= 0;
    }

    /** The vehicle it came from, while the wire is whole. */
    @Nullable
    public VehicleEntity launcher() {
        return level().getEntity(entityData.get(DATA_LAUNCHER)) instanceof VehicleEntity vehicle ? vehicle : null;
    }

    public boolean isBurning() {
        return entityData.get(DATA_BURNING);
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
        TowFlight flying = flight;
        VehicleEntity from = launcher;
        if (flying == null || from == null || tickCount > LONGEST_FLIGHT) {
            discard();
            return;
        }
        FlightChunkTickets.keepMissileLoaded(this, LAND);
        VehicleTurret turret = from.turret();
        VehicleTurret.Line line = turret == null || from.isRemoved() || from.position().distanceTo(pad) > SLACK ? null : turret.line();
        if (line == null) {
            flying.cutWire();
            flying.step(flying.position(), Conv.core(getLookAngle()));
        } else {
            flying.step(line.eye(), line.look());
        }
        entityData.set(DATA_LAUNCHER, flying.isSteered() ? from.getId() : -1);
        entityData.set(DATA_BURNING, flying.isBurning());
        Vec3 before = position();
        Vec3 now = Conv.mc(flying.position());
        if (meets(level, from, before, now)) {
            return;
        }
        setPos(now);
        setDeltaMovement(now.subtract(before));
        point(now.subtract(before));
    }

    /** @return whether that was the end of it */
    private boolean meets(ServerLevel level, VehicleEntity from, Vec3 start, Vec3 end) {
        BlockHitResult block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        double nearest = block.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY
                : block.getLocation().distanceTo(start) / end.distanceTo(start);
        Entity struck = null;
        for (Entity other : level.getEntities(this, new AABB(start, end).inflate(1), e -> Shells.canHit(from, e))) {
            double along = Shells.strikes(other, start, end);
            if (along <= 1 && along < nearest) {
                nearest = along;
                struck = other;
            }
        }
        if (nearest > 1) {
            return false;
        }
        Vec3 where = start.lerp(end, nearest);
        Vec3 way = end.subtract(start).normalize();
        discard();
        if (flight == null || !flight.isArmed()) {
            Direction side = block.getDirection();
            ShellPayloads.tell(level, where, new ShellPayloads.Burst(getId(), ShellKind.MISSILE, where,
                    struck == null ? Vec3.atLowerCornerOf(side.getUnitVec3i()) : way.scale(-1),
                    struck == null ? Block.getId(level.getBlockState(block.getBlockPos())) : 0, false, true, false));
            return true;
        }
        Vec3 burst = where.subtract(way.scale(SHORT));
        Shells.jet(level, from, gunner == null ? from : gunner, burst, way);
        OverpressureBridge.detonateShaped(level, burst.x, burst.y, burst.z, ShellKind.MISSILE.megajoules());
        return true;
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
        builder.define(DATA_LAUNCHER, -1);
        builder.define(DATA_BURNING, false);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
    }
}
