package com.conasg.modernwarfare.mc.charge;

import com.conasg.modernwarfare.core.charge.Burial;
import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.core.charge.Tread;
import com.conasg.modernwarfare.core.grenade.Throw;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.drone.DroppedPayloadEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.mc.api.BlastReceiver;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.UUID;

/** A mine, a Claymore or a lump of C4 that somebody has laid. */
public final class ChargeEntity extends Entity implements BlastReceiver {

    private static final EntityDataAccessor<Integer> DATA_KIND = SynchedEntityData.defineId(ChargeEntity.class, EntityDataSerializers.INT);
    /** How deep it is buried: see {@link Burial}. */
    private static final EntityDataAccessor<Integer> DATA_DEPTH = SynchedEntityData.defineId(ChargeEntity.class, EntityDataSerializers.INT);
    /** Which way the side faces that it sits on, in the world or in the space of its vehicle. */
    private static final EntityDataAccessor<Vector3fc> DATA_OUT = SynchedEntityData.defineId(ChargeEntity.class, EntityDataSerializers.VECTOR3);
    /** The vehicle it sticks to, or -1, and where on it. */
    private static final EntityDataAccessor<Integer> DATA_VEHICLE = SynchedEntityData.defineId(ChargeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3fc> DATA_SPOT = SynchedEntityData.defineId(ChargeEntity.class, EntityDataSerializers.VECTOR3);
    /** Length of its tripwire, 0 without one. */
    private static final EntityDataAccessor<Float> DATA_WIRE = SynchedEntityData.defineId(ChargeEntity.class, EntityDataSerializers.FLOAT);

    private static final double LONGEST_WIRE = 5;
    private static final double SEEN_FROM = 128;
    static final double WIRE_HEIGHT = 0.22;
    /** Nothing lighter than a cat sets off a mine, going by its size. */
    private static final double HEAVY_ENOUGH = 0.3;
    /** Pressure, in kPa, from a blast nearby that sets it off too. */
    private static final double SYMPATHETIC = 140;
    private static final int LOOKS_FOR_ITS_VEHICLE = 100;

    private int arms = ChargeKind.ARMS;
    /** When a scattered mine clears itself away, by the clock of the world. */
    private long until;
    /** Ticks until it goes off, or -1. */
    private int fuse = -1;
    /** Whose detonator sets it off. */
    @Nullable
    private UUID linked;
    /** Only after loading, until that vehicle turns up. */
    @Nullable
    private UUID vehicleId;
    private int without;

    public ChargeEntity(EntityType<? extends ChargeEntity> type, Level level) {
        super(type, level);
        blocksBuilding = false;
    }

    /** @param out which way the block's side faces */
    public static ChargeEntity lay(ServerLevel level, ChargeKind kind, Vec3 at, Vec3 out, @Nullable Player by) {
        ChargeEntity charge = make(level, kind, out, by);
        charge.setPos(at);
        level.addFreshEntity(charge);
        BlockState under = level.getBlockState(BlockPos.containing(at.subtract(out.scale(0.1))));
        level.playSound(null, at.x, at.y, at.z, under.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6f, 1.2f);
        return charge;
    }

    /** One of the mines out of a shell, on its way down. */
    public static ChargeEntity scatter(ServerLevel level, Vec3 from, Vec3 velocity, long until) {
        ChargeEntity mine = make(level, ChargeKind.SCATTERED_MINE, new Vec3(0, 1, 0), null);
        mine.setPos(from);
        mine.setDeltaMovement(velocity);
        mine.setYRot(level.getRandom().nextFloat() * 360);
        mine.until = until;
        level.addFreshEntity(mine);
        return mine;
    }

    static void stick(ServerLevel level, ChargeKind kind, VehicleEntity vehicle, VehicleEntity.Touch touch, Player by) {
        ChargeEntity charge = make(level, kind, Conv.mc(touch.out()), by);
        charge.entityData.set(DATA_VEHICLE, vehicle.getId());
        charge.entityData.set(DATA_SPOT, Conv.mc(touch.at()).toVector3f());
        charge.setPos(Conv.mc(vehicle.state().toWorld(touch.at())));
        level.addFreshEntity(charge);
        level.playSound(null, charge.blockPosition(), SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 0.5f, 1.2f);
    }

    private static ChargeEntity make(ServerLevel level, ChargeKind kind, Vec3 out, @Nullable Player by) {
        ChargeEntity charge = new ChargeEntity(ModernWarfareRegistries.CHARGE, level);
        charge.entityData.set(DATA_KIND, kind.ordinal());
        charge.entityData.set(DATA_OUT, out.toVector3f());
        if (by != null) {
            charge.setYRot(by.getYRot());
            charge.linked = kind.isFired() ? by.getUUID() : null;
        }
        return charge;
    }

    public ChargeKind kind() {
        ChargeKind[] all = ChargeKind.values();
        return all[Math.clamp(entityData.get(DATA_KIND), 0, all.length - 1)];
    }

    public int depth() {
        return entityData.get(DATA_DEPTH);
    }

    public Vec3 out() {
        return new Vec3(new Vector3f(entityData.get(DATA_OUT)));
    }

    public Vec3 spot() {
        return new Vec3(new Vector3f(entityData.get(DATA_SPOT)));
    }

    public double wire() {
        return entityData.get(DATA_WIRE);
    }

    @Nullable
    public VehicleEntity vehicle() {
        return level().getEntity(entityData.get(DATA_VEHICLE)) instanceof VehicleEntity vehicle ? vehicle : null;
    }

    /** Which way its front points, along the ground. */
    public Vec3 facing() {
        double yaw = Math.toRadians(getYRot());
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    boolean isLinkedTo(Player player) {
        return player.getUUID().equals(linked) && kind().isFired();
    }

    /** Its vehicle's id, or -1. */
    private boolean isStuck() {
        return entityData.get(DATA_VEHICLE) >= 0 || vehicleId != null;
    }

    // --- Every tick -----------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (isStuck()) {
            ride();
        }
        if (kind().isScattered()) {
            fall();
        }
        if (!(level() instanceof ServerLevel level) || isRemoved()) {
            return;
        }
        if (kind().isScattered()) {
            if (level.getGameTime() >= until) {
                level.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.1, getZ(), 6, 0.05, 0.05, 0.05, 0.01);
                discard();
                return;
            }
        } else if (!isStuck()) {
            rest(level);
        }
        if (fuse >= 0) {
            if (fuse-- == 0) {
                ChargeEffects.goOff(level, this);
            }
            return;
        }
        if (arms > 0) {
            arms--;
        } else {
            feel(level);
        }
    }

    /** In every game alike, so that it falls smoothly. It is only armed once it lies on the ground. */
    private void fall() {
        if (onGround()) {
            setDeltaMovement(0, -0.04, 0);
            move(MoverType.SELF, getDeltaMovement());
            return;
        }
        arms = ChargeKind.ARMS;
        Vec3 going = Conv.mc(DroppedPayloadEntity.offVehicles(this, Throw.fall(Conv.core(getDeltaMovement()), isInWater())));
        move(MoverType.SELF, going);
        setDeltaMovement(horizontalCollision ? new Vec3(0, going.y, 0) : going);
    }

    /** The game hides anything this small from 16 blocks on, and nobody would see them rain down. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return kind().isScattered() ? distance < SEEN_FROM * SEEN_FROM : super.shouldRenderAtSqrDistance(distance);
    }

    private void ride() {
        if (vehicleId != null && level() instanceof ServerLevel level && level.getEntity(vehicleId) instanceof VehicleEntity found) {
            entityData.set(DATA_VEHICLE, found.getId());
            vehicleId = null;
        }
        VehicleEntity vehicle = vehicle();
        if (vehicle != null) {
            without = 0;
            setPos(Conv.mc(vehicle.state().toWorld(Conv.core(spot()))));
        } else if (level() instanceof ServerLevel level && ++without > LOOKS_FOR_ITS_VEHICLE) {
            fallOff(level);
        }
    }

    /** On the ground it falls when that goes; stuck to a wall it comes off. */
    private void rest(ServerLevel level) {
        if (kind() == ChargeKind.C4) {
            BlockPos behind = BlockPos.containing(position().subtract(out().scale(0.08)));
            if (tickCount % 5 == 0 && level.getBlockState(behind).getCollisionShape(level, behind).isEmpty()) {
                fallOff(level);
            }
            return;
        }
        setDeltaMovement(0, onGround() ? -0.04 : Math.max(-2, getDeltaMovement().y - 0.04), 0);
        double before = getY();
        move(MoverType.SELF, getDeltaMovement());
        if (before - getY() > 0.05 && depth() > 0) {
            entityData.set(DATA_DEPTH, 0);
        }
    }

    private void fallOff(ServerLevel level) {
        spawnAtLocation(level, new ItemStack(item()));
        discard();
    }

    /** Whether somebody steps on it, drives over it or walks into its wire. */
    private void feel(ServerLevel level) {
        ChargeKind kind = kind();
        if (kind.isMine()) {
            for (VehicleEntity vehicle : level.getEntitiesOfClass(VehicleEntity.class, getBoundingBox().inflate(0.5, 1, 0.5))) {
                int wheel = Tread.over(vehicle.spec(), vehicle.state(), Conv.core(position()), kind.radius(), 0.05);
                if (wheel >= 0) {
                    vehicle.mined(level, wheel, kind != ChargeKind.ANTI_PERSONNEL_MINE);
                    ChargeEffects.goOff(level, this);
                    return;
                }
            }
        }
        if (kind == ChargeKind.ANTI_PERSONNEL_MINE) {
            AABB plate = new AABB(position(), position()).inflate(kind.radius(), 0, kind.radius()).expandTowards(0, kind.height(), 0);
            for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, plate, ChargeEntity::weighsEnough)) {
                ChargeEffects.stepOn(level, this, one);
                return;
            }
        }
        if (wire() > 0) {
            Vec3 from = position().add(0, WIRE_HEIGHT, 0).add(facing().scale(0.2));
            Vec3 to = from.add(facing().scale(wire()));
            boolean tripped = level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to), one -> one.isAlive() && !one.isSpectator()
                            && !one.isPassenger() && one.getBoundingBox().clip(from, to).isPresent()).stream().findAny().isPresent()
                    || level.getEntitiesOfClass(VehicleEntity.class, new AABB(from, to).inflate(0.5)).stream()
                            .anyMatch(vehicle -> vehicle.touch(from, to.subtract(from)) != null);
            if (tripped) {
                ChargeEffects.goOff(level, this);
            }
        }
    }

    private static boolean weighsEnough(LivingEntity one) {
        return one.isAlive() && !one.isSpectator() && !one.isPassenger() && one.onGround()
                && one.getBbWidth() * one.getBbHeight() > HEAVY_ENOUGH;
    }

    // --- Working on it --------------------------------------------------------------------------

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 where) {
        ItemStack held = player.getItemInHand(hand);
        if (kind().isScattered()) {
            if (!held.isEmpty() && !held.is(ItemTags.SHOVELS)) {
                return InteractionResult.PASS;
            }
            if (!level().isClientSide()) {
                say(player, "scattered");
            }
            return InteractionResult.SUCCESS;
        }
        boolean shovel = held.is(ItemTags.SHOVELS) && kind().isMine();
        boolean string = held.is(Items.STRING) && kind() == ChargeKind.CLAYMORE && wire() <= 0;
        boolean detonator = held.is(ModernWarfareRegistries.DETONATOR);
        if (!shovel && !string && !detonator && !held.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!(level() instanceof ServerLevel level) || isRemoved()) {
            return InteractionResult.SUCCESS;
        }
        if (shovel) {
            dig(level, player, hand);
        } else if (string) {
            layWire(level);
            held.consume(1, player);
            say(player, "wired");
        } else if (detonator) {
            boolean links = !player.getUUID().equals(linked);
            linked = kind().isFired() && links ? player.getUUID() : null;
            say(player, kind().isMine() ? "mine" : links ? "linked" : "unlinked");
        } else if (!player.isSecondaryUseActive()) {
            say(player, "sneak");
        } else {
            player.getInventory().add(new ItemStack(item()));
            if (wire() > 0) {
                player.getInventory().add(new ItemStack(Items.STRING));
            }
            level.playSound(null, blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4f, 1.0f);
            discard();
        }
        return InteractionResult.SUCCESS;
    }

    private static void say(Player player, String what) {
        player.sendOverlayMessage(Component.translatable("message.modern_warfare.charge." + what));
    }

    private void dig(ServerLevel level, Player player, InteractionHand hand) {
        BlockState ground = level.getBlockState(BlockPos.containing(position().add(0, -0.1, 0)));
        if (!ground.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
            say(player, "hard");
            return;
        }
        int depth = Burial.dig(depth(), player.isSecondaryUseActive());
        if (depth == depth()) {
            say(player, depth == 0 ? "sneak" : "deep");
            return;
        }
        entityData.set(DATA_DEPTH, depth);
        player.getItemInHand(hand).hurtAndBreak(1, player, hand);
        level.playSound(null, blockPosition(), ground.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.8f, 0.8f);
        if (depth == Burial.DEEPEST) {
            say(player, "deep");
        }
    }

    /** Straight ahead, as far as something it can be tied to. */
    void layWire(ServerLevel level) {
        Vec3 from = position().add(0, WIRE_HEIGHT, 0);
        Vec3 to = level.clip(new ClipContext(from, from.add(facing().scale(LONGEST_WIRE)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this)).getLocation();
        entityData.set(DATA_WIRE, (float) Math.max(0.3, to.distanceTo(from) - 0.2));
        arms = ChargeKind.ARMS;
    }

    Item item() {
        return switch (kind()) {
            case ANTI_TANK_MINE -> ModernWarfareRegistries.ANTI_TANK_MINE;
            case ANTI_PERSONNEL_MINE -> ModernWarfareRegistries.ANTI_PERSONNEL_MINE;
            case CLAYMORE -> ModernWarfareRegistries.CLAYMORE;
            case C4 -> ModernWarfareRegistries.C4;
            case SCATTERED_MINE -> ModernWarfareRegistries.HOWITZER_MINE_SHELL;
        };
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(item());
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    /** Just outside of what it lies on, as it is dark in there. */
    @Override
    public Vec3 getLightProbePosition(float partialTick) {
        VehicleEntity vehicle = vehicle();
        Vec3 out = vehicle == null ? out() : Conv.mc(vehicle.state().rotation().rotate(Conv.core(out())));
        return position().add(out.scale(0.15));
    }

    // --- What else sets it off ------------------------------------------------------------------

    public void goOffIn(int ticks) {
        if (fuse < 0) {
            fuse = ticks;
        }
    }

    /** Because of another explosion: a moment later, so that a row of them goes off one by one. */
    void goOffSoon() {
        goOffIn(1 + level().getRandom().nextInt(4));
    }

    /** Shots set off all but C4, which only burns. */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (isRemoved()) {
            return false;
        }
        if (source.getEntity() instanceof Player player && source.isDirect()) {
            if (player.isCreative()) {
                discard();
            }
            return player.isCreative();
        }
        if (source.is(DamageTypeTags.IS_PROJECTILE) && kind() != ChargeKind.C4) {
            goOffIn(0);
            return true;
        }
        return false;
    }

    @Override
    public void receiveBlast(ServerLevel level, BlastSpec blast, double openness) {
        if (kind().isScattered() && arms > 0) {
            return; // or the charge that opens the shell would set off all that is in it
        }
        double away = Math.max(0.3, position().distanceTo(new Vec3(blast.origin().x(), blast.origin().y(), blast.origin().z())));
        if (BlastPhysics.peakOverpressureKPa(blast, away) * openness > SYMPATHETIC) {
            goOffSoon();
        }
    }

    // --- Keeping it -----------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_KIND, 0);
        builder.define(DATA_DEPTH, 0);
        builder.define(DATA_OUT, new Vector3f(0, 1, 0));
        builder.define(DATA_VEHICLE, -1);
        builder.define(DATA_SPOT, new Vector3f());
        builder.define(DATA_WIRE, 0f);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        entityData.set(DATA_KIND, in.getIntOr("Kind", 0));
        entityData.set(DATA_DEPTH, in.getIntOr("Depth", 0));
        entityData.set(DATA_WIRE, in.getFloatOr("Wire", 0));
        entityData.set(DATA_OUT, vector(in, "Out"));
        entityData.set(DATA_SPOT, vector(in, "Spot"));
        arms = in.getIntOr("Arms", 0);
        fuse = in.getIntOr("Fuse", -1);
        until = in.getLongOr("Until", 0);
        linked = in.read("Linked", UUIDUtil.CODEC).orElse(null);
        vehicleId = in.read("Vehicle", UUIDUtil.CODEC).orElse(null);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putInt("Kind", kind().ordinal());
        out.putInt("Depth", depth());
        out.putFloat("Wire", (float) wire());
        store(out, "Out", out());
        store(out, "Spot", spot());
        out.putInt("Arms", arms);
        out.putInt("Fuse", fuse);
        out.putLong("Until", until);
        out.storeNullable("Linked", UUIDUtil.CODEC, linked);
        VehicleEntity vehicle = vehicle();
        out.storeNullable("Vehicle", UUIDUtil.CODEC, vehicle == null ? vehicleId : vehicle.getUUID());
    }

    private static Vector3f vector(ValueInput in, String name) {
        return new Vector3f(in.getFloatOr(name + "X", 0), in.getFloatOr(name + "Y", 0), in.getFloatOr(name + "Z", 0));
    }

    private static void store(ValueOutput out, String name, Vec3 vector) {
        out.putFloat(name + "X", (float) vector.x);
        out.putFloat(name + "Y", (float) vector.y);
        out.putFloat(name + "Z", (float) vector.z);
    }
}
