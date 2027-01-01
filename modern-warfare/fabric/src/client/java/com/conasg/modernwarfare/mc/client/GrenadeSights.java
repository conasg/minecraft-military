package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.grenade.GrenadeKind;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** What comes out of a grenade that burns or smokes, and the sound of it. */
final class GrenadeSights {

    private static final double SEEN_FROM = 160.0;
    private static final Map<Integer, Hiss> HISSING = new HashMap<>();

    private GrenadeSights() {
    }

    static void clear() {
        HISSING.clear();
    }

    static void tick(Minecraft mc, ClientLevel level, Entity viewer) {
        HISSING.values().removeIf(Hiss::isStopped);
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof GrenadeEntity grenade) || !grenade.isWorking() || grenade.distanceToSqr(viewer) > SEEN_FROM * SEEN_FROM) {
                continue;
            }
            if (!HISSING.containsKey(grenade.getId()) && !grenade.isInWater()) {
                Hiss hiss = new Hiss(grenade);
                HISSING.put(grenade.getId(), hiss);
                mc.getSoundManager().play(hiss);
            }
            if (grenade.isInWater()) {
                continue;
            }
            switch (grenade.kind()) {
                case INCENDIARY -> burn(level, grenade);
                case SMOKE -> {
                    jet(grenade, SmokePuffs.Look.grey(1.4f, 0.6f));
                    if (!grenade.onGround()) { // out of a shell, still on its way down
                        Vec3 half = grenade.getDeltaMovement().scale(-0.5);
                        for (int i = 0; i < 2; i++) {
                            SmokePuffs.add(grenade.position().add(half.scale(i)).add(SmokePuffs.jitter(0.08)), SmokePuffs.jitter(0.2), 0.8f, 0.35f, 1.5f,
                                    2.6f + SmokePuffs.RNG.nextFloat(), SmokePuffs.Look.grey(1.3f, 0.55f), 0, 0);
                        }
                    }
                }
                case TEAR_GAS -> jet(grenade, new SmokePuffs.Look(1.15f, 1.22f, 1.08f, 0.5f, 0));
                default -> {
                }
            }
        }
    }

    /** White-hot, throwing sparks. */
    private static void burn(ClientLevel level, GrenadeEntity grenade) {
        Vec3 at = grenade.position().add(0, 0.12, 0);
        for (int i = 0; i < 3; i++) {
            Vec3 way = new Vec3(SmokePuffs.RNG.nextGaussian() * 0.5, 1.6 + SmokePuffs.RNG.nextFloat(), SmokePuffs.RNG.nextGaussian() * 0.5);
            SmokePuffs.add(at.add(SmokePuffs.jitter(0.06)), way, 1.4f, 0.10f, 0.34f, 0.34f, new SmokePuffs.Look(1.9f, 1.55f, 1.0f, 0.95f, 0.6f), 0, 0);
        }
        if (SmokePuffs.RNG.nextInt(2) == 0) {
            SmokePuffs.add(at.add(0, 0.5, 0), new Vec3(0, 2.0, 0), 0.4f, 0.22f, 1.5f, 3.0f + SmokePuffs.RNG.nextFloat() * 2, SmokePuffs.Look.grey(1.3f, 0.42f), 0, 0);
        }
        for (int i = 0; i < 2; i++) {
            level.addParticle(ParticleTypes.FIREWORK, at.x, at.y, at.z, SmokePuffs.RNG.nextGaussian() * 0.09, 0.08 + SmokePuffs.RNG.nextFloat() * 0.16,
                    SmokePuffs.RNG.nextGaussian() * 0.09);
        }
        if (SmokePuffs.RNG.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.LAVA, at.x, at.y, at.z, 0, 0, 0);
        }
    }

    private static void jet(GrenadeEntity grenade, SmokePuffs.Look look) {
        double yaw = Math.toRadians(grenade.getYRot());
        Vec3 out = new Vec3(Math.cos(yaw), 0.8, Math.sin(yaw)).scale(2.4);
        SmokePuffs.add(grenade.position().add(0, 0.12, 0), out.add(SmokePuffs.jitter(0.25)), 1.6f, 0.07f, 0.9f, 1.3f, look, 0, 0);
    }

    /** Goes on for as long as the grenade does, and dies away over its last moments. */
    private static final class Hiss extends AbstractTickableSoundInstance {
        private static final float LOUD = 0.9f;
        private final GrenadeEntity grenade;

        Hiss(GrenadeEntity grenade) {
            super(grenade.kind() == GrenadeKind.INCENDIARY ? ModernWarfareSounds.INCENDIARY_BURN
                            : grenade.isCanister() ? ModernWarfareSounds.SMOKE_CANISTER : ModernWarfareSounds.GRENADE_HISS,
                    SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.grenade = grenade;
            looping = true;
            delay = 0;
            volume = 0.01f;
            follow();
        }

        @Override
        public void tick() {
            boolean goesOn = !grenade.isRemoved() && grenade.isWorking() && !grenade.isInWater();
            volume = goesOn ? Math.min(LOUD, volume + 0.15f) : volume - 0.06f;
            if (volume <= 0) {
                stop();
            }
            follow();
        }

        private void follow() {
            x = grenade.getX();
            y = grenade.getY();
            z = grenade.getZ();
        }
    }
}
