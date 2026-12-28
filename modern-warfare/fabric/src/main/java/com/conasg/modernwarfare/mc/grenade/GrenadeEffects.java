package com.conasg.modernwarfare.mc.grenade;

import com.conasg.modernwarfare.core.grenade.Dazzle;
import com.conasg.modernwarfare.core.grenade.GrenadeKind;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.effects.OverpressureBridge;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.network.BlastTraumaPayload;
import com.conasg.overpressure.mc.network.OverpressureNetwork;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** What each grenade does when its fuse is through, and while it goes on. */
final class GrenadeEffects {

    private static final double FLASH_REACH = 40;
    /** The fire reaches this far once it has spread, and takes this many ticks to. */
    private static final double FIRE_REACH = 2.6;
    private static final double FIRE_SPREADS = 80;
    private static final double TOUCHES = 1.4;
    private static final int EVERY = 10;
    /** For each time it burns a vehicle, which is twice a second. */
    private static final double MELTS = 4.0;

    private GrenadeEffects() {
    }

    static void start(ServerLevel level, GrenadeEntity grenade) {
        Vec3 at = grenade.position().add(0, 0.15, 0);
        switch (grenade.kind()) {
            case FRAG -> OverpressureBridge.detonateGrenade(level, at.x, at.y, at.z);
            case FLASHBANG -> flash(level, grenade, at);
            case SMOKE -> {
                if (!grenade.isInWater()) {
                    OverpressureBridge.releaseGrenadeSmoke(level, at.x, at.y + 0.2, at.z);
                }
            }
            case TEAR_GAS -> {
                if (!grenade.isInWater()) {
                    OverpressureBridge.releaseTearGas(level, at.x, at.y + 0.2, at.z);
                }
            }
            case INCENDIARY -> burn(level, grenade, 0);
        }
    }

    /** @param ticks since it went off */
    static void goOn(ServerLevel level, GrenadeEntity grenade, int ticks) {
        if (grenade.kind() == GrenadeKind.INCENDIARY && ticks % EVERY == 0) {
            burn(level, grenade, ticks);
        }
    }

    // --- Flashbang ------------------------------------------------------------------------------

    private static void flash(ServerLevel level, GrenadeEntity grenade, Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, ModernWarfareSounds.FLASHBANG, SoundSource.PLAYERS, 6.0f, 1.0f);
        level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), true, true, at.x, at.y + 0.3, at.z, 2, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.FIREWORK, at.x, at.y, at.z, 24, 0.05, 0.05, 0.05, 0.28);
        level.sendParticles(ParticleTypes.WHITE_SMOKE, at.x, at.y + 0.2, at.z, 14, 0.25, 0.2, 0.25, 0.04);
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, grenade.getBoundingBox().inflate(FLASH_REACH), LivingEntity::isAlive)) {
            if (one.isSpectator() || one.is(FlashbangStun.UNAFFECTED)) {
                continue;
            }
            Vec3 eyes = one.getEyePosition();
            boolean inSight = canSee(level, grenade, eyes, at) && !VehicleEntity.isShutIn(one, at);
            Vec3 toward = at.subtract(eyes).normalize();
            Dazzle dazzle = Dazzle.of(eyes.distanceTo(at), one.getLookAngle().dot(toward), inSight);
            if (one instanceof ServerPlayer player) {
                dazzle(player, at, dazzle);
            } else if (one instanceof Mob mob) {
                FlashbangStun.stun(level, mob, dazzle.stuns());
            }
        }
    }

    private static boolean canSee(ServerLevel level, GrenadeEntity grenade, Vec3 eyes, Vec3 at) {
        return level.clip(new ClipContext(eyes, at.add(0, 0.15, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, grenade))
                .getType() == HitResult.Type.MISS;
    }

    private static void dazzle(ServerPlayer player, Vec3 at, Dazzle dazzle) {
        if (dazzle.strength() <= 0) {
            return;
        }
        float hard = (float) dazzle.strength();
        OverpressureNetwork.sendTrauma(player, new BlastTraumaPayload(BlastTraumaPayload.STAGE_PROMPT_FLASH, dazzle.blind() > 0 ? hard : 0.1f * hard,
                dazzle.blind(), false, 0, 0, 0, 0, 0, at.x, at.y, at.z));
        OverpressureNetwork.sendTrauma(player, new BlastTraumaPayload(BlastTraumaPayload.STAGE_SHOCKWAVE, 0, 0, false,
                dazzle.ringing() / 2, 0.7f * hard, 0, 0, 0.35f * hard, at.x, at.y, at.z));
        if (dazzle.ringing() > 0) {
            ServerPlayNetworking.send(player, new RingingPayload(dazzle.ringing(), (float) Math.min(1, dazzle.ringing() / 200.0)));
        }
    }

    // --- Incendiary -----------------------------------------------------------------------------

    private static void burn(ServerLevel level, GrenadeEntity grenade, int ticks) {
        Vec3 at = grenade.position();
        VehicleEntity vehicle = grenade.against();
        if (vehicle != null) {
            vehicle.burn(level, at, MELTS);
        }
        if (grenade.isInWater()) {
            level.sendParticles(ParticleTypes.BUBBLE, at.x, at.y + 0.2, at.z, 14, 0.2, 0.2, 0.2, 0.05);
        }
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, grenade.getBoundingBox().inflate(TOUCHES), LivingEntity::isAlive)) {
            if (!VehicleEntity.isShutIn(one, at)) {
                one.igniteForSeconds(6);
                one.hurtServer(level, level.damageSources().inFire(), 3.0f);
            }
        }
        double reach = 0.5 + (FIRE_REACH - 0.5) * Math.min(1, ticks / FIRE_SPREADS);
        RandomSource random = level.getRandom();
        for (int i = 0; i < 4; i++) {
            double angle = random.nextDouble() * Math.TAU;
            double away = i == 0 ? 0 : reach * Math.sqrt(random.nextDouble());
            light(level, grenade, BlockPos.containing(at.x + Math.cos(angle) * away, at.y + 0.1, at.z + Math.sin(angle) * away));
        }
    }

    /** Sets fire to the ground there, a block higher or a block lower, unless something is in between. */
    private static void light(ServerLevel level, GrenadeEntity grenade, BlockPos near) {
        for (int dy : new int[]{0, 1, -1}) {
            BlockPos pos = near.above(dy);
            BlockState state = level.getBlockState(pos);
            if ((!state.isAir() && !state.canBeReplaced()) || !state.getFluidState().isEmpty() || state.getBlock() instanceof BaseFireBlock) {
                continue;
            }
            BlockState fire = BaseFireBlock.getState(level, pos);
            if (fire.canSurvive(level, pos) && canSee(level, grenade, Vec3.atCenterOf(pos), grenade.position().add(0, 0.2, 0))) {
                level.setBlock(pos, fire, Block.UPDATE_ALL);
                return;
            }
        }
    }
}
