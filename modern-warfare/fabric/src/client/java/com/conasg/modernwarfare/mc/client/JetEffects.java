package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.WingSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.client.HeatHaze;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** The hot air behind a jet, the glow of its afterburner, and the mist its wings leave when it pulls hard. */
final class JetEffects {

    private static final double SEEN_FROM = 500;
    private static final com.conasg.modernwarfare.core.math.Vec3 NOZZLE = new com.conasg.modernwarfare.core.math.Vec3(0, 1.81, -6.5);
    /** Bright knots stand in the flame, each fainter than the last. */
    private static final int KNOTS = 5;
    private static final double KNOTS_APART = 0.75;
    /** Harder than this, in times its weight, the air over the wing tips turns to mist. */
    private static final double MISTS = 2.2;

    private static final int MIST_TICKS = 14;
    private static final int MIST_SHOWS = 120;
    private static final Identifier WHITE = ModernWarfare.id("textures/entity/white.png");
    /** Where the wing tips have been, the latest first. */
    private static final Map<VehicleEntity, Deque<Tips>> TRAILS = new WeakHashMap<>();

    private record Tips(Vec3 left, Vec3 right, float mist) {
    }

    private record Glow(Vec3 at, float size, float green, float blue, float alpha) {
    }

    private JetEffects() {
    }

    static void tick(ClientLevel level, Entity viewer) {
        TRAILS.keySet().removeIf(plane -> plane.isRemoved() || plane.level() != level);
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof VehicleEntity plane) || plane.spec().wing().filter(WingSpec::isJet).isEmpty() || plane.distanceToSqr(viewer) > SEEN_FROM * SEEN_FROM) {
                continue;
            }
            Deque<Tips> trail = TRAILS.computeIfAbsent(plane, p -> new ArrayDeque<>());
            boolean pulls = plane.isFlying() && !plane.damage().isWreck();
            trail.addFirst(new Tips(tip(plane, true, 1), tip(plane, false, 1), pulls ? (float) Math.clamp((plane.load() - MISTS) * 0.5, 0.0, 1.0) : 0));
            while (trail.size() > MIST_TICKS) {
                trail.removeLast();
            }
        }
    }

    private static Vec3 tip(VehicleEntity plane, boolean left, float partialTick) {
        Box hull = plane.spec().bounds();
        return Conv.mc(plane.state(partialTick).toWorld(new com.conasg.modernwarfare.core.math.Vec3(left ? hull.maxX() : hull.minX(), 1.95, -4.2)));
    }

    /** Two ribbons, each turned to face the viewer all along. */
    private static void drawMist(LevelRenderContext ctx, VehicleEntity plane, Vec3 camera, float partialTick) {
        Deque<Tips> trail = TRAILS.get(plane);
        if (trail == null || trail.stream().allMatch(t -> t.mist <= 0)) {
            return;
        }
        List<Tips> along = new ArrayList<>(trail);
        // The newest is where the plane will be at the end of this tick
        along.set(0, new Tips(tip(plane, true, partialTick), tip(plane, false, partialTick), along.getFirst().mist));
        ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucentEmissive(WHITE), (pose, vc) -> {
            for (int side = 0; side < 2; side++) {
                if (plane.damage().isWingLost(side == 0)) {
                    continue;
                }
                for (int i = 0; i + 1 < along.size(); i++) {
                    Vec3 a = (side == 0 ? along.get(i).left : along.get(i).right).subtract(camera);
                    Vec3 b = (side == 0 ? along.get(i + 1).left : along.get(i + 1).right).subtract(camera);
                    Vec3 across = b.subtract(a).cross(a).normalize();
                    float ageA = (i == 0 ? 0 : i - 1 + partialTick) / MIST_TICKS;
                    float ageB = (i + partialTick) / MIST_TICKS;
                    int near = mist(along.get(i).mist, ageA);
                    int far = mist(along.get(i + 1).mist, ageB);
                    if ((near | far) >>> 24 != 0) {
                        edge(vc, pose, a, across, ageA, near, 1);
                        edge(vc, pose, a, across, ageA, near, -1);
                        edge(vc, pose, b, across, ageB, far, -1);
                        edge(vc, pose, b, across, ageB, far, 1);
                    }
                }
            }
        });
    }

    private static int mist(float strength, float age) {
        return Math.round(Math.max(0, strength * (1 - age)) * MIST_SHOWS) << 24 | 0xF4F7FA;
    }

    private static void edge(VertexConsumer vc, PoseStack.Pose pose, Vec3 at, Vec3 across, float age, int colour, int side) {
        double half = side * (0.05 + 0.16 * age);
        vc.addVertex(pose, (float) (at.x + across.x * half), (float) (at.y + across.y * half), (float) (at.z + across.z * half)).setColor(colour).setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        float sunlight = AirframeEffectsRenderer.sunlight(mc.level, partialTick);
        List<Glow> glows = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof VehicleEntity plane) || plane.spec().wing().filter(WingSpec::isJet).isEmpty() || plane.damage().isWreck()) {
                continue;
            }
            drawMist(ctx, plane, camera, partialTick);
            if (plane.rotorSpeed() < 0.15) {
                continue;
            }
            var now = plane.state(partialTick);
            Vec3 tail = Conv.mc(now.toWorld(NOZZLE));
            if (!tail.closerThan(camera, SEEN_FROM)) {
                continue;
            }
            Vec3 back = Conv.mc(now.forward()).reverse();
            float burner = plane.burner();
            HeatHaze.addJet(tail, back, 0.4f, (float) (2 + 5 * plane.rotorSpeed() + 3 * burner));
            float flicker = 0.9f + 0.1f * (float) Math.sin((plane.tickCount + partialTick) * 4.3);
            float light = burner * flicker * (1 - 0.45f * sunlight);
            if (light > 0.03f) {
                glows.add(new Glow(tail, 1.7f, 0.45f, 0.16f, 0.50f * light));
                for (int i = 0; i < KNOTS; i++) {
                    float fades = 1 - i / (float) KNOTS;
                    glows.add(new Glow(tail.add(back.scale(0.35 + i * KNOTS_APART)), 0.20f + 0.22f * fades, 0.80f, 0.58f, 0.85f * light * fades));
                }
            }
        }
        if (glows.isEmpty()) {
            return;
        }
        BallisticReentryRenderer.ensureTexturesRegistered();
        ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucentEmissive(BallisticReentryRenderer.REENTRY_GLOW_TEX), (entry, vc) -> {
            for (Glow g : glows) {
                BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, g.at, g.size, 1.0f, g.green, g.blue, g.alpha);
            }
        });
    }
}
