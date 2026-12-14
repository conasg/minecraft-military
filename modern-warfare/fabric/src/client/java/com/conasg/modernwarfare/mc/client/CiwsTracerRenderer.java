package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Client-side C-RAM / Phalanx visual & audio FX engine:
 * <ul>
 *   <li>Manages positional 3D looping {@link CiwsSoundInstance} BRRRRRRT + echo tail audio.</li>
 *   <li>Simulates high-speed 20mm glowing orange-gold tracer streaks arcing across the sky with
 *       authentic dispersion, subtle gravity drop, directional star-plume muzzle flash, and M940
 *       self-destruct starburst flashes at intercept range — rendered via OIT-backed
 *       {@link RenderTypes#lightning()}.</li>
 * </ul>
 */
final class CiwsTracerRenderer {

    private static final double VIEW_DISTANCE = 220.0;
    private static final double TRACER_SPEED = CiwsBlockEntity.PROJECTILE_SPEED;
    private static final double TRACER_GRAVITY = 6.0;
    private static final double SPAWN_INTERVAL_SEC = 0.022; // ~45 glowing tracer streaks/sec
    private static final double STREAK_LENGTH = 3.4;
    private static final double SPREAD_RAD = Math.toRadians(1.35);

    private static final List<TracerBolt> TRACERS = new ArrayList<>();
    private static final List<AirburstFlash> FLASHES = new ArrayList<>();
    private static final Map<BlockPos, CiwsSoundInstance> ACTIVE_SOUNDS = new HashMap<>();
    private static final Map<BlockPos, Double> SPAWN_ACCUM = new HashMap<>();
    private static final Random RNG = new Random();
    private static long lastFrameNanos;

    private CiwsTracerRenderer() {
    }

    static void clear() {
        TRACERS.clear();
        FLASHES.clear();
        ACTIVE_SOUNDS.clear();
        SPAWN_ACCUM.clear();
        CiwsRenderer.clearSlewCache();
        lastFrameNanos = 0L;
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) {
            return;
        }
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0L ? 0.016 : Math.min(0.05, Math.max(0.0, (now - lastFrameNanos) * 1.0E-9));
        lastFrameNanos = now;

        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        PoseStack poseStack = new PoseStack();
        SubmitNodeCollector collector = ctx.submitNodeCollector();

        // 1. Update sound instances, spawn fresh tracer streaks, and draw directional muzzle flashes
        List<BlockPos> firingPositions = new ArrayList<>();
        for (CiwsBlockEntity ciws : CiwsBlockEntity.clientCiws()) {
            if (ciws.isRemoved() || ciws.getLevel() != level) {
                continue;
            }
            BlockPos pos = ciws.getBlockPos();
            if (!ciws.isFiring()) {
                ACTIVE_SOUNDS.remove(pos);
                SPAWN_ACCUM.remove(pos);
                continue;
            }
            firingPositions.add(pos);

            // Start seamless positional BRRRRRRT loop if not already playing
            CiwsSoundInstance sound = ACTIVE_SOUNDS.get(pos);
            if (sound == null || sound.isStopped()) {
                sound = new CiwsSoundInstance(ciws);
                ACTIVE_SOUNDS.put(pos, sound);
                mc.getSoundManager().play(sound);
            }

            Vec3 pivot = ciws.muzzleWorldPos();
            CiwsRenderer.AimVector slewed = CiwsRenderer.resolveSlewedAim(ciws, partialTick);
            Vec3 dir = slewed.dir();
            double targetDist = slewed.targetDist();
            // Barrel tips sit ~1.08 blocks forward of the gun gimbal pivot
            Vec3 muzzleTip = pivot.add(dir.scale(1.08));

            // Spawn luminous 20mm tracer rounds along the smoothly slewed barrel line
            double acc = SPAWN_ACCUM.getOrDefault(pos, 0.0) + dt;
            int spawned = 0;
            while (acc >= SPAWN_INTERVAL_SEC && spawned < 3) {
                acc -= SPAWN_INTERVAL_SEC;
                spawned++;
                Vec3 spreadDir = applySpread(dir);
                double maxRange = Math.min(CiwsBlockEntity.RANGE + 18.0,
                        targetDist + 6.0 + RNG.nextDouble() * 14.0);
                double maxLife = maxRange / TRACER_SPEED;
                TRACERS.add(new TracerBolt(muzzleTip, spreadDir.scale(TRACER_SPEED), maxLife));
            }
            SPAWN_ACCUM.put(pos, acc);

            // Flickering directional Vulcan flame plume + radial star flash at the 6-barrel tip
            if (muzzleTip.closerThan(camera, VIEW_DISTANCE)) {
                float flashScale = 0.80f + RNG.nextFloat() * 0.45f;
                float roll = RNG.nextFloat() * Mth.TWO_PI;
                poseStack.pushPose();
                poseStack.translate(muzzleTip.x - camera.x, muzzleTip.y - camera.y, muzzleTip.z - camera.z);
                collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (entry, vc) ->
                        drawMuzzleFlash(vc, entry.pose(), (float) dir.x, (float) dir.y, (float) dir.z,
                                flashScale, roll));
                poseStack.popPose();
            }
        }
        ACTIVE_SOUNDS.keySet().retainAll(firingPositions);

        // 2. Step tracers & M940 airburst starbursts
        if (!mc.isPaused()) {
            Iterator<TracerBolt> it = TRACERS.iterator();
            while (it.hasNext()) {
                TracerBolt bolt = it.next();
                bolt.age += dt;
                bolt.vel = bolt.vel.add(0.0, -TRACER_GRAVITY * dt, 0.0);
                bolt.pos = bolt.pos.add(bolt.vel.scale(dt));
                if (bolt.age >= bolt.maxAge) {
                    if (FLASHES.size() < 96) {
                        FLASHES.add(new AirburstFlash(bolt.pos, 0.13, RNG.nextLong()));
                    }
                    it.remove();
                }
            }
            Iterator<AirburstFlash> fit = FLASHES.iterator();
            while (fit.hasNext()) {
                AirburstFlash f = fit.next();
                f.age += dt;
                if (f.age >= f.maxAge) {
                    fit.remove();
                }
            }
        }

        if (TRACERS.isEmpty() && FLASHES.isEmpty()) {
            return;
        }

        // 3. Batch-render every glowing tracer streak + starburst self-destruct pop
        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (entry, vc) -> {
            Matrix4f pose = entry.pose();
            for (TracerBolt bolt : TRACERS) {
                if (!bolt.pos.closerThan(camera, VIEW_DISTANCE)) {
                    continue;
                }
                double speed = bolt.vel.length();
                if (speed < 1.0) {
                    continue;
                }
                double tailLen = Math.min(STREAK_LENGTH, speed * bolt.age);
                Vec3 tail = bolt.pos.subtract(bolt.vel.scale(tailLen / speed));
                float x0 = (float) (tail.x - camera.x);
                float y0 = (float) (tail.y - camera.y);
                float z0 = (float) (tail.z - camera.z);
                float x1 = (float) (bolt.pos.x - camera.x);
                float y1 = (float) (bolt.pos.y - camera.y);
                float z1 = (float) (bolt.pos.z - camera.z);

                // Blazing orange-red atmospheric streak + hot white-gold tracer core
                drawStreak(vc, pose, x0, y0, z0, x1, y1, z1, 0.068f, 1.0f, 0.36f, 0.06f, 0.45f);
                drawStreak(vc, pose, x0, y0, z0, x1, y1, z1, 0.026f, 1.0f, 0.92f, 0.62f, 0.92f);
            }
            for (AirburstFlash f : FLASHES) {
                if (!f.pos.closerThan(camera, VIEW_DISTANCE)) {
                    continue;
                }
                float life = (float) Math.max(0.0, 1.0 - f.age / f.maxAge);
                float cx = (float) (f.pos.x - camera.x);
                float cy = (float) (f.pos.y - camera.y);
                float cz = (float) (f.pos.z - camera.z);
                drawAirburstStar(vc, pose, cx, cy, cz, f.seed, life);
            }
        });
        poseStack.popPose();
    }

    private static Vec3 applySpread(Vec3 dir) {
        double sx = (RNG.nextDouble() - 0.5) * 2.0 * SPREAD_RAD;
        double sy = (RNG.nextDouble() - 0.5) * 2.0 * SPREAD_RAD;
        double sz = (RNG.nextDouble() - 0.5) * 2.0 * SPREAD_RAD;
        return dir.add(sx, sy, sz).normalize();
    }

    /**
     * Draws a directional tapered 20mm Vulcan flame plume along the barrel axis plus short radial
     * star petals at the muzzle tip — completely organic and cube-free.
     */
    private static void drawMuzzleFlash(VertexConsumer vc, Matrix4f pose,
                                        float ux, float uy, float uz,
                                        float scale, float baseRoll) {
        // Build orthonormal basis (rx, ry, rz) and (sx, sy, sz) perpendicular to barrel dir u
        float ax = Math.abs(uy) < 0.92f ? 0f : 1f;
        float ay = Math.abs(uy) < 0.92f ? 1f : 0f;
        float rx = -uz * ay;
        float ry = uz * ax;
        float rz = ux * ay - uy * ax;
        float rLen = Mth.sqrt(rx * rx + ry * ry + rz * rz);
        rx /= rLen;
        ry /= rLen;
        rz /= rLen;
        float sx = uy * rz - uz * ry;
        float sy = uz * rx - ux * rz;
        float sz = ux * ry - uy * rx;

        // 5 longitudinal flame fins around the barrel axis: outer amber plume + inner white-gold lance
        float plumeLen = 0.85f * scale;
        float outerRadius = 0.16f * scale;
        float coreLen = 0.52f * scale;
        float coreRadius = 0.065f * scale;

        for (int i = 0; i < 5; i++) {
            float angle = baseRoll + i * (Mth.PI / 5.0f);
            float c = Mth.cos(angle);
            float s = Mth.sin(angle);
            float nx = rx * c + sx * s;
            float ny = ry * c + sy * s;
            float nz = rz * c + sz * s;

            // Outer fiery orange-amber flame petal tapering cleanly to a needle point
            drawFlamePetal(vc, pose, ux, uy, uz, nx, ny, nz,
                    -0.05f, plumeLen * 0.24f, plumeLen, outerRadius,
                    1.0f, 0.44f, 0.08f, 0.55f);
            // Inner blinding white-yellow lance
            drawFlamePetal(vc, pose, ux, uy, uz, nx, ny, nz,
                    -0.02f, coreLen * 0.26f, coreLen, coreRadius,
                    1.0f, 0.96f, 0.78f, 0.92f);
        }

        // 4 short sharp radial muzzle-brake star spikes right around the barrel tip
        float starRadius = 0.24f * scale;
        float starHalfW = 0.032f * scale;
        for (int i = 0; i < 4; i++) {
            float angle = baseRoll * 1.3f + i * (Mth.PI * 0.25f);
            float c = Mth.cos(angle);
            float s = Mth.sin(angle);
            float dx = rx * c + sx * s;
            float dy = ry * c + sy * s;
            float dz = rz * c + sz * s;
            // Perpendicular thickness along barrel axis so spike is visible from side AND front
            float tx = ux * starHalfW;
            float ty = uy * starHalfW;
            float tz = uz * starHalfW;
            drawSpike(vc, pose, 0f, 0f, 0f, dx * starRadius, dy * starRadius, dz * starRadius,
                    tx, ty, tz, 1.0f, 0.78f, 0.30f, 0.75f);
            drawSpike(vc, pose, 0f, 0f, 0f, -dx * starRadius, -dy * starRadius, -dz * starRadius,
                    tx, ty, tz, 1.0f, 0.78f, 0.30f, 0.75f);
        }
    }

    /** Draws one double-sided diamond flame fin along axis u with lateral normal n. */
    private static void drawFlamePetal(VertexConsumer vc, Matrix4f pose,
                                       float ux, float uy, float uz,
                                       float nx, float ny, float nz,
                                       float dStart, float dPeak, float dEnd, float peakHalfW,
                                       float r, float g, float b, float a) {
        float x0 = ux * dStart, y0 = uy * dStart, z0 = uz * dStart;
        float xm = ux * dPeak, ym = uy * dPeak, zm = uz * dPeak;
        float x1 = ux * dEnd, y1 = uy * dEnd, z1 = uz * dEnd;
        float wx = nx * peakHalfW, wy = ny * peakHalfW, wz = nz * peakHalfW;

        // Diamond quad (base -> +width -> tip -> -width), double-sided with faded tip
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a);
        vc.addVertex(pose, xm + wx, ym + wy, zm + wz).setColor(r, g, b, a * 0.65f);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, 0.0f);
        vc.addVertex(pose, xm - wx, ym - wy, zm - wz).setColor(r, g, b, a * 0.65f);

        vc.addVertex(pose, xm - wx, ym - wy, zm - wz).setColor(r, g, b, a * 0.65f);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, 0.0f);
        vc.addVertex(pose, xm + wx, ym + wy, zm + wz).setColor(r, g, b, a * 0.65f);
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a);
    }

    /** Draws a single tapered glowing needle spike from (cx,cy,cz) out to (cx+dx,cy+dy,cz+dz). */
    private static void drawSpike(VertexConsumer vc, Matrix4f pose,
                                  float cx, float cy, float cz,
                                  float dx, float dy, float dz,
                                  float tx, float ty, float tz,
                                  float r, float g, float b, float a) {
        float ex = cx + dx, ey = cy + dy, ez = cz + dz;
        vc.addVertex(pose, cx + tx, cy + ty, cz + tz).setColor(r, g, b, a);
        vc.addVertex(pose, cx - tx, cy - ty, cz - tz).setColor(r, g, b, a);
        vc.addVertex(pose, ex, ey, ez).setColor(r, g, b, 0.0f);
        vc.addVertex(pose, ex, ey, ez).setColor(r, g, b, 0.0f);

        vc.addVertex(pose, ex, ey, ez).setColor(r, g, b, 0.0f);
        vc.addVertex(pose, ex, ey, ez).setColor(r, g, b, 0.0f);
        vc.addVertex(pose, cx - tx, cy - ty, cz - tz).setColor(r, g, b, a);
        vc.addVertex(pose, cx + tx, cy + ty, cz + tz).setColor(r, g, b, a);
    }

    /** Draws a 3D M940 self-destruct sky flak starburst with expanding tapered spark rays. */
    private static void drawAirburstStar(VertexConsumer vc, Matrix4f pose,
                                         float cx, float cy, float cz,
                                         long seed, float life) {
        float expand = 0.22f + 0.42f * (1.0f - life);
        long s = seed;
        for (int i = 0; i < 6; i++) {
            s = s * 6364136223846793005L + 1442695040888963407L;
            float vx = (((s >>> 40) & 0xFFFF) / 32768.0f) - 1.0f;
            float vy = (((s >>> 24) & 0xFFFF) / 32768.0f) - 1.0f;
            float vz = (((s >>> 8) & 0xFFFF) / 32768.0f) - 1.0f;
            float len = Mth.sqrt(vx * vx + vy * vy + vz * vz);
            if (len < 1.0E-3f) {
                vx = 1f;
                vy = 0f;
                vz = 0f;
                len = 1f;
            }
            float rayLen = expand * (0.75f + 0.5f * ((s & 0xFF) / 255.0f));
            float dx = vx / len * rayLen;
            float dy = vy / len * rayLen;
            float dz = vz / len * rayLen;

            // Two crossed orthogonal fins per starburst ray
            float halfW = 0.042f * life + 0.012f;
            float ax = Math.abs(vy / len) < 0.9f ? 0f : 1f;
            float ay = Math.abs(vy / len) < 0.9f ? 1f : 0f;
            float px = -(vz / len) * ay;
            float py = (vz / len) * ax;
            float pz = (vx / len) * ay - (vy / len) * ax;
            float pLen = Mth.sqrt(px * px + py * py + pz * pz);
            px = px / pLen * halfW;
            py = py / pLen * halfW;
            pz = pz / pLen * halfW;
            float qx = ((vy / len) * pz - (vz / len) * py);
            float qy = ((vz / len) * px - (vx / len) * pz);
            float qz = ((vx / len) * py - (vy / len) * px);

            // Outer orange spark ray + hot white-gold center spark
            drawSpike(vc, pose, cx, cy, cz, dx, dy, dz, px, py, pz, 1.0f, 0.50f, 0.12f, 0.72f * life);
            drawSpike(vc, pose, cx, cy, cz, dx, dy, dz, qx, qy, qz, 1.0f, 0.50f, 0.12f, 0.72f * life);
            drawSpike(vc, pose, cx, cy, cz, dx * 0.45f, dy * 0.45f, dz * 0.45f,
                    px * 0.55f, py * 0.55f, pz * 0.55f, 1.0f, 0.96f, 0.78f, 0.95f * life);
        }
    }

    private static void drawStreak(VertexConsumer vc, Matrix4f pose,
                                   float x0, float y0, float z0,
                                   float x1, float y1, float z1,
                                   float halfW, float r, float g, float b, float a) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float dist = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 0.02f) {
            return;
        }
        float ux = dx / dist, uy = dy / dist, uz = dz / dist;
        float ax = Math.abs(uy) < 0.95f ? 0f : 1f;
        float ay = Math.abs(uy) < 0.95f ? 1f : 0f;
        float px = -uz * ay;
        float py = uz * ax;
        float pz = ux * ay - uy * ax;
        float pLen = Mth.sqrt(px * px + py * py + pz * pz);
        px = px / pLen * halfW;
        py = py / pLen * halfW;
        pz = pz / pLen * halfW;
        float qx = (uy * pz - uz * py);
        float qy = (uz * px - ux * pz);
        float qz = (ux * py - uy * px);

        // Two orthogonal double-sided glowing ribbons tapering slightly at the tail
        float tailAlpha = a * 0.20f;
        ribbon(vc, pose, x0, y0, z0, x1, y1, z1, px, py, pz, r, g, b, tailAlpha, a);
        ribbon(vc, pose, x0, y0, z0, x1, y1, z1, qx, qy, qz, r, g, b, tailAlpha, a);
    }

    private static void ribbon(VertexConsumer vc, Matrix4f pose,
                               float x0, float y0, float z0, float x1, float y1, float z1,
                               float nx, float ny, float nz,
                               float r, float g, float b, float a0, float a1) {
        vc.addVertex(pose, x0 + nx * 0.4f, y0 + ny * 0.4f, z0 + nz * 0.4f).setColor(r, g, b, a0);
        vc.addVertex(pose, x0 - nx * 0.4f, y0 - ny * 0.4f, z0 - nz * 0.4f).setColor(r, g, b, a0);
        vc.addVertex(pose, x1 - nx, y1 - ny, z1 - nz).setColor(r, g, b, a1);
        vc.addVertex(pose, x1 + nx, y1 + ny, z1 + nz).setColor(r, g, b, a1);

        vc.addVertex(pose, x1 + nx, y1 + ny, z1 + nz).setColor(r, g, b, a1);
        vc.addVertex(pose, x1 - nx, y1 - ny, z1 - nz).setColor(r, g, b, a1);
        vc.addVertex(pose, x0 - nx * 0.4f, y0 - ny * 0.4f, z0 - nz * 0.4f).setColor(r, g, b, a0);
        vc.addVertex(pose, x0 + nx * 0.4f, y0 + ny * 0.4f, z0 + nz * 0.4f).setColor(r, g, b, a0);
    }

    private static final class TracerBolt {
        Vec3 pos;
        Vec3 vel;
        double age;
        final double maxAge;

        TracerBolt(Vec3 pos, Vec3 vel, double maxAge) {
            this.pos = pos;
            this.vel = vel;
            this.maxAge = maxAge;
        }
    }

    private static final class AirburstFlash {
        final Vec3 pos;
        double age;
        final double maxAge;
        final long seed;

        AirburstFlash(Vec3 pos, double maxAge, long seed) {
            this.pos = pos;
            this.maxAge = maxAge;
            this.seed = seed;
        }
    }
}
