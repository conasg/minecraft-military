package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.overpressure.mc.client.HeatHaze;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What gives an incoming cruise missile or attack drone away: shimmering air behind the engine, the glow
 * up a jet's tailpipe, and a flash of sunlight off the fuselage when the angle is right.
 */
final class AirframeEffectsRenderer {

    private static final double VIEW_DISTANCE = 320.0;
    private static final double MIN_FLIGHT_SPEED = 6.0;
    /** Height of the fuselage centreline above the entity's feet. */
    private static final double CENTRELINE = 0.34;
    /** Glare spreads in the eye, so bright points keep some size on screen however far away they are. */
    private static final float GLARE_PER_BLOCK = 0.011f;
    private static final double CRUISE_TAIL = 2.04;
    private static final double OWA_TAIL = 1.40;

    private record Halo(Vec3 pos, float size, float r, float g, float b, float alpha) {}

    private AirframeEffectsRenderer() {}

    static void submit(LevelRenderContext ctx) {
        if (com.conasg.modernengineering.mc.client.display.IrisRenderGuard.isShadowPass()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        float sunlight = sunlight(level, partialTick);
        Vec3 sun = sunDirection(level);

        List<Halo> halos = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof CruiseMissileEntity missile) || missile instanceof BallisticMissileEntity
                    || missile.isInterceptor()) {
                continue;
            }
            Vec3 velocity = missile.getDeltaMovement().scale(20.0);
            Vec3 body = missile.getPosition(partialTick).add(0.0, CENTRELINE, 0.0);
            if (!missile.isMotorBurning() || velocity.length() < MIN_FLIGHT_SPEED
                    || !body.closerThan(camera, VIEW_DISTANCE)) {
                continue;
            }
            Vec3 forward = missile.nose(partialTick);
            boolean jet = !(missile instanceof OwaDroneEntity);
            Vec3 tail = body.subtract(forward.scale(jet ? CRUISE_TAIL : OWA_TAIL));
            HeatHaze.addJet(tail, forward.reverse(), jet ? 0.42f : 0.20f, jet ? 9.0f : 2.5f);

            Vec3 toCamera = camera.subtract(body);
            double distance = toCamera.length();
            toCamera = toCamera.scale(1.0 / Math.max(distance, 1.0e-3));
            if (jet) {
                addTailpipeGlow(halos, tail, forward, toCamera, sunlight, distance, missile.tickCount + partialTick);
            }
            addGlint(halos, body, forward, toCamera, sun, sunlight, distance);
        }
        if (halos.isEmpty()) {
            return;
        }
        BallisticReentryRenderer.ensureTexturesRegistered();
        PoseStack poseStack = new PoseStack();
        ctx.submitNodeCollector().submitCustomGeometry(poseStack,
                RenderTypes.entityTranslucentEmissive(BallisticReentryRenderer.REENTRY_GLOW_TEX), (entry, vc) -> {
                    for (Halo h : halos) {
                        BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, h.pos, h.size,
                                h.r, h.g, h.b, h.alpha);
                    }
                });
    }

    /** Only visible from behind, where you look into the nozzle; daylight all but hides it. */
    private static void addTailpipeGlow(List<Halo> halos, Vec3 tail, Vec3 forward, Vec3 toCamera,
                                        float sunlight, double distance, float time) {
        float behind = Mth.clamp((float) (toCamera.dot(forward.reverse()) + 0.05) / 0.60f, 0.0f, 1.0f);
        float strength = behind * (1.0f - 0.55f * sunlight) * (0.90f + 0.10f * Mth.sin(time * 2.9f));
        if (strength > 0.03f) {
            float size = 0.45f + (float) distance * GLARE_PER_BLOCK;
            halos.add(new Halo(tail, size * 2.4f, 1.0f, 0.42f, 0.12f, 0.60f * strength));
            halos.add(new Halo(tail, size, 1.0f, 0.80f, 0.52f, strength));
        }
    }

    /**
     * Sunlight mirrored off the side of a long cylinder: it flares when the line halfway between sun and
     * viewer is square to the fuselage, which happens for an instant as the missile pitches or turns.
     */
    private static void addGlint(List<Halo> halos, Vec3 body, Vec3 forward, Vec3 toCamera, Vec3 sun,
                                 float sunlight, double distance) {
        if (sunlight < 0.15f) {
            return;
        }
        Vec3 half = sun.add(toCamera);
        if (half.lengthSqr() < 1.0e-4) {
            return;
        }
        double off = half.normalize().dot(forward) / 0.22;
        float glint = (float) Math.exp(-off * off) * sunlight;
        if (glint > 0.03f) {
            float size = 0.40f + (float) distance * 1.4f * GLARE_PER_BLOCK;
            Vec3 skin = body.add(toCamera.scale(1.3)); // on the side facing the viewer, clear of the wings
            halos.add(new Halo(skin, size, 1.0f, 0.97f, 0.90f, 0.55f * glint));
            halos.add(new Halo(skin, size * 0.38f, 1.0f, 1.0f, 1.0f, 0.95f * glint));
        }
    }

    static float sunlight(ClientLevel level, float partialTick) {
        float clear = 1.0f - 0.9f * level.getRainLevel(partialTick);
        return Mth.clamp(1.0f - level.getSkyDarken() / 5.0f, 0.0f, 1.0f) * clear;
    }

    private static Vec3 sunDirection(ClientLevel level) {
        double angle = Math.toRadians(level.environmentAttributes().getDimensionValue(EnvironmentAttributes.SUN_ANGLE));
        return new Vec3(-Math.sin(angle), Math.max(0.05, Math.cos(angle)), 0.0).normalize();
    }
}
