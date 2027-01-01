package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.core.grenade.Throw;
import com.conasg.modernwarfare.core.vehicle.HullShape;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.charge.ChargeEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import com.conasg.modernwarfare.mc.vehicle.MissileWarhead;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A grenade, mine or warhead on its way down from a bomber drone. Where it lands it becomes the real thing: a grenade that
 * goes off at once, or a mine that lies there. It falls just as a bomblet does, so that the drone's sight is true for all.
 */
public final class DroppedPayloadEntity extends Entity {

    private static final EntityDataAccessor<Integer> DATA_KIND = SynchedEntityData.defineId(DroppedPayloadEntity.class, EntityDataSerializers.INT);
    private static final double SEEN_FROM = 128;
    /** Longer than the longest fall. A mine that lies on a vehicle until then is left there as an item. */
    private static final int GIVES_UP = 400;

    @Nullable
    private Entity by;
    /** It may sink as fast as this falls, and must not be hit by it. */
    @Nullable
    private Entity drone;

    public DroppedPayloadEntity(EntityType<? extends DroppedPayloadEntity> type, Level level) {
        super(type, level);
    }

    static DroppedPayloadEntity release(ServerLevel level, DronePayload payload, Vec3 from, Vec3 velocity, float yaw, @Nullable Entity drone, @Nullable Entity by) {
        DroppedPayloadEntity drop = new DroppedPayloadEntity(ModernWarfareRegistries.DROPPED_PAYLOAD, level);
        drop.entityData.set(DATA_KIND, payload.ordinal());
        drop.setPos(from);
        drop.setDeltaMovement(velocity);
        drop.setYRot(yaw);
        drop.by = by;
        drop.drone = drone;
        level.addFreshEntity(drop);
        return drop;
    }

    public boolean cameFrom(Entity other) {
        return other == drone;
    }

    public DronePayload payload() {
        DronePayload[] all = DronePayload.values();
        return all[Math.clamp(entityData.get(DATA_KIND), 0, all.length - 1)];
    }

    @Override
    public void tick() {
        super.tick();
        com.conasg.modernwarfare.core.math.Vec3 going = Throw.fall(Conv.core(getDeltaMovement()), isInWater());
        DronePayload payload = payload();
        boolean armed = tickCount >= DronePayload.ARMS;
        if (level() instanceof ServerLevel level && armed && payload == DronePayload.ANTI_TANK_WARHEAD) {
            Vec3 from = position();
            if (MissileWarhead.meets(level, this, null, by == null ? this : by, true, from, from.add(Conv.mc(going)))) {
                return;
            }
        }
        com.conasg.modernwarfare.core.math.Vec3 clear = offVehicles(this, going);
        boolean struck = !clear.equals(going);
        going = clear;
        Vec3 wanted = Conv.mc(going);
        struck |= payload.goesOffOnLanding() && meetsSomebody(wanted);
        Vec3 before = position();
        move(MoverType.SELF, wanted);
        setDeltaMovement(horizontalCollision ? position().subtract(before).with(net.minecraft.core.Direction.Axis.Y, wanted.y) : wanted);
        if (level() instanceof ServerLevel level) {
            if (onGround() || (payload.goesOffOnLanding() && (struck || horizontalCollision || verticalCollision))) {
                land(level, payload, armed);
            } else if (tickCount > GIVES_UP) {
                leave(level, payload);
            }
        }
    }

    /** Where something that falls goes on to if there is a vehicle in its way: off its hull. */
    public static com.conasg.modernwarfare.core.math.Vec3 offVehicles(Entity falling, com.conasg.modernwarfare.core.math.Vec3 wanted) {
        com.conasg.modernwarfare.core.math.Vec3 going = wanted;
        for (VehicleEntity vehicle : falling.level().getEntitiesOfClass(VehicleEntity.class, falling.getBoundingBox().expandTowards(Conv.mc(going)).inflate(1.5))) {
            com.conasg.modernwarfare.core.math.Vec3 moving = vehicle.state().velocity().scale(1 / 20.0);
            HullShape.Hit hit = HullShape.sweep(vehicle.spec(), vehicle.state(), Conv.core(falling.position()), going.sub(moving), falling.getBbWidth() / 2, falling.getBbHeight());
            if (hit != null) {
                going = Throw.bounce(going.sub(moving), hit.out()).add(moving);
            }
        }
        return going;
    }

    private boolean meetsSomebody(Vec3 going) {
        return !level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(going),
                one -> one.isAlive() && !one.isSpectator() && !(one.getVehicle() instanceof VehicleEntity)).isEmpty();
    }

    /** Let go too low for its fuse, a grenade lies there for as long as a thrown one, and a warhead does nothing. */
    private void land(ServerLevel level, DronePayload payload, boolean armed) {
        if (payload.grenade() != null) {
            discard();
            GrenadeEntity grenade = GrenadeEntity.launch(level, payload.grenade(), position(), new Vec3(0, -0.05, 0), by);
            if (armed) {
                grenade.goOffIn(1);
            }
        } else if (payload.mine() != null) {
            discard();
            ChargeEntity.lay(level, payload.mine(), position(), new Vec3(0, 1, 0), null).setYRot(getYRot());
        } else {
            leave(level, payload);
        }
    }

    private void leave(ServerLevel level, DronePayload payload) {
        spawnAtLocation(level, new ItemStack(DroneDrops.item(payload)));
        discard();
    }

    /** The game hides anything this small from 16 blocks on. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < SEEN_FROM * SEEN_FROM;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_KIND, 0);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        DronePayload saved = DronePayload.byId(in.getStringOr("Kind", ""));
        entityData.set(DATA_KIND, saved == null ? 0 : saved.ordinal());
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putString("Kind", payload().id());
    }
}
