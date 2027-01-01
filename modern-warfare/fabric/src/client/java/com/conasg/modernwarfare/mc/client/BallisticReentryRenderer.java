package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.ballistic.ReentryRibbonBuilder;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Long-range world-space hypersonic atmospheric reentry &amp; boost visual renderer for heavy
 * ballistic missiles, MIRV reentry vehicles, and MaRV evasive trajectories.
 *
 * <p>Renders every reentry trail as <b>ONE single unbroken, strictly non-overlapping continuous
 * bent ribbon</b> built by {@link ReentryRibbonBuilder} and shaded by a single-pass 2D thermal
 * texture ({@code u} = feathered Gaussian cross-section, {@code v} = thermal cooling from
 * blinding white-gold lance &rarr; molten-orange plasma sheath &rarr; lingering ionized sky scar):
 * <ul>
 *   <li>Because every pixel along the curve is covered by at most ONE quad (exact perspective
 *       exit-edge clamping + single-pass thermal LUT), double-opacity overlap wedges on sharp
 *       MaRV curves are mathematically impossible from any viewing angle.</li>
 *   <li>Uses {@link RenderTypes#entityTranslucentEmissive} ({@code depthWrite = false},
 *       {@code depthTest = LEQUAL}) so Overpressure's depth-aware volumetric fireballs and
 *       mushroom clouds naturally engulf the lower streak from the inside out while terrain
 *       still occludes it cleanly.</li>
 * </ul>
 */
public final class BallisticReentryRenderer {

    private static final Identifier REENTRY_THERMAL_TEX = ModernWarfare.id("dynamic/reentry_thermal");
    public static final Identifier REENTRY_GLOW_TEX = ModernWarfare.id("dynamic/reentry_glow");

    private static final double VIEW_DISTANCE = 640.0;
    private static final double REENTRY_FLASH_DURATION_SEC = 0.85;
    private static final double WAKE_LINGER_SEC = 8.5;
    private static final double BOOST_LINGER_SEC = 4.5;
    private static final double NODE_MIN_STEP = 1.2;
    /** From the middle of the ballistic missile's model to its engine. */
    private static final double BOOSTER_NOZZLE = 2.42;
    private static final int MAX_NODES_PER_TRACK = 260;

    private static final Map<Integer, ReentryTrack> REENTRY_TRACKS = new HashMap<>();
    private static final Map<Integer, BoostTrack> BOOST_TRACKS = new HashMap<>();
    private static double simTimeSec = 0.0;
    private static long lastFrameNanos = 0L;
    private static boolean texturesRegistered = false;

    private BallisticReentryRenderer() {}

    static void clear() {
        REENTRY_TRACKS.clear();
        BOOST_TRACKS.clear();
        simTimeSec = 0.0;
        lastFrameNanos = 0L;
    }

    public static void ensureTexturesRegistered() {
        if (texturesRegistered) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getTextureManager() == null) {
            return;
        }
        texturesRegistered = true;
        mc.getTextureManager().register(REENTRY_THERMAL_TEX,
                new DynamicTexture(() -> "mw_reentry_thermal", buildThermalRibbonTexture(256)));
        mc.getTextureManager().register(REENTRY_GLOW_TEX,
                new DynamicTexture(() -> "mw_reentry_glow", buildRadialGlowTexture(128)));
    }

    static void submit(LevelRenderContext ctx) {
        if (com.conasg.modernengineering.mc.client.display.IrisRenderGuard.isShadowPass()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        ensureTexturesRegistered();

        long now = System.nanoTime();
        double dt = lastFrameNanos == 0L ? 0.016 : Math.min(0.05, Math.max(0.0, (now - lastFrameNanos) * 1.0E-9));
        lastFrameNanos = now;
        if (!mc.isPaused()) {
            simTimeSec += dt;
        }

        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);

        // 1. Sample live heavy ballistic entities into persistent world-space tracks
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof BallisticMissileEntity missile) || !missile.isClientHeavyBallistic()) {
                continue;
            }
            Vec3 pos = missile.getPosition(partialTick);
            Vec3 vel = missile.getDeltaMovement().scale(20.0);

            if (missile.isClientReentry()) {
                updateReentryTrack(missile, pos, vel, dt);
            } else if (missile.isClientBoosting() && missile.isMotorBurning()) {
                updateBoostTrack(missile, pos, vel);
            }
        }

        // 2. Age out finished tracks & complete ground-impact plunge for entities removed on impact tick
        pruneReentryTracks(level);
        pruneBoostTracks();

        if (REENTRY_TRACKS.isEmpty() && BOOST_TRACKS.isEmpty()) {
            return;
        }

        PoseStack poseStack = new PoseStack();
        SubmitNodeCollector collector = ctx.submitNodeCollector();

        // Pass 1: ONE single-pass unbroken non-overlapping thermal ribbon per missile (depthWrite = false!)
        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(REENTRY_THERMAL_TEX), (entry, vc) -> {
            Matrix4f pose = entry.pose();
            for (ReentryTrack track : REENTRY_TRACKS.values()) {
                if (isTrackVisible(track, camera)) {
                    renderReentryRibbon(vc, entry, pose, camera, track);
                }
            }
            for (BoostTrack boost : BOOST_TRACKS.values()) {
                if (boost.headPos.closerThan(camera, VIEW_DISTANCE)) {
                    renderBoostRibbon(vc, entry, pose, camera, boost);
                }
            }
        });
        poseStack.popPose();

        // Pass 2: Soft circular Gaussian glows — reentry plasma ignition flash & bow-shock head (depthWrite = false!)
        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(REENTRY_GLOW_TEX), (entry, vc) -> {
            Matrix4f pose = entry.pose();
            for (ReentryTrack track : REENTRY_TRACKS.values()) {
                if (isTrackVisible(track, camera)) {
                    renderReentryGlows(vc, entry, pose, camera, track);
                }
            }
            for (BoostTrack boost : BOOST_TRACKS.values()) {
                if (boost.alive && boost.headPos.closerThan(camera, VIEW_DISTANCE)) {
                    float dScale = distanceScale(boost.headPos.distanceTo(camera), 2.0f);
                    drawSoftHalo(vc, entry, pose, camera, boost.headPos, 2.2f * dScale, 1.0f, 0.72f, 0.28f, 0.72f);
                    drawSoftHalo(vc, entry, pose, camera, boost.headPos, 0.95f * dScale, 1.0f, 0.98f, 0.88f, 0.96f);
                }
            }
        });
        poseStack.popPose();
    }

    private static void updateReentryTrack(BallisticMissileEntity missile, Vec3 pos, Vec3 vel, double dt) {
        int id = missile.getId();
        ReentryTrack track = REENTRY_TRACKS.get(id);
        Vec3 dir = resolveDir(vel, track != null ? track.headPos : null, pos);

        if (track == null) {
            track = new ReentryTrack(id, pos, dir, simTimeSec, missile.isClientMarv(), missile.isClientAirburst());
            REENTRY_TRACKS.put(id, track);
        }

        // Estimate lateral G-load from direction turn rate (boosts thermal brightness smoothly along MaRV bends)
        float gFlare = 0.0f;
        if (track.lastDir != null && dt > 1.0E-4) {
            Vec3 dDir = dir.subtract(track.lastDir);
            double turnRate = dDir.length() / Math.max(0.016, dt);
            float targetFlare = Mth.clamp((float) ((turnRate - 0.14) * 1.15), 0.0f, 1.0f);
            gFlare = Mth.lerp(0.32f, track.headGFlare, targetFlare);
        }

        double speed = vel.length();
        if (speed < 5.0 && dt > 1.0E-4) {
            speed = pos.distanceTo(track.headPos) / dt;
        }
        if (speed > 5.0) {
            track.headSpeed = track.headSpeed <= 1.0 ? speed : Mth.lerp(0.25, track.headSpeed, speed);
        }

        track.marv |= missile.isClientMarv();
        track.airburst |= missile.isClientAirburst();
        track.alive = true;
        track.lastSeenSec = simTimeSec;
        track.headPos = pos;
        track.headDir = dir;
        track.lastDir = dir;
        track.headGFlare = gFlare;

        // Sample trail backbone strictly once per 20 Hz entity tick using the confirmed tick-start
        // position (xo, yo, zo) so the live interpolated headPos = getPosition(partialTick) is ALWAYS
        // strictly ahead of track.nodes.getLast() (never doubling back over itself!).
        if (missile.tickCount != track.lastSampledTick) {
            track.lastSampledTick = missile.tickCount;
            Vec3 tickStart = new Vec3(missile.xo, missile.yo, missile.zo);
            if (tickStart.lengthSqr() < 1.0) {
                tickStart = pos;
            }
            if (track.nodes.isEmpty()) {
                track.nodes.add(new TrailNode(tickStart, simTimeSec, gFlare));
            } else {
                Vec3 delta = tickStart.subtract(track.nodes.getLast().pos);
                if (delta.lengthSqr() >= NODE_MIN_STEP * NODE_MIN_STEP && delta.dot(dir) > 0.2) {
                    track.nodes.add(new TrailNode(tickStart, simTimeSec, gFlare));
                    if (track.nodes.size() > MAX_NODES_PER_TRACK) {
                        track.nodes.removeFirst();
                    }
                }
            }
        }
    }

    private static void updateBoostTrack(BallisticMissileEntity missile, Vec3 pos, Vec3 vel) {
        int id = missile.getId();
        BoostTrack track = BOOST_TRACKS.get(id);
        Vec3 dir = resolveDir(vel, track != null ? track.headPos : null, pos);
        Vec3 toNozzle = dir.scale(-BOOSTER_NOZZLE);
        Vec3 flame = pos.add(toNozzle);
        if (track == null) {
            track = new BoostTrack(flame, dir, simTimeSec);
            BOOST_TRACKS.put(id, track);
        }
        track.alive = true;
        track.lastSeenSec = simTimeSec;
        track.headPos = flame;
        track.headDir = dir;
        if (missile.tickCount != track.lastSampledTick) {
            track.lastSampledTick = missile.tickCount;
            Vec3 tickStart = new Vec3(missile.xo, missile.yo, missile.zo);
            if (tickStart.lengthSqr() < 1.0) {
                tickStart = pos;
            }
            tickStart = tickStart.add(toNozzle);
            if (track.nodes.isEmpty() || tickStart.distanceToSqr(track.nodes.getLast().pos) >= 1.6 * 1.6) {
                track.nodes.add(new TrailNode(tickStart, simTimeSec, 0.0f));
                if (track.nodes.size() > 160) {
                    track.nodes.removeFirst();
                }
            }
        }
    }

    private static void pruneReentryTracks(ClientLevel level) {
        Iterator<ReentryTrack> it = REENTRY_TRACKS.values().iterator();
        while (it.hasNext()) {
            ReentryTrack t = it.next();
            boolean vanished = t.alive && (level.getEntity(t.entityId) == null || simTimeSec - t.lastSeenSec > 0.08);
            if (vanished) {
                t.alive = false;
                t.endedAtSec = simTimeSec;
                completeFinalImpactSegment(level, t);
            }
            if (!t.alive && simTimeSec - t.endedAtSec > WAKE_LINGER_SEC) {
                it.remove();
            }
        }
    }

    /**
     * Bridges the final 1–3 ticks of client entity interpolation lag when a fast hypersonic RV
     * impacts and is discarded on the same server tick. Raycasts along {@code track.headDir} so
     * ground-striking warheads stab cleanly all the way into the terrain/crater/fireball, while
     * high-altitude ABM intercepts honestly terminate in mid-air.
     */
    private static void completeFinalImpactSegment(ClientLevel level, ReentryTrack t) {
        Vec3 start = t.headPos;
        Vec3 dir = t.headDir;
        if (t.nodes.isEmpty() || start.subtract(t.nodes.getLast().pos).dot(dir) > 0.25) {
            t.nodes.add(new TrailNode(start, simTimeSec, t.headGFlare));
        } else {
            start = t.nodes.getLast().pos;
        }
        if (dir.y >= -0.10) {
            return;
        }
        double speed = Math.max(110.0, t.headSpeed);
        if (t.airburst) {
            double lead = Math.min(22.0, speed * 0.12);
            Vec3 end = start.add(dir.scale(lead));
            BlockHitResult hit = level.clip(new ClipContext(
                    start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
            Vec3 target = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : end;
            appendInterpolatedTail(t, start, target);
            return;
        }

        // Surface/ground strike: raycast up to ~0.42s of dive distance (covers 3 ticks client lerp + discard tick)
        double maxReach = Math.max(64.0, speed * 0.42);
        Vec3 rayEnd = start.add(dir.scale(maxReach));
        BlockHitResult hit = level.clip(new ClipContext(
                start, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.MISS) {
            // Plunge 2.0 blocks past the surface so the streak seats firmly into the crater/fireball core
            Vec3 grounded = hit.getLocation().add(dir.scale(2.0));
            appendInterpolatedTail(t, start, grounded);
        }
    }

    private static void appendInterpolatedTail(ReentryTrack t, Vec3 from, Vec3 to) {
        double dist = from.distanceTo(to);
        if (dist < 0.35) {
            return;
        }
        int steps = Math.max(2, Math.min(24, (int) Math.ceil(dist / 3.0)));
        for (int s = 1; s <= steps; s++) {
            double frac = (double) s / steps;
            Vec3 p = from.lerp(to, frac);
            t.nodes.add(new TrailNode(p, simTimeSec, t.headGFlare * (float) (1.0 - frac * 0.5)));
            if (t.nodes.size() > MAX_NODES_PER_TRACK) {
                t.nodes.removeFirst();
            }
        }
        t.headPos = to;
    }

    private static void pruneBoostTracks() {
        Iterator<BoostTrack> it = BOOST_TRACKS.values().iterator();
        while (it.hasNext()) {
            BoostTrack t = it.next();
            if (t.alive && simTimeSec - t.lastSeenSec > 0.08) {
                t.alive = false;
                t.endedAtSec = simTimeSec;
            }
            if (!t.alive && simTimeSec - t.endedAtSec > BOOST_LINGER_SEC) {
                it.remove();
            }
        }
    }

    private static boolean isTrackVisible(ReentryTrack track, Vec3 camera) {
        return track.headPos.closerThan(camera, VIEW_DISTANCE)
                || track.entryPos.closerThan(camera, VIEW_DISTANCE);
    }

    /**
     * Renders ONE single unbroken, strictly non-overlapping smoothly bent thermal ribbon via
     * {@link ReentryRibbonBuilder}. Every screen pixel is covered by at most one quad, making
     * double-opacity overlap wedges on MaRV turns impossible.
     */
    private static void renderReentryRibbon(VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose,
                                            Vec3 camera, ReentryTrack track) {
        List<TrailNode> raw = buildActiveNodeList(track);
        if (raw.size() < 2) {
            return;
        }
        List<ReentryRibbonBuilder.Sample> samples = new ArrayList<>(raw.size());
        for (TrailNode node : raw) {
            double age = Math.max(0.0, simTimeSec - node.timeSec);
            Vec3 pos = driftWake(node.pos, age, track.seed);
            samples.add(new ReentryRibbonBuilder.Sample(toCore(pos), age, node.gFlare));
        }

        List<ReentryRibbonBuilder.RibbonSlice> slices = ReentryRibbonBuilder.build(
                samples, toCore(camera), track.alive, track.marv, WAKE_LINGER_SEC);
        if (slices.size() < 2) {
            return;
        }

        int light = LightCoordsUtil.FULL_BRIGHT;
        for (int i = 0; i < slices.size() - 1; i++) {
            ReentryRibbonBuilder.RibbonSlice s0 = slices.get(i);
            ReentryRibbonBuilder.RibbonSlice s1 = slices.get(i + 1);

            float v0 = reentryThermalV(s0.ageSec(), track.marv ? s0.gFlare() : 0.0f);
            float v1 = reentryThermalV(s1.ageSec(), track.marv ? s1.gFlare() : 0.0f);
            float a0 = Mth.clamp(s0.taper() * (1.0f - smoothstep(0.92f, 0.995f, v0)), 0.0f, 1.0f);
            float a1 = Mth.clamp(s1.taper() * (1.0f - smoothstep(0.92f, 0.995f, v1)), 0.0f, 1.0f);
            if (a0 <= 0.004f && a1 <= 0.004f) {
                continue;
            }

            emitRibbonSliceQuad(vc, entry, pose, camera, s0, s1, v0, v1, a0, a1, light);
        }
    }

    private static void renderBoostRibbon(VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose,
                                          Vec3 camera, BoostTrack boost) {
        List<TrailNode> raw = boost.nodes;
        if (raw.size() < 2) {
            return;
        }
        List<ReentryRibbonBuilder.Sample> samples = new ArrayList<>(raw.size() + 1);
        for (TrailNode node : raw) {
            double age = Math.max(0.0, simTimeSec - node.timeSec);
            samples.add(new ReentryRibbonBuilder.Sample(toCore(node.pos), age, 0.0f));
        }
        if (boost.alive && boost.headPos.subtract(raw.getLast().pos).dot(boost.headDir) > 0.25) {
            samples.add(new ReentryRibbonBuilder.Sample(toCore(boost.headPos), 0.0, 0.0f));
        }
        List<ReentryRibbonBuilder.RibbonSlice> slices = ReentryRibbonBuilder.build(
                samples, toCore(camera), boost.alive, false, BOOST_LINGER_SEC);
        if (slices.size() < 2) {
            return;
        }

        int light = LightCoordsUtil.FULL_BRIGHT;
        for (int i = 0; i < slices.size() - 1; i++) {
            ReentryRibbonBuilder.RibbonSlice s0 = slices.get(i);
            ReentryRibbonBuilder.RibbonSlice s1 = slices.get(i + 1);
            float v0 = boostThermalV(s0.ageSec());
            float v1 = boostThermalV(s1.ageSec());
            float a0 = Mth.clamp(0.88f * s0.taper() * (1.0f - smoothstep(0.92f, 0.995f, v0)), 0.0f, 1.0f);
            float a1 = Mth.clamp(0.88f * s1.taper() * (1.0f - smoothstep(0.92f, 0.995f, v1)), 0.0f, 1.0f);
            if (a0 <= 0.004f && a1 <= 0.004f) {
                continue;
            }
            emitRibbonSliceQuad(vc, entry, pose, camera, s0, s1, v0, v1, a0, a1, light);
        }
    }

    private static void emitRibbonSliceQuad(
            VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose, Vec3 camera,
            ReentryRibbonBuilder.RibbonSlice s0, ReentryRibbonBuilder.RibbonSlice s1,
            float v0, float v1, float a0, float a1, int light) {
        com.conasg.modernwarfare.core.math.Vec3 l0 = s0.left();
        com.conasg.modernwarfare.core.math.Vec3 r0 = s0.right();
        com.conasg.modernwarfare.core.math.Vec3 l1 = s1.left();
        com.conasg.modernwarfare.core.math.Vec3 r1 = s1.right();

        // One quad only, or the glow doubles up. Wound to face the camera: the game shades its back much darker.
        com.conasg.modernwarfare.core.math.Vec3 facing = l1.sub(l0).cross(r1.sub(l0));
        if (facing.dot(new com.conasg.modernwarfare.core.math.Vec3(camera.x, camera.y, camera.z).sub(l0)) >= 0.0) {
            ribbonVertex(vc, entry, pose, camera, l0, 0.0f, v0, a0, light);
            ribbonVertex(vc, entry, pose, camera, l1, 0.0f, v1, a1, light);
            ribbonVertex(vc, entry, pose, camera, r1, 1.0f, v1, a1, light);
            ribbonVertex(vc, entry, pose, camera, r0, 1.0f, v0, a0, light);
        } else {
            ribbonVertex(vc, entry, pose, camera, r0, 1.0f, v0, a0, light);
            ribbonVertex(vc, entry, pose, camera, r1, 1.0f, v1, a1, light);
            ribbonVertex(vc, entry, pose, camera, l1, 0.0f, v1, a1, light);
            ribbonVertex(vc, entry, pose, camera, l0, 0.0f, v0, a0, light);
        }
    }

    private static void ribbonVertex(VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose, Vec3 camera,
                                     com.conasg.modernwarfare.core.math.Vec3 at, float u, float v, float a, int light) {
        vc.addVertex(pose, (float) (at.x() - camera.x), (float) (at.y() - camera.y), (float) (at.z() - camera.z))
                .setColor(1.0f, 1.0f, 1.0f, a).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0f, 1f, 0f);
    }

    /**
     * Renders ONLY the atmospheric reentry plasma ignition flash at entry altitude and the
     * blazing bow-shock head glow hugging the live nose — zero discrete blobs along the curve!
     */
    private static void renderReentryGlows(VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose,
                                           Vec3 camera, ReentryTrack track) {
        // 1. Atmospheric Reentry Plasma Flash (searing orange-white ignition bloom high in the sky!)
        double flashAge = simTimeSec - track.entryTimeSec;
        if (flashAge >= 0.0 && flashAge < REENTRY_FLASH_DURATION_SEC) {
            float tNorm = (float) (flashAge / REENTRY_FLASH_DURATION_SEC);
            float rise = Math.min(1.0f, tNorm / 0.09f);
            float decay = (float) Math.pow(Math.max(0.0, 1.0 - tNorm), 1.45);
            float intensity = rise * decay;
            if (intensity > 0.01f) {
                float distScale = distanceScale(track.entryPos.distanceTo(camera), 2.5f);
                float outerR = (6.5f + 16.0f * (float) Math.sqrt(tNorm)) * distScale;
                float midR = (4.0f + 8.5f * (float) Math.sqrt(tNorm)) * distScale;
                float coreR = (2.4f + 3.6f * rise) * distScale * (1.0f - 0.50f * tNorm);

                drawSoftHalo(vc, entry, pose, camera, track.entryPos, outerR, 1.0f, 0.34f, 0.04f, 0.62f * intensity);
                drawSoftHalo(vc, entry, pose, camera, track.entryPos, midR, 1.0f, 0.68f, 0.16f, 0.86f * intensity);
                drawSoftHalo(vc, entry, pose, camera, track.entryPos, coreR, 1.0f, 0.98f, 0.90f, Math.min(1.0f, 1.15f * intensity));
            }
        }

        // 2. Blazing bow-shock head glow hugging the live plunging RV nose
        if (track.alive) {
            float distScale = distanceScale(track.headPos.distanceTo(camera), 2.2f);
            float gBoost = track.marv ? (1.0f + 0.45f * track.headGFlare) : 1.0f;
            float s = distScale * gBoost;

            drawSoftHalo(vc, entry, pose, camera, track.headPos, 3.4f * s, 1.0f, 0.38f, 0.05f, 0.65f);
            drawSoftHalo(vc, entry, pose, camera, track.headPos, 1.85f * s, 1.0f, 0.78f, 0.28f, 0.90f);
            drawSoftHalo(vc, entry, pose, camera, track.headPos, 0.90f * s, 1.0f, 0.99f, 0.94f, 1.0f);
        }
    }

    /** Emits one camera-facing Gaussian billboard quad using {@link #REENTRY_GLOW_TEX}. */
    public static void drawSoftHalo(VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose,
                                     Vec3 camera, Vec3 center, float halfSize,
                                     float r, float g, float b, float a) {
        if (a <= 0.005f || halfSize <= 0.01f) {
            return;
        }
        Vec3 toCam = camera.subtract(center);
        double len = toCam.length();
        Vec3 view = len > 1.0E-4 ? toCam.scale(1.0 / len) : new Vec3(0, 0, 1);
        Vec3 upRef = Math.abs(view.y) < 0.92 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        // Wound to face the camera: the game shades the back of a quad much darker
        Vec3 right = upRef.cross(view).normalize().scale(halfSize);
        Vec3 up = view.cross(right);

        float cx = (float) (center.x - camera.x);
        float cy = (float) (center.y - camera.y);
        float cz = (float) (center.z - camera.z);
        float rx = (float) right.x, ry = (float) right.y, rz = (float) right.z;
        float ux = (float) up.x, uy = (float) up.y, uz = (float) up.z;

        int light = LightCoordsUtil.FULL_BRIGHT;
        vc.addVertex(pose, cx - rx - ux, cy - ry - uy, cz - rz - uz)
                .setColor(r, g, b, a).setUv(0.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0f, 1f, 0f);
        vc.addVertex(pose, cx + rx - ux, cy + ry - uy, cz + rz - uz)
                .setColor(r, g, b, a).setUv(1.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0f, 1f, 0f);
        vc.addVertex(pose, cx + rx + ux, cy + ry + uy, cz + rz + uz)
                .setColor(r, g, b, a).setUv(1.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0f, 1f, 0f);
        vc.addVertex(pose, cx - rx + ux, cy - ry + uy, cz - rz + uz)
                .setColor(r, g, b, a).setUv(0.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0f, 1f, 0f);
    }

    private static List<TrailNode> buildActiveNodeList(ReentryTrack track) {
        List<TrailNode> pts = track.nodes;
        boolean appendHead = track.alive && !pts.isEmpty()
                && track.headPos.subtract(pts.getLast().pos).dot(track.headDir) > 0.25;
        if (!appendHead) {
            return pts;
        }
        List<TrailNode> out = new ArrayList<>(pts.size() + 1);
        out.addAll(pts);
        out.add(new TrailNode(track.headPos, simTimeSec, track.headGFlare));
        return out;
    }

    /** Maps trail age (seconds) &amp; MaRV G-flare to thermal texture coordinate {@code v in [0.01..0.99]}. */
    private static float reentryThermalV(double ageSec, float gFlare) {
        double a = Math.max(0.0, ageSec);
        float v;
        if (a <= 0.65) {
            v = 0.01f + (float) (a / 0.65) * 0.21f;
        } else if (a <= 2.20) {
            v = 0.22f + (float) ((a - 0.65) / 1.55) * 0.30f;
        } else {
            v = 0.52f + (float) Math.min(1.0, (a - 2.20) / (WAKE_LINGER_SEC - 2.20)) * 0.47f;
        }
        if (gFlare > 0.0f) {
            v -= gFlare * 0.14f;
        }
        return Mth.clamp(v, 0.01f, 0.99f);
    }

    /** Maps boost exhaust plume age into the warm-smoke upper half of the thermal LUT. */
    private static float boostThermalV(double ageSec) {
        float t = Mth.clamp((float) (Math.max(0.0, ageSec) / BOOST_LINGER_SEC), 0.0f, 1.0f);
        return Mth.lerp(t, 0.50f, 0.99f);
    }

    private static float distanceScale(double dist, float maxBoost) {
        return 1.0f + Mth.clamp((float) ((dist - 55.0) / 220.0), 0.0f, maxBoost);
    }

    private static Vec3 driftWake(Vec3 pos, double ageSec, long seed) {
        if (ageSec <= 0.12) {
            return pos;
        }
        double drift = Math.min(4.5, (ageSec - 0.12) * 0.42);
        double windAng = ((seed & 0xFF) / 255.0) * Math.PI * 2.0;
        return pos.add(Math.cos(windAng) * drift, drift * 0.18, Math.sin(windAng) * drift);
    }

    private static Vec3 resolveDir(Vec3 vel, Vec3 prevPos, Vec3 pos) {
        if (vel.lengthSqr() > 1.0) {
            return vel.normalize();
        }
        if (prevPos != null) {
            Vec3 delta = pos.subtract(prevPos);
            if (delta.lengthSqr() > 1.0E-5) {
                return delta.normalize();
            }
        }
        return new Vec3(0.0, -1.0, 0.0);
    }

    private static com.conasg.modernwarfare.core.math.Vec3 toCore(Vec3 v) {
        return new com.conasg.modernwarfare.core.math.Vec3(v.x, v.y, v.z);
    }

    // --- Procedural Single-Pass 2D Thermal Ribbon & Radial Glow Textures ---

    /**
     * Bakes all three visual reentry layers (incandescent white-gold core lance, fiery molten-orange
     * plasma sheath, and lingering pale ionized ablation contrail) into ONE 2D RGBA lookup texture:
     * <ul>
     *   <li>{@code u in [0..1]}: feathered Gaussian cross-section ({@code 0.5} = center spine, {@code 0/1} = alpha 0).</li>
     *   <li>{@code v in [0..1]}: thermal cooling from searing hypersonic wake ({@code 0.0}) to dissipated scar ({@code 1.0}).</li>
     * </ul>
     */
    private static NativeImage buildThermalRibbonTexture(int size) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, size, size, false);
        for (int y = 0; y < size; y++) {
            float v = (y + 0.5f) / size; // 0 = white-hot nose wake .. 1 = cooled faded contrail

            float coreLife = (float) Math.pow(Mth.clamp(1.0f - v / 0.28f, 0.0f, 1.0f), 1.45);
            float plasmaLife = (float) Math.pow(Mth.clamp(1.0f - v / 0.58f, 0.0f, 1.0f), 1.35);
            float scarLife = (float) Math.pow(Mth.clamp(1.0f - v / 0.985f, 0.0f, 1.0f), 1.55);

            // Plasma cools from fiery amber-orange -> deep incandescent orange-red
            float pCool = Mth.clamp(v / 0.52f, 0.0f, 1.0f);
            float pr = 1.00f;
            float pg = Mth.lerp(pCool, 0.56f, 0.24f);
            float pb = Mth.lerp(pCool, 0.11f, 0.04f);

            // Lingering contrail cools from warm amber-ash -> soft silvery-grey ionized smoke
            float sCool = Mth.clamp((v - 0.16f) / 0.52f, 0.0f, 1.0f);
            float sr = Mth.lerp(sCool, 0.90f, 0.72f);
            float sg = Mth.lerp(sCool, 0.50f, 0.67f);
            float sb = Mth.lerp(sCool, 0.24f, 0.64f);

            for (int x = 0; x < size; x++) {
                float u = (x + 0.5f) / size;
                float d = Math.abs(u * 2.0f - 1.0f); // 0 at center spine .. 1 at outer border
                float edgeMask = 1.0f - smoothstep(0.56f, 0.96f, d);

                // Strictly transparent outer border columns so linear sampling never leaks hard edges
                if (edgeMask <= 1.0E-4f || scarLife <= 1.0E-4f) {
                    img.setPixel(x, y, 0);
                    continue;
                }

                // Narrow blinding core inside wider orange plasma inside feathered ionized contrail
                float wCore = (float) Math.exp(-d * d * 17.5f) * coreLife;
                float wPlasma = (float) Math.exp(-d * d * 5.6f) * plasmaLife;
                float wScar = (float) Math.exp(-d * d * 2.5f) * scarLife;

                // Smooth energy-weighted RGB blend across core -> plasma -> contrail
                float sumW = wCore * 2.2f + wPlasma * 1.15f + wScar * 0.45f + 1.0E-5f;
                float r = (1.00f * wCore * 2.2f + pr * wPlasma * 1.15f + sr * wScar * 0.45f) / sumW;
                float g = (0.99f * wCore * 2.2f + pg * wPlasma * 1.15f + sg * wScar * 0.45f) / sumW;
                float b = (0.91f * wCore * 2.2f + pb * wPlasma * 1.15f + sb * wScar * 0.45f) / sumW;

                // Single-pass opacity: bright crisp lance near nose, soft delicate smoke trail further back
                float alpha = Mth.clamp((wCore * 0.96f + wPlasma * 0.76f + wScar * 0.34f) * edgeMask, 0.0f, 0.98f);

                int ia = Math.max(0, Math.min(255, Math.round(alpha * 255.0f)));
                int ir = Math.max(0, Math.min(255, Math.round(Mth.clamp(r, 0.0f, 1.0f) * 255.0f)));
                int ig = Math.max(0, Math.min(255, Math.round(Mth.clamp(g, 0.0f, 1.0f) * 255.0f)));
                int ib = Math.max(0, Math.min(255, Math.round(Mth.clamp(b, 0.0f, 1.0f) * 255.0f)));
                img.setPixel(x, y, (ia << 24) | (ir << 16) | (ig << 8) | ib);
            }
        }
        return img;
    }

    private static NativeImage buildRadialGlowTexture(int size) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, size, size, false);
        float half = size * 0.5f;
        for (int y = 0; y < size; y++) {
            float ny = (y + 0.5f - half) / half;
            for (int x = 0; x < size; x++) {
                float nx = (x + 0.5f - half) / half;
                float r = Mth.sqrt(nx * nx + ny * ny);
                float core = (float) Math.exp(-r * r * 6.8f);
                float halo = (float) Math.exp(-r * r * 2.1f) * 0.48f;
                float mask = 1.0f - smoothstep(0.72f, 0.98f, r);
                float alpha = Mth.clamp((core + halo) * mask, 0.0f, 1.0f);
                int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0f)));
                img.setPixel(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        return img;
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private record TrailNode(Vec3 pos, double timeSec, float gFlare) {}

    private static final class ReentryTrack {
        final int entityId;
        final long seed;
        final Vec3 entryPos;
        final double entryTimeSec;
        boolean marv;
        boolean airburst;
        boolean alive = true;
        int lastSampledTick = Integer.MIN_VALUE;
        double lastSeenSec;
        double endedAtSec;
        double headSpeed;
        Vec3 headPos;
        Vec3 headDir;
        Vec3 lastDir;
        float headGFlare;
        final List<TrailNode> nodes = new ArrayList<>(64);

        ReentryTrack(int entityId, Vec3 entryPos, Vec3 dir, double nowSec, boolean marv, boolean airburst) {
            this.entityId = entityId;
            this.seed = entityId * 6364136223846793005L + 1442695040888963407L;
            this.entryPos = entryPos;
            this.entryTimeSec = nowSec;
            this.lastSeenSec = nowSec;
            this.headPos = entryPos;
            this.headDir = dir;
            this.lastDir = dir;
            this.marv = marv;
            this.airburst = airburst;
            this.nodes.add(new TrailNode(entryPos, nowSec, 0.0f));
        }
    }

    private static final class BoostTrack {
        boolean alive = true;
        int lastSampledTick = Integer.MIN_VALUE;
        double lastSeenSec;
        double endedAtSec;
        Vec3 headPos;
        Vec3 headDir;
        final List<TrailNode> nodes = new ArrayList<>(64);

        BoostTrack(Vec3 pos, Vec3 dir, double nowSec) {
            this.headPos = pos;
            this.headDir = dir;
            this.lastSeenSec = nowSec;
            this.nodes.add(new TrailNode(pos, nowSec, 0.0f));
        }
    }
}
