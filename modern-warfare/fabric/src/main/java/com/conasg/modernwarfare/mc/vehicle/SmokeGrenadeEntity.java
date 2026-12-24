package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** A smoke grenade thrown by a vehicle. It bursts after a moment, wherever it is. */
public final class SmokeGrenadeEntity extends Entity implements ItemSupplier {

    private static final double GRAVITY = 0.05;
    private static final double DRAG = 0.98;
    private static final int FUSE = 26;

    /** Grenades fired together, which make one cloud between them: a separate one each would be too many to draw. */
    static final class Volley {
        private final int size;
        private final List<Vec3> bursts = new ArrayList<>();

        Volley(int size) {
            this.size = size;
        }

        private void burst(ServerLevel level, Vec3 at) {
            bursts.add(at);
            if (bursts.size() == size) {
                OverpressureBridge.releaseSmokeScreen(level, bursts);
            }
        }
    }

    private int fuse = FUSE;
    @Nullable
    private Volley volley;

    public SmokeGrenadeEntity(EntityType<? extends SmokeGrenadeEntity> type, Level level) {
        super(type, level);
    }

    static void fire(ServerLevel level, Vec3 from, Vec3 velocity, Volley volley) {
        SmokeGrenadeEntity grenade = new SmokeGrenadeEntity(ModernWarfareRegistries.SMOKE_GRENADE, level);
        grenade.setPos(from);
        grenade.setDeltaMovement(velocity);
        grenade.volley = volley;
        grenade.fuse += level.getRandom().nextInt(4);
        level.addFreshEntity(grenade);
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(getDeltaMovement().add(0, -GRAVITY, 0).scale(DRAG));
        move(MoverType.SELF, getDeltaMovement());
        if (onGround()) {
            setDeltaMovement(getDeltaMovement().multiply(0.6, 0, 0.6));
        }
        if (!(level() instanceof ServerLevel level) || --fuse > 0) {
            return;
        }
        level.sendParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 30, 0.8, 0.6, 0.8, 0.12);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.NEUTRAL, 1.6f, 0.6f);
        Volley together = volley == null ? new Volley(1) : volley;
        together.burst(level, position().add(0, 0.3, 0));
        discard();
    }

    @Override
    public ItemStack getItem() {
        return new ItemStack(ModernWarfareRegistries.SMOKE_GRENADE_ITEM);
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
        fuse = in.getIntOr("Fuse", FUSE);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.putInt("Fuse", fuse);
    }
}
