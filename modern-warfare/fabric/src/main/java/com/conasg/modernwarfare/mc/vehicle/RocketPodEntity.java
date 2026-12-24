package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.mc.api.BlastReceiver;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A launch pod lying on the ground, waiting for a crane. It always lies along one of the block axes, so that the box
 * people bump into fits it.
 */
public final class RocketPodEntity extends Entity implements BlastReceiver {

    private static final EntityDataAccessor<Integer> DATA_KIND =
            SynchedEntityData.defineId(RocketPodEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FULL =
            SynchedEntityData.defineId(RocketPodEntity.class, EntityDataSerializers.INT);
    private static final double TOUGHNESS = 40;
    /** Blast pressure it shrugs off, in kPa, and how much of the rest it feels. */
    private static final double SHRUGS_OFF = 40;
    private static final double PER_KPA = 0.25;

    private double hurt;

    public RocketPodEntity(EntityType<? extends RocketPodEntity> type, Level level) {
        super(type, level);
        blocksBuilding = true;
    }

    /** Which tubes are full: one bit for each. */
    public void fill(PodKind kind, int full) {
        entityData.set(DATA_KIND, kind.ordinal());
        entityData.set(DATA_FULL, full);
    }

    public PodKind kind() {
        return PodKind.values()[Math.clamp(entityData.get(DATA_KIND), 0, PodKind.values().length - 1)];
    }

    public int full() {
        return entityData.get(DATA_FULL);
    }

    /** Lays it with the middle of its underside here, along whichever block axis is nearest to that heading. */
    public void layAt(Vec3 at, float yaw) {
        setYRot(Math.round(yaw / 90.0f) * 90.0f);
        setPos(at);
        setOldPosAndRot();
    }

    /** The middle of it. */
    Vec3 middle() {
        return position().add(0, PodKind.HALF_HEIGHT, 0);
    }

    void thud(ServerLevel level) {
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.35f, 0.6f);
    }

    static AABB box(Vec3 at, float yaw) {
        boolean alongX = Math.round(yaw / 90.0f) % 2 != 0;
        double x = alongX ? PodKind.HALF_LENGTH : PodKind.HALF_WIDTH;
        double z = alongX ? PodKind.HALF_WIDTH : PodKind.HALF_LENGTH;
        return new AABB(at.x - x, at.y, at.z - z, at.x + x, at.y + 2 * PodKind.HALF_HEIGHT, at.z + z);
    }

    @Override
    protected AABB makeBoundingBox(Vec3 at) {
        return box(at, getYRot());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            return;
        }
        setDeltaMovement(getDeltaMovement().multiply(0.5, 0.98, 0.5).add(0, -0.04, 0));
        move(MoverType.SELF, getDeltaMovement());
        if (onGround()) {
            setDeltaMovement(Vec3.ZERO);
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 where) {
        if (!player.isSecondaryUseActive() || !player.getItemInHand(hand).isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level() instanceof ServerLevel && !isRemoved()) {
            player.getInventory().placeItemBackInInventory(asItem(), Prediction.SERVER_ONLY);
            discard();
        }
        return InteractionResult.SUCCESS;
    }

    private ItemStack asItem() {
        return RocketPodItem.of(kind(), full());
    }

    @Override
    public boolean canBeCollidedWith(@org.jetbrains.annotations.Nullable Entity other) {
        return !isRemoved() && !(other instanceof VehicleEntity);
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (isRemoved()) {
            return false;
        }
        if (source.getEntity() instanceof Player player && source.isDirect()) {
            // Knocked to pieces by hand it comes away whole, as a block would
            if (!player.isCreative()) {
                spawnAtLocation(level, asItem());
            }
            discard();
            return true;
        }
        damage(level, amount);
        return true;
    }

    @Override
    public void receiveBlast(ServerLevel level, BlastSpec blast, double openness) {
        Vec3 origin = new Vec3(blast.origin().x(), blast.origin().y(), blast.origin().z());
        double away = Math.max(0.3, Math.sqrt(getBoundingBox().distanceToSqr(origin)));
        double pressure = BlastPhysics.peakOverpressureKPa(blast, away) * openness;
        if (pressure > SHRUGS_OFF) {
            damage(level, (pressure - SHRUGS_OFF) * PER_KPA);
        }
    }

    /** Smashed, it is lost, and whatever was in it goes up. */
    private void damage(ServerLevel level, double amount) {
        hurt += amount;
        if (hurt < TOUGHNESS || isRemoved()) {
            return;
        }
        Vec3 at = middle();
        PodKind kind = kind();
        int rockets = Integer.bitCount(full());
        discard();
        if (rockets > 0) {
            OverpressureBridge.cookOffRockets(level, at.x, at.y, at.z, kind == PodKind.MISSILE ? 6 : rockets * 2);
        } else {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK.value(), SoundSource.BLOCKS, 1.0f, 0.6f);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_KIND, 0);
        builder.define(DATA_FULL, 0);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putInt("Kind", entityData.get(DATA_KIND));
        out.putInt("Full", full());
        out.putDouble("Hurt", hurt);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        entityData.set(DATA_KIND, in.getIntOr("Kind", 0));
        entityData.set(DATA_FULL, in.getIntOr("Full", 0));
        hurt = in.getDoubleOr("Hurt", 0);
        setBoundingBox(makeBoundingBox(position()));
    }
}
