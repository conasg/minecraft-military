package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.mc.client.ClientTraumaState;
import com.conasg.overpressure.mc.client.HeatHaze;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Everything a rocket motor does to the air. A missile is thrown out of its tube in a burst of cold gas,
 * slows, then lights: flash, flame, dust driven off the ground, and a smoke trail that hangs in the sky.
 * All of it follows from what the client sees the missile do, so nothing extra is sent for it.
 */
final class LaunchEffects {

    /**
     * Each kind of motor: distance from the middle of the model to the nozzle, height of the centreline
     * above the entity's feet, size of the smoke and flame, how long it smokes (a jet only smokes while
     * its booster burns), and whether the flame is drawn here.
     */
    private enum Motor {
        SAM(1.26, 0.0, 0.85f, 60f, true),
        ABM(2.10, 0.0, 1.25f, 60f, true),
        ARTILLERY(1.32, 0.0, 0.80f, 60f, true),
        GUIDED_ROCKET(1.94, 0.0, 1.05f, 60f, true),
        TACTICAL_MISSILE(1.98, 0.0, 1.70f, 60f, true),
        BALLISTIC(2.42, 0.0, 1.90f, 60f, false),
        CRUISE(2.04, 0.34, 1.10f, 1.7f, true),
        /** Its booster is under it, in the cradle: see {@code NOZZLE} in build_kamikaze_drone.py. */
        ATTACK_DRONE(0.21, 0.265, 0.75f, 0.9f, true);

        private static final double DRONE_BOOSTER_BELOW = 0.34;

        private final double tail;
        private final double lift;
        private final float size;
        private final float smokeSeconds;
        private final boolean flame;

        Motor(double tail, double lift, float size, float smokeSeconds, boolean flame) {
            this.tail = tail;
            this.lift = lift;
            this.size = size;
            this.smokeSeconds = smokeSeconds;
            this.flame = flame;
        }

        /** Whether it burns from the start, instead of being thrown out of its tube first. */
        private boolean leavesLit() {
            return this == ARTILLERY || this == GUIDED_ROCKET || this == TACTICAL_MISSILE;
        }

        @Nullable
        static Motor of(CruiseMissileEntity missile) {
            if (missile instanceof OwaDroneEntity) {
                return ATTACK_DRONE;
            }
            return switch (CruiseMissileRenderer.Airframe.of(missile)) {
                case SAM -> SAM;
                case ABM -> ABM;
                case ARTILLERY, INCENDIARY_ROCKET, MINE_ROCKET -> ARTILLERY;
                case GUIDED_ROCKET -> GUIDED_ROCKET;
                case TACTICAL_MISSILE -> TACTICAL_MISSILE;
                case BALLISTIC -> BALLISTIC;
                case CRUISE -> CRUISE;
                case REENTRY, SHELL, MORTAR_ROUND, THERMITE_SHELL, MINE_SHELL, SMOKE_SHELL, FLARE_SHELL, THERMITE_ROUND,
                     SMOKE_ROUND, FLARE_ROUND, BOMB -> null;
            };
        }
    }

    private static final class Track {
        Vec3 nozzle = Vec3.ZERO;
        double litAt = -1.0;
        double lastSeen;
        double unspent;
        int puffs;
    }

    /** Gas still curling out of a tube after the missile has gone. */
    private record Wisp(Vec3 mouth, float size, double until) {
    }

    private record Glow(Vec3 pos, float size, float red, float green, float blue, float alpha) {
    }

    private static final double VIEW_DISTANCE = 460.0;
    private static final double SOUND_BLOCKS_PER_TICK = BlastPhysics.SPEED_OF_SOUND_M_S / 20.0;
    /** Faster than this (blocks per tick) it did not just come out of a tube. */
    private static final double TUBE_EXIT_SPEED = 1.3;
    private static final double GROUND_REACH = 18.0;
    private static final double WISP_SECONDS = 1.6;
    private static final float SUSTAIN_AFTER = 3.0f;
    private static final float FLASH_SECONDS = 0.20f;

    private static final SmokePuffs.Look COLD_GAS = SmokePuffs.Look.grey(0.96f, 0.42f);
    private static final SmokePuffs.Look EXHAUST = SmokePuffs.Look.grey(0.90f, 0.62f).hot(0.9f);

    private static final Map<Integer, Track> TRACKS = new HashMap<>();
    private static final List<Wisp> WISPS = new ArrayList<>();
    private static double now;
    private static long lastFrameNanos;

    private LaunchEffects() {
    }

    static void clear() {
        TRACKS.clear();
        WISPS.clear();
        SmokePuffs.clear();
        WreckageEffects.clear();
        lastFrameNanos = 0L;
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        long nanos = System.nanoTime();
        double dt = lastFrameNanos == 0L || mc.isPaused() ? 0.0
                : Math.min(0.1, Math.max(0.0, (nanos - lastFrameNanos) * 1.0E-9));
        lastFrameNanos = nanos;
        now += dt;

        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        SmokePuffs.update(dt);
        List<Glow> glows = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof CruiseMissileEntity missile) {
                Motor motor = Motor.of(missile);
                if (motor != null) {
                    follow(level, missile, motor, partialTick, camera, glows);
                }
            }
        }
        TRACKS.values().removeIf(track -> now - track.lastSeen > 0.5);
        curlFromTubes(dt);
        WreckageEffects.update(level, dt, (pos, size, alpha) ->
                glows.add(new Glow(pos, size, 1.0f, 0.55f, 0.16f, alpha)));

        float daylight = AirframeEffectsRenderer.sunlight(level, partialTick);
        SmokePuffs.submit(ctx.submitNodeCollector(), camera, 0.95f * (0.10f + 0.90f * daylight));
        if (!glows.isEmpty()) {
            BallisticReentryRenderer.ensureTexturesRegistered();
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(),
                    RenderTypes.entityTranslucentEmissive(BallisticReentryRenderer.REENTRY_GLOW_TEX), (entry, vc) -> {
                        for (Glow g : glows) {
                            BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, g.pos,
                                    g.size + (float) g.pos.distanceTo(camera) * 0.004f,
                                    g.red, g.green, g.blue, g.alpha);
                        }
                    });
        }
    }

    private static void follow(ClientLevel level, CruiseMissileEntity missile, Motor motor, float partialTick,
                               Vec3 camera, List<Glow> glows) {
        Vec3 perTick = missile.getDeltaMovement();
        double speed = perTick.length();
        Vec3 forward = missile.nose(partialTick);
        Vec3 nozzle = missile.getPosition(partialTick).add(0.0, motor.lift, 0.0).subtract(forward.scale(motor.tail));
        if (motor == Motor.ATTACK_DRONE) {
            nozzle = nozzle.add(OwaDroneEntity.belly(forward).scale(Motor.DRONE_BOOSTER_BELOW));
        }
        boolean lit = missile.isMotorBurning();

        Track track = TRACKS.get(missile.getId());
        if (speed < 0.02) { // waiting on its rail, or a display model
            if (track == null) {
                track = new Track();
                TRACKS.put(missile.getId(), track);
            }
            track.nozzle = nozzle;
            track.lastSeen = now;
            return;
        }
        if (track == null) {
            track = new Track();
            track.nozzle = nozzle;
            TRACKS.put(missile.getId(), track);
            if (!lit && perTick.y > 0.3 && speed < TUBE_EXIT_SPEED) {
                popFromTube(missile.position(), motor);
            } else if (lit && missile.tickCount < 5 && (motor.leavesLit() || motor == Motor.SAM)) { // a plane's missile is lit as it goes
                ignite(level, nozzle, forward, motor); // leaves the rail already burning
                track.litAt = now;
            } else if (lit) {
                track.litAt = now - SUSTAIN_AFTER; // came into view mid-flight
            }
        }
        track.lastSeen = now;
        if (lit && track.litAt < 0.0) {
            track.litAt = now;
            ignite(level, nozzle, forward, motor);
        }
        if (nozzle.closerThan(camera, VIEW_DISTANCE)) {
            float burning = lit ? (float) (now - track.litAt) : -1f;
            if (lit && burning <= motor.smokeSeconds) {
                trail(track, nozzle, forward, motor, burning, camera);
                if (motor.flame) {
                    flame(glows, nozzle, forward, motor, burning);
                }
                HeatHaze.addJet(nozzle, forward.reverse(), 0.24f * motor.size, 5.0f * motor.size);
            } else if (!lit && perTick.y > 0.0 && speed < TUBE_EXIT_SPEED && SmokePuffs.RNG.nextInt(3) == 0) {
                // dragging a little of the tube's gas along as it coasts
                SmokePuffs.add(nozzle.add(SmokePuffs.jitter(0.08)), perTick.scale(6.0), 2.5f,
                        0.15f * motor.size, 0.8f * motor.size, 1.4f, SmokePuffs.Look.grey(0.96f, 0.22f), 0f, 0);
            }
        }
        track.nozzle = nozzle;
    }

    private static void trail(Track track, Vec3 nozzle, Vec3 forward, Motor motor, float burning, Vec3 camera) {
        Vec3 step = nozzle.subtract(track.nozzle);
        double length = step.length();
        if (length > 60.0) {
            track.unspent = 0.0;
            return;
        }
        // Boosting makes thick smoke, cruising on the sustainer a thin line
        boolean boosting = burning < SUSTAIN_AFTER || motor == Motor.BALLISTIC;
        double spacing = Math.max((boosting ? 0.62 : 0.95) * motor.size, nozzle.distanceTo(camera) * 0.008);
        double at = spacing - track.unspent;
        while (at <= length) {
            Vec3 pos = track.nozzle.add(step.scale(at / length)).add(SmokePuffs.jitter(0.05 * motor.size));
            Vec3 blown = forward.scale(-9.0 * motor.size).add(SmokePuffs.jitter(0.9 * motor.size));
            float swell = (boosting ? 1.55f : 0.95f) + SmokePuffs.RNG.nextFloat() * 0.7f;
            SmokePuffs.add(pos, blown, 3.2f, 0.20f * motor.size, swell * motor.size,
                    (boosting ? 6.0f : 4.0f) + SmokePuffs.RNG.nextFloat() * 3.0f, EXHAUST, 0f, ++track.puffs);
            at += spacing;
        }
        track.unspent = length - (at - spacing);
    }

    private static void flame(List<Glow> glows, Vec3 nozzle, Vec3 forward, Motor motor, float burning) {
        float flicker = 0.88f + 0.24f * SmokePuffs.RNG.nextFloat();
        float size = motor.size * (burning < SUSTAIN_AFTER ? 1.0f : 0.72f) * flicker;
        for (int i = 0; i < 6; i++) { // a tapering row of glows reads as one tongue of fire
            float back = i / 5f;
            glows.add(new Glow(nozzle.subtract(forward.scale(back * 2.1 * size)), size * (0.36f - 0.20f * back),
                    1.0f, 0.92f - 0.42f * back, 0.70f - 0.58f * back, 0.95f - 0.45f * back));
        }
        glows.add(new Glow(nozzle.subtract(forward.scale(0.5 * size)), size * 1.25f, 1.0f, 0.55f, 0.18f, 0.40f));
        if (burning < FLASH_SECONDS) {
            float flash = 1f - burning / FLASH_SECONDS;
            glows.add(new Glow(nozzle, motor.size * 4.5f * (0.5f + 0.5f * flash), 1.0f, 0.82f, 0.52f, flash));
        }
    }

    /** Compressed gas throws the missile out: a fat white burst, a collar of it rolling off the tube, a thump. */
    private static void popFromTube(Vec3 mouth, Motor motor) {
        float size = motor.size;
        int plume = Math.round(26 * size) + 10;
        for (int i = 0; i < plume; i++) {
            double up = 3.0 + SmokePuffs.RNG.nextDouble() * 13.0;
            Vec3 velocity = new Vec3(0, up, 0).add(SmokePuffs.jitter(1.0 + up * 0.10));
            SmokePuffs.add(mouth.add(SmokePuffs.jitter(0.12)).add(0, -0.4, 0), velocity, 2.4f, 0.25f * size,
                    (1.0f + SmokePuffs.RNG.nextFloat()) * size, 1.8f + SmokePuffs.RNG.nextFloat() * 2.2f, COLD_GAS, 0f, 0);
        }
        int collar = Math.round(16 * size) + 6;
        for (int i = 0; i < collar; i++) {
            double angle = SmokePuffs.RNG.nextDouble() * Math.PI * 2.0;
            double out = 4.0 + SmokePuffs.RNG.nextDouble() * 4.0;
            SmokePuffs.add(mouth.add(0, -0.45, 0), new Vec3(Math.cos(angle) * out, 0.6, Math.sin(angle) * out), 2.6f,
                    0.25f * size, (1.1f + SmokePuffs.RNG.nextFloat() * 0.8f) * size,
                    2.0f + SmokePuffs.RNG.nextFloat() * 1.8f, COLD_GAS, 0f, 0);
        }
        WISPS.add(new Wisp(mouth.add(0, -0.45, 0), size, now + WISP_SECONDS));
        play(ModernWarfareSounds.COLD_LAUNCH, mouth, 1.0f, motor == Motor.BALLISTIC ? 0.72f : 1.0f);
    }

    private static void curlFromTubes(double dt) {
        for (Iterator<Wisp> it = WISPS.iterator(); it.hasNext(); ) {
            Wisp wisp = it.next();
            double left = wisp.until - now;
            if (left <= 0.0) {
                it.remove();
            } else if (SmokePuffs.RNG.nextDouble() < dt * 22.0 * left / WISP_SECONDS) {
                SmokePuffs.add(wisp.mouth.add(SmokePuffs.jitter(0.15)), new Vec3(0, 1.6, 0).add(SmokePuffs.jitter(0.3)),
                        0.8f, 0.2f * wisp.size, 0.9f * wisp.size, 2.4f, SmokePuffs.Look.grey(0.94f, 0.30f), 0f, 0);
            }
        }
    }

    /** The motor lights: flash, roar, and the jet scouring whatever is beneath it. */
    private static void ignite(ClientLevel level, Vec3 nozzle, Vec3 forward, Motor motor) {
        for (int i = 0; i < Math.round(12 * motor.size); i++) {
            SmokePuffs.add(nozzle, forward.scale(-6.0 - SmokePuffs.RNG.nextDouble() * 14.0).add(SmokePuffs.jitter(1.6)),
                    2.6f, 0.3f * motor.size, (1.6f + SmokePuffs.RNG.nextFloat()) * motor.size,
                    3.5f + SmokePuffs.RNG.nextFloat() * 3.0f, EXHAUST, 0f, 0);
        }
        BlockHitResult hit = level.clip(new ClipContext(nozzle, nozzle.subtract(forward.scale(GROUND_REACH)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.MISS) {
            scour(level, hit, 1.0 - nozzle.distanceTo(hit.getLocation()) / GROUND_REACH, motor);
        }

        switch (motor) {
            case SAM -> play(ModernWarfareSounds.INTERCEPTOR_LAUNCH, nozzle, 1.0f, 1.0f);
            case ABM -> play(ModernWarfareSounds.INTERCEPTOR_LAUNCH, nozzle, 1.0f, 0.82f);
            case ARTILLERY -> play(ModernWarfareSounds.INTERCEPTOR_LAUNCH, nozzle, 0.9f, 1.2f);
            case GUIDED_ROCKET -> play(ModernWarfareSounds.INTERCEPTOR_LAUNCH, nozzle, 1.0f, 0.92f);
            case TACTICAL_MISSILE -> play(ModernWarfareSounds.INTERCEPTOR_LAUNCH, nozzle, 1.0f, 0.66f);
            case BALLISTIC -> play(ModernWarfareSounds.INTERCEPTOR_LAUNCH, nozzle, 1.0f, 0.62f);
            case CRUISE -> play(ModernWarfareSounds.MISSILE_LAUNCH, nozzle, 1.0f, 1.0f);
            case ATTACK_DRONE -> play(ModernWarfareSounds.OWA_LAUNCH, nozzle, 1.0f, 1.0f);
        }
        double distance = ears().distanceTo(nozzle);
        double shakeRange = 34.0 * motor.size;
        if (motor.size > 1.0f && distance < shakeRange) {
            ClientTraumaState.addGroundRumble((float) (0.30 * motor.size * (1.0 - distance / shakeRange)), 1.4f);
        }
    }

    private static void scour(ClientLevel level, BlockHitResult hit, double strength, Motor motor) {
        BlockPos ground = hit.getBlockPos();
        int colour = level.getBlockState(ground).getMapColor(level, ground).col;
        // Mostly dry earth, with only a hint of whatever is on top
        float r = 0.62f + 0.12f * (colour >> 16 & 0xFF) / 255f;
        float g = 0.56f + 0.12f * (colour >> 8 & 0xFF) / 255f;
        float b = 0.47f + 0.12f * (colour & 0xFF) / 255f;
        SmokePuffs.Look dust = new SmokePuffs.Look(r, g, b, 0.46f, 0f);
        Vec3 at = hit.getLocation().add(0, 0.25, 0);
        int count = (int) Math.round(46 * strength * motor.size);
        for (int i = 0; i < count; i++) {
            double angle = SmokePuffs.RNG.nextDouble() * Math.PI * 2.0;
            double out = (5.0 + SmokePuffs.RNG.nextDouble() * 11.0) * (0.5 + 0.5 * strength);
            SmokePuffs.add(at.add(SmokePuffs.jitter(0.2)), new Vec3(Math.cos(angle) * out,
                            0.8 + SmokePuffs.RNG.nextDouble() * 1.6, Math.sin(angle) * out), 1.9f,
                    0.35f, (1.5f + SmokePuffs.RNG.nextFloat() * 1.2f) * (0.6f + 0.4f * motor.size),
                    2.6f + SmokePuffs.RNG.nextFloat() * 2.6f, i % 3 == 0 ? COLD_GAS : dust, 0f, 0);
        }
    }

    /** Plays a sound when it would have crossed the distance to the listener. */
    private static void play(SoundEvent sound, Vec3 at, float volume, float pitch) {
        SimpleSoundInstance instance = new SimpleSoundInstance(sound, SoundSource.BLOCKS, volume,
                pitch * (0.97f + 0.06f * SmokePuffs.RNG.nextFloat()), RandomSource.create(), at.x, at.y, at.z);
        Minecraft.getInstance().getSoundManager()
                .playDelayed(instance, Mth.floor(ears().distanceTo(at) / SOUND_BLOCKS_PER_TICK));
    }

    private static Vec3 ears() {
        return Minecraft.getInstance().getSoundManager().getListenerTransform().position();
    }
}
