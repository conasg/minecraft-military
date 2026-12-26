package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.mc.client.display.IrisRenderGuard;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.ShellPayloads;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.TowMissileEntity;
import com.conasg.overpressure.mc.client.HeatHaze;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** A missile leaving its tube and flying off on its wire: smoke, flame, the lamp in its tail that the sight follows, and sound. */
final class TowEffects {

    /** From the middle of the missile back to its tail, and forward to where the motor blows out at the sides. */
    private static final double TAIL = 0.60;
    private static final double NOZZLES = 0.16;
    private static final double HUNTER_TAIL = 0.80;
    private static final double RADAR_TAIL = 1.7;
    private static final double TUBE = 1.3;
    private static final double SPACING = 1.1;
    private static final double FLASH_SECONDS = 0.09;
    private static final float PACK_BRIGHTNESS = 0.5f;

    private static final Map<Integer, Vec3> SEEN = new HashMap<>();
    private static final List<Flash> FLASHES = new ArrayList<>();
    private static long lastFrameNanos;
    private static int puffs;

    private TowEffects() {
    }

    private static final class Flash {
        final Vec3 at;
        final float size;
        double age;

        Flash(Vec3 at, float size) {
            this.at = at;
            this.size = size;
        }
    }

    private record Glow(Vec3 at, float size, float green, float blue, float alpha) {
    }

    static void clear() {
        SEEN.clear();
        FLASHES.clear();
    }

    /** A small charge throws it out, and as much gas goes out of the back. */
    static void launch(ShellPayloads.Shot shot, boolean inside, double away) {
        Vec3 way = shot.velocity().normalize();
        Vec3 back = shot.muzzle().subtract(way.scale(TUBE));
        FLASHES.add(new Flash(shot.muzzle(), 1.1f));
        FLASHES.add(new Flash(back, 1.7f));
        for (int i = 0; i < 5; i++) {
            SmokePuffs.add(shot.muzzle(), way.scale(4 + SmokePuffs.RNG.nextDouble() * 7).add(SmokePuffs.jitter(0.7)), 3.2f, 0.15f, 0.8f,
                    0.7f + SmokePuffs.RNG.nextFloat() * 0.6f, SmokePuffs.Look.grey(0.95f, 0.26f), 0f, 0);
        }
        for (int i = 0; i < 26; i++) {
            Vec3 out = way.scale(-3 - SmokePuffs.RNG.nextDouble() * 15);
            SmokePuffs.add(back, out.add(SmokePuffs.jitter(0.5 + out.length() * 0.12)), 2.8f, 0.2f, 1.5f + SmokePuffs.RNG.nextFloat() * 0.8f,
                    1.8f + SmokePuffs.RNG.nextFloat() * 1.8f, SmokePuffs.Look.grey(0.88f, 0.42f).hot(0.7f), 0f, 0);
        }
        ShellEffects.play(inside ? ModernWarfareSounds.TOW_LAUNCH_INSIDE : ModernWarfareSounds.TOW_LAUNCH, shot.muzzle(), 1.0f, inside ? 0 : away);
    }

    /** One that struck something before it could go off breaks up. */
    static void brokeUp(Vec3 at, Vec3 out) {
        for (int i = 0; i < 6; i++) {
            SmokePuffs.add(at, out.scale(1.5).add(SmokePuffs.jitter(1.2)).add(0, 0.5, 0), 2.4f, 0.15f, 0.9f,
                    1.0f + SmokePuffs.RNG.nextFloat(), SmokePuffs.Look.grey(0.5f, 0.4f).hot(0.4f), 0f, 0);
        }
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0L || mc.isPaused() ? 0 : Math.clamp((now - lastFrameNanos) * 1.0E-9, 0, 0.1);
        lastFrameNanos = now;
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        List<Glow> glows = new ArrayList<>();
        Map<Integer, Vec3> seen = new HashMap<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof TowMissileEntity missile) {
                Vec3 at = missile.getPosition(partialTick);
                seen.put(missile.getId(), at);
                follow(missile, at, SEEN.getOrDefault(missile.getId(), at), missile.getViewVector(partialTick), glows);
            } else if (entity instanceof HunterMissileEntity missile) {
                Vec3 at = missile.getPosition(partialTick);
                seen.put(missile.getId(), at);
                trail(missile, at, SEEN.getOrDefault(missile.getId(), at), missile.getViewVector(partialTick), glows);
            }
        }
        SEEN.clear();
        SEEN.putAll(seen);
        for (Flash flash : FLASHES) {
            float left = (float) (1 - flash.age / FLASH_SECONDS);
            glows.add(new Glow(flash.at, flash.size * (0.6f + 0.4f * left), 0.74f, 0.38f, 0.9f * left));
        }
        FLASHES.removeIf(flash -> (flash.age += dt) >= FLASH_SECONDS);
        if (glows.isEmpty()) {
            return;
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        BallisticReentryRenderer.ensureTexturesRegistered();
        float bright = IrisRenderGuard.isShaderPackInUse() ? PACK_BRIGHTNESS : 1f; // packs make anything that glows brighter still
        ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(),
                RenderTypes.entityTranslucentEmissive(BallisticReentryRenderer.REENTRY_GLOW_TEX), (entry, vc) -> {
                    for (Glow g : glows) {
                        BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, g.at, g.size, 1.0f, g.green, g.blue, g.alpha * bright);
                    }
                });
    }

    private static void follow(TowMissileEntity missile, Vec3 at, Vec3 before, Vec3 way, List<Glow> glows) {
        Vec3 tail = at.subtract(way.scale(TAIL));
        if (missile.isSteered()) {
            float flicker = 0.8f + 0.4f * SmokePuffs.RNG.nextFloat();
            glows.add(new Glow(tail, 0.16f, 0.97f, 0.86f, 0.95f));
            glows.add(new Glow(tail, 0.42f * flicker, 0.70f, 0.42f, 0.5f));
        }
        if (!missile.isBurning()) {
            return;
        }
        Vec3 side = way.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 step = at.subtract(before);
        double length = step.length();
        for (int s = -1; s <= 1; s += 2) {
            Vec3 jet = side.scale(s * 0.35).subtract(way).normalize();
            Vec3 nozzle = at.add(way.scale(NOZZLES)).add(side.scale(s * 0.09));
            for (int i = 0; i < 4; i++) {
                glows.add(new Glow(nozzle.add(jet.scale(0.12 + i * 0.22)), 0.24f - 0.04f * i, 0.86f - 0.12f * i, 0.55f - 0.12f * i, 0.85f - 0.16f * i));
            }
            for (double along = SPACING * SmokePuffs.RNG.nextDouble(); along < length; along += SPACING) {
                SmokePuffs.add(nozzle.subtract(way.scale(along)), jet.scale(5).add(SmokePuffs.jitter(0.5)), 3.0f, 0.10f, 0.55f,
                        1.4f + SmokePuffs.RNG.nextFloat() * 1.2f, SmokePuffs.Look.grey(0.85f, 0.24f).hot(0.8f), 0f, ++puffs);
            }
        }
        HeatHaze.addJet(tail, way.reverse(), 0.12f, 2.0f);
    }

    /** One that burns out of its tail and leaves a thin line of smoke. */
    private static void trail(HunterMissileEntity missile, Vec3 at, Vec3 before, Vec3 way, List<Glow> glows) {
        if (!missile.isBurning()) {
            return;
        }
        float big = missile.huntsRadars() ? 1.5f : 1.0f;
        Vec3 tail = at.subtract(way.scale(missile.huntsRadars() ? RADAR_TAIL : HUNTER_TAIL));
        float flicker = 0.85f + 0.3f * SmokePuffs.RNG.nextFloat();
        for (int i = 0; i < 4; i++) {
            glows.add(new Glow(tail.subtract(way.scale(i * 0.28)), (0.42f - 0.07f * i) * flicker * big, 0.86f - 0.12f * i, 0.55f - 0.12f * i, 0.9f - 0.17f * i));
        }
        Vec3 step = at.subtract(before);
        double length = step.length();
        for (double along = SPACING * SmokePuffs.RNG.nextDouble(); along < length; along += SPACING) {
            SmokePuffs.add(tail.subtract(way.scale(along)), way.scale(-4).add(SmokePuffs.jitter(0.4)), 3.0f, 0.16f * big, 0.8f * big,
                    1.8f + SmokePuffs.RNG.nextFloat() * 1.4f, SmokePuffs.Look.grey(0.9f, 0.30f).hot(0.8f), 0f, ++puffs);
        }
        HeatHaze.addJet(tail, way.reverse(), 0.16f, 2.6f);
    }

    /** The rush of one going by. */
    static final class Rush extends AbstractTickableSoundInstance {

        private static final float COASTING = 0.35f;
        private final Entity missile;
        private final BooleanSupplier burning;

        Rush(Entity missile, BooleanSupplier burning) {
            super(ModernWarfareSounds.TOW_FLIGHT, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.missile = missile;
            this.burning = burning;
            looping = true;
            delay = 0;
            volume = 0.0f;
            follow();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (missile.isRemoved()) {
                stop();
                return;
            }
            volume += ((burning.getAsBoolean() ? 1.0f : missile.tickCount > 10 ? COASTING : 0.0f) - volume) * 0.4f;
            follow();
        }

        private void follow() {
            x = missile.getX();
            y = missile.getY();
            z = missile.getZ();
        }
    }
}
