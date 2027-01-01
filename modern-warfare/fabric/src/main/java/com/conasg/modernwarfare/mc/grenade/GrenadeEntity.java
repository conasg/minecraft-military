package com.conasg.modernwarfare.mc.grenade;

import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.core.warhead.SmokeWarhead;
import com.conasg.modernwarfare.core.grenade.GrenadeKind;
import com.conasg.modernwarfare.core.grenade.Throw;
import com.conasg.modernwarfare.core.vehicle.HullShape;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** A grenade that somebody threw. It bounces and rolls until its fuse is through; some then lie there and burn or smoke. */
public final class GrenadeEntity extends Entity {

    /** No deeper than this in a hull, it is put back outside. */
    private static final double SHALLOW = 0.3;
    private static final EntityDataAccessor<Integer> DATA_KIND = SynchedEntityData.defineId(GrenadeEntity.class, EntityDataSerializers.INT);
    /** Whether it has gone off and is burning or smoking. */
    private static final EntityDataAccessor<Boolean> DATA_WORKING = SynchedEntityData.defineId(GrenadeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CANISTER = SynchedEntityData.defineId(GrenadeEntity.class, EntityDataSerializers.BOOLEAN);
    /** Ticks in which it cannot hit whoever threw it. */
    private static final int LEAVES_THE_HAND = 6;
    private static final double HARD = 0.25;
    private static final double HEARD = 0.12;

    private static final int LONGEST_FALL = 200;

    private int age;
    /** Whether it came out of a shell, and how old it was when it landed. */
    private int lies;
    @Nullable
    private Entity thrower;
    /** The vehicle it touched in this tick. */
    @Nullable
    private VehicleEntity against;
    private float spin;
    private float spinBefore;

    public GrenadeEntity(EntityType<? extends GrenadeEntity> type, Level level) {
        super(type, level);
    }

    /** @param velocity in blocks per tick */
    public static GrenadeEntity launch(ServerLevel level, GrenadeKind kind, Vec3 from, Vec3 velocity, @Nullable Entity thrower) {
        GrenadeEntity grenade = new GrenadeEntity(ModernWarfareRegistries.GRENADE, level);
        grenade.entityData.set(DATA_KIND, kind.ordinal());
        grenade.setPos(from);
        grenade.setDeltaMovement(velocity);
        grenade.setYRot((float) Math.toDegrees(Math.atan2(-velocity.x, velocity.z)));
        grenade.thrower = thrower;
        level.addFreshEntity(grenade);
        return grenade;
    }

    /** Out of an artillery shell: it smokes on its way down, and pours out a large cloud where it lands. */
    public static void canister(ServerLevel level, Vec3 from, Vec3 velocity) {
        GrenadeEntity one = launch(level, GrenadeKind.SMOKE, from, velocity, null);
        one.entityData.set(DATA_WORKING, true);
        one.entityData.set(DATA_CANISTER, true);
    }

    /** Its fuse has only so many ticks left. */
    public void goOffIn(int ticks) {
        age = kind().fuse() - ticks;
    }

    public GrenadeKind kind() {
        GrenadeKind[] all = GrenadeKind.values();
        return all[Math.clamp(entityData.get(DATA_KIND), 0, all.length - 1)];
    }

    /** Out of an artillery shell, not thrown by anybody. */
    public boolean isCanister() {
        return entityData.get(DATA_CANISTER);
    }

    public boolean isWorking() {
        return entityData.get(DATA_WORKING);
    }

    /** How far it has tumbled, in degrees. */
    public float spin(float partialTick) {
        return spinBefore + (spin - spinBefore) * partialTick;
    }

    @Nullable
    VehicleEntity against() {
        return against;
    }

    @Override
    public void tick() {
        super.tick();
        fly();
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        age++;
        if (isCanister()) {
            pour(level);
            return;
        }
        GrenadeKind kind = kind();
        if (!isWorking()) {
            if (age >= kind.fuse()) {
                goOff(level, kind);
            }
        } else if (age >= kind.fuse() + kind.works()) {
            discard();
        } else {
            GrenadeEffects.goOn(level, this, age - kind.fuse());
        }
    }

    private void pour(ServerLevel level) {
        if (lies == 0 && age % 10 == 1) { // or it would hang in the air where nobody is near
            FlightChunkTickets.prewarmReentry(level, chunkPosition(), 2);
        }
        if (lies == 0 && (onGround() || against != null || isInWater() || age > LONGEST_FALL)) {
            lies = age;
            if (!isInWater()) {
                OverpressureBridge.releaseShellSmoke(level, getX(), getY() + 0.5, getZ());
            }
        }
        if (lies > 0 && age > lies + SmokeWarhead.POURS) {
            discard();
        }
    }

    private void goOff(ServerLevel level, GrenadeKind kind) {
        if (kind.works() > 0) {
            entityData.set(DATA_WORKING, true);
        } else {
            discard();
        }
        GrenadeEffects.start(level, this);
    }

    private void fly() {
        com.conasg.modernwarfare.core.math.Vec3 going = Throw.fall(Conv.core(getDeltaMovement()), isInWater());
        going = offBodies(going);
        going = offVehicles(going);
        Vec3 before = position();
        Vec3 wanted = Conv.mc(going);
        move(MoverType.SELF, wanted);
        Vec3 went = position().subtract(before);
        double struck = 0;
        for (net.minecraft.core.Direction.Axis axis : net.minecraft.core.Direction.Axis.values()) {
            double short_ = wanted.get(axis) - went.get(axis);
            if (Math.abs(short_) > 1.0e-5) {
                double out = -Math.signum(short_);
                com.conasg.modernwarfare.core.math.Vec3 side = switch (axis) {
                    case X -> new com.conasg.modernwarfare.core.math.Vec3(out, 0, 0);
                    case Y -> new com.conasg.modernwarfare.core.math.Vec3(0, out, 0);
                    case Z -> new com.conasg.modernwarfare.core.math.Vec3(0, 0, out);
                };
                struck = Math.max(struck, Math.abs(wanted.get(axis)));
                going = Throw.bounce(going, side);
            }
        }
        setDeltaMovement(Conv.mc(going));
        if (struck > HEARD) {
            knock(struck);
        }
        spinBefore = spin;
        spin += (float) (going.length() * 55);
    }

    /** The sound of the ground it lands on. */
    private void knock(double speed) {
        if (level() instanceof ServerLevel level) {
            BlockPos below = getOnPos();
            level.playSound(null, getX(), getY(), getZ(), level.getBlockState(below).getSoundType().getHitSound(), SoundSource.NEUTRAL,
                    (float) Math.min(0.9, 0.25 + speed), 1.3f);
        }
    }

    private com.conasg.modernwarfare.core.math.Vec3 offBodies(com.conasg.modernwarfare.core.math.Vec3 going) {
        if (going.length() < HARD) {
            return going;
        }
        Vec3 to = position().add(Conv.mc(going));
        AABB path = getBoundingBox().expandTowards(Conv.mc(going));
        for (LivingEntity body : level().getEntitiesOfClass(LivingEntity.class, path, LivingEntity::isAlive)) {
            boolean own = body == thrower && tickCount < LEAVES_THE_HAND;
            if (own || body.isSpectator() || body.getVehicle() instanceof VehicleEntity
                    || body.getBoundingBox().clip(position(), to).isEmpty()) {
                continue;
            }
            if (level() instanceof ServerLevel level) {
                body.hurtServer(level, damageSources().thrown(this, thrower), 1.0f);
            }
            return Throw.drop(going);
        }
        return going;
    }

    private com.conasg.modernwarfare.core.math.Vec3 offVehicles(com.conasg.modernwarfare.core.math.Vec3 going) {
        against = null;
        for (VehicleEntity vehicle : level().getEntitiesOfClass(VehicleEntity.class, getBoundingBox().expandTowards(Conv.mc(going)).inflate(1.5))) {
            // Its springs may have lifted it into the grenade, which would then fall through
            com.conasg.modernwarfare.core.math.Vec3 clear = HullShape.clear(vehicle.spec(), vehicle.state(), Conv.core(position()), getBbWidth() / 2, getBbHeight());
            if (clear.length() < SHALLOW) {
                setPos(position().add(Conv.mc(clear)));
            }
            com.conasg.modernwarfare.core.math.Vec3 moving = vehicle.state().velocity().scale(1 / 20.0);
            HullShape.Hit hit = HullShape.sweep(vehicle.spec(), vehicle.state(), Conv.core(position()), going.sub(moving), getBbWidth() / 2, getBbHeight());
            if (hit != null) {
                against = vehicle;
                going = Throw.bounce(going.sub(moving), hit.out()).add(moving);
            }
        }
        return going;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_KIND, 0);
        builder.define(DATA_WORKING, false);
        builder.define(DATA_CANISTER, false);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        age = in.getIntOr("Age", 0);
        entityData.set(DATA_CANISTER, in.getBooleanOr("Canister", false));
        lies = in.getIntOr("Lies", 0);
        entityData.set(DATA_KIND, in.getIntOr("Kind", 0));
        entityData.set(DATA_WORKING, in.getBooleanOr("Working", false));
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putInt("Age", age);
        out.putBoolean("Canister", isCanister());
        out.putInt("Lies", lies);
        out.putInt("Kind", kind().ordinal());
        out.putBoolean("Working", isWorking());
    }
}
