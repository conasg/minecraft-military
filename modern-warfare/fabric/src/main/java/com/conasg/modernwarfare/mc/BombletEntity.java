package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.warhead.ClusterPattern;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * The grenade-sized submunition shared by the cluster warhead (sixteen scattered, ragged timed
 * fuses — the crackle) and the bomber drone (a single impact-fuzed drop). Deliberately
 * <b>anti-personnel, not anti-structure</b>: the blast itself barely chips terrain (about one
 * soft block), while a separate fragmentation sweep is lethal to an iron-armoured player near
 * the burst and tapers off with distance — armour and Blast Protection apply.
 */
public class BombletEntity extends Entity implements ItemSupplier {

    /** Fragmentation envelope (blocks) and raw damage at the centre/edge of it. Iron armour
     * (~60% reduction) still leaves a centre hit lethal to a 20-HP player. */
    private static final double FRAG_RADIUS = 4.0;
    private static final float FRAG_DAMAGE_CENTRE = 52f;
    private static final float FRAG_DAMAGE_EDGE = 6f;
    /** Impact-fuzed drops arm after this many ticks (no detonating in the release rack). */
    private static final int ARM_TICKS = 4;
    /** A bomblet doesn't drive a real shockwave, but a grenade beside a window still pops the
     *  glass — a short line-of-sight window break (the HE shockwave is power-gated and far wider). */
    private static final double WINDOW_SHATTER_RADIUS = 4.0;
    /** The same fall for {@link #tick}, for where it is going to land and for how a cluster warhead spreads them. */
    private static final double GRAVITY = ClusterPattern.GRAVITY;
    private static final double DRAG = ClusterPattern.DRAG;
    /** Projection horizon — well past any real drop's fall time; it breaks early on ground contact. */
    private static final int MAX_PROJECTION_TICKS = 200;

    private static final double SEEN_FROM = 128;

    private int fuse = 30;
    private boolean impactFuzed;

    public BombletEntity(EntityType<? extends BombletEntity> type, Level level) {
        super(type, level);
    }

    /** Spawn a bomblet at {@code pos} with initial velocity (blocks/tick) and a timed fuse. */
    public static BombletEntity scatter(ServerLevel level, Vec3 pos, Vec3 velocityPerTick, int fuseTicks) {
        BombletEntity b = new BombletEntity(ModernWarfareRegistries.BOMBLET, level);
        b.setPos(pos.x, pos.y, pos.z);
        b.setDeltaMovement(velocityPerTick);
        b.fuse = fuseTicks;
        level.addFreshEntity(b);
        return b;
    }

    /** A dropped bomblet: detonates on first contact (once armed), with a long backstop fuse. */
    public static BombletEntity dropImpactFuzed(ServerLevel level, Vec3 pos, Vec3 velocityPerTick) {
        BombletEntity b = scatter(level, pos, velocityPerTick, 200);
        b.impactFuzed = true;
        return b;
    }

    /**
     * Where a bomblet dropped at {@code start} with {@code velPerTick} (blocks/tick) will land —
     * the CCIP bomb-sight's job. Ticks the same ballistic fall as {@link #tick} against the world's
     * block collision and returns the first contact point (or the path's end if it never hits).
     */
    public static Vec3 projectImpact(Level level, Vec3 start, Vec3 velPerTick) {
        Vec3 pos = start;
        Vec3 vel = velPerTick;
        for (int i = 0; i < MAX_PROJECTION_TICKS; i++) {
            vel = vel.add(0, -GRAVITY, 0).scale(DRAG);
            Vec3 next = pos.add(vel);
            BlockHitResult hit = level.clip(new ClipContext(pos, next,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.MISS) {
                return hit.getLocation();
            }
            pos = next;
        }
        return pos;
    }

    @Override
    public void tick() {
        super.tick();
        // Ballistic fall with vanilla collision; bleed horizontal speed once it's down.
        setDeltaMovement(getDeltaMovement().add(0, -GRAVITY, 0).scale(DRAG));
        move(MoverType.SELF, getDeltaMovement());
        if (onGround()) {
            setDeltaMovement(getDeltaMovement().multiply(0.5, 0, 0.5));
        }
        if (level().isClientSide()) {
            if (!onGround()) {
                level().addParticle(ParticleTypes.SMOKE, true, true, getX(), getY() + 0.1, getZ(), 0, 0, 0);
            }
            return;
        }
        boolean impact = impactFuzed && tickCount >= ARM_TICKS
                && (onGround() || horizontalCollision || verticalCollision);
        if (impact || --fuse <= 0) {
            detonate();
        }
    }

    /** Small blast, big fragments. */
    private void detonate() {
        if (level() instanceof ServerLevel server) {
            OverpressureBridge.detonateBomblet(server, getX(), getY(), getZ());
            // Pop the glass right beside it — a short LOS window break (origin lifted off the dirt).
            ImpactEffects.shatterWindows(server, new Vec3(getX(), getY() + 0.5, getZ()), WINDOW_SHATTER_RADIUS);
        }
        for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class,
                getBoundingBox().inflate(FRAG_RADIUS))) {
            double distance = victim.position().distanceTo(position());
            if (distance > FRAG_RADIUS) {
                continue;
            }
            float damage = (float) (FRAG_DAMAGE_CENTRE
                    + (FRAG_DAMAGE_EDGE - FRAG_DAMAGE_CENTRE) * (distance / FRAG_RADIUS));
            victim.hurt(damageSources().explosion(this, null), damage);
        }
        discard();
    }

    @Override
    public ItemStack getItem() {
        return new ItemStack(ModernWarfareRegistries.BOMBLET_ITEM);
    }

    /** The game hides anything this small from 16 blocks on, and then nobody would see them rain down. */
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
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        this.fuse = in.getIntOr("Fuse", 30);
        this.impactFuzed = in.getBooleanOr("ImpactFuzed", false);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putInt("Fuse", fuse);
        out.putBoolean("ImpactFuzed", impactFuzed);
    }
}
