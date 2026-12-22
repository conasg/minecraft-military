package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * World-space renderer for active High-Energy Laser (HEL) beams. Uses vanilla 26.3's OIT-backed
 * {@link RenderTypes#lightning()} additive translucent pipeline so the glowing red beam renders
 * cleanly on Metal / OpenGL 4.1 Macs as well as Vulkan/OpenGL desktops without OIT artifacts.
 */
final class LaserBeamRenderer {

    private static final double VIEW_DISTANCE = 192.0;
    private static final int SIDES = 6;
    private static final int GLOW_SIDES = 20;

    private LaserBeamRenderer() {
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) {
            return;
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        float timeSec = (float) ((level.getGameTime() + partialTick) / 20.0);
        PoseStack poseStack = new PoseStack();
        SubmitNodeCollector collector = ctx.submitNodeCollector();

        for (LaserTurretBlockEntity laser : LaserTurretBlockEntity.clientLasers()) {
            if (laser.isRemoved() || laser.getLevel() != level || !laser.isFiring()) {
                continue;
            }
            Vec3 baseAperture = laser.apertureWorldPos();
            Vec3 targetPos = LaserTurretRenderer.resolveClientTargetPos(laser, partialTick);
            if (!baseAperture.closerThan(camera, VIEW_DISTANCE)
                    && !targetPos.closerThan(camera, VIEW_DISTANCE)) {
                continue;
            }

            Vec3 delta = targetPos.subtract(baseAperture);
            double dist = delta.length();
            if (dist < 0.2) {
                continue;
            }
            // Start just clear of the lens, whose glass sits about 0.3 blocks ahead of the pivot
            Vec3 start = baseAperture.add(delta.scale(Math.min(0.32, dist * 0.4) / dist));
            float dx = (float) (targetPos.x - start.x);
            float dy = (float) (targetPos.y - start.y);
            float dz = (float) (targetPos.z - start.z);

            Vec3 toViewer = camera.subtract(targetPos).normalize();

            poseStack.pushPose();
            poseStack.translate(start.x - camera.x, start.y - camera.y, start.z - camera.z);
            collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (entry, vc) ->
                    drawRedLaserBeam(entry.pose(), vc, dx, dy, dz, timeSec, toViewer));
            poseStack.popPose();
        }
    }

    private static void drawRedLaserBeam(Matrix4f pose, VertexConsumer vc,
                                         float dx, float dy, float dz, float timeSec, Vec3 toViewer) {
        float dist = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 0.05f) {
            return;
        }
        // Right-handed orthonormal frame around the beam direction u = (ux, uy, uz)
        float ux = dx / dist, uy = dy / dist, uz = dz / dist;
        float ax = Math.abs(uy) < 0.95f ? 0f : 1f;
        float ay = Math.abs(uy) < 0.95f ? 1f : 0f;
        float az = 0f;
        float px = uy * az - uz * ay;
        float py = uz * ax - ux * az;
        float pz = ux * ay - uy * ax;
        float pLen = Mth.sqrt(px * px + py * py + pz * pz);
        px /= pLen;
        py /= pLen;
        pz /= pLen;
        float qx = uy * pz - uz * py;
        float qy = uz * px - ux * pz;
        float qz = ux * py - uy * px;

        float pulse = 0.88f + 0.12f * Mth.sin(timeSec * 42.0f);

        // 3 nested concentric glowing red hexagonal tubes (soft outer atmospheric halo -> vivid red -> hot core)
        drawHexTube(vc, pose, dx, dy, dz, px, py, pz, qx, qy, qz, 0.085f * pulse, 1.0f, 0.05f, 0.05f, 0.28f);
        drawHexTube(vc, pose, dx, dy, dz, px, py, pz, qx, qy, qz, 0.044f, 1.0f, 0.16f, 0.12f, 0.56f);
        drawHexTube(vc, pose, dx, dy, dz, px, py, pz, qx, qy, qz, 0.018f, 1.0f, 0.68f, 0.62f, 0.88f);

        // Burn spot on the target, always face-on to the viewer
        Vec3 side = Math.abs(toViewer.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right = toViewer.cross(side).normalize();
        Vec3 up = right.cross(toViewer);
        drawGlow(vc, pose, new Vec3(dx, dy, dz), right, up, 0.62f * pulse, 1.0f, 0.12f, 0.08f, 0.55f);
        drawGlow(vc, pose, new Vec3(dx, dy, dz), right, up, 0.24f * pulse, 1.0f, 0.78f, 0.68f, 0.95f);

        // The lens lights up across its whole face
        Vec3 lensRight = new Vec3(px, py, pz);
        Vec3 lensUp = new Vec3(qx, qy, qz);
        drawGlow(vc, pose, Vec3.ZERO, lensRight, lensUp, 0.225f, 1.0f, 0.10f, 0.06f, 0.75f * pulse);
        drawGlow(vc, pose, Vec3.ZERO, lensRight, lensUp, 0.10f, 1.0f, 0.70f, 0.62f, 0.9f);
    }

    /** Closed 6-sided double-sided glowing tube prism along (0,0,0) -> (dx,dy,dz). */
    private static void drawHexTube(VertexConsumer vc, Matrix4f pose,
                                    float dx, float dy, float dz,
                                    float px, float py, float pz,
                                    float qx, float qy, float qz,
                                    float radius, float r, float g, float b, float a) {
        for (int i = 0; i < SIDES; i++) {
            float a0 = i * (Mth.TWO_PI / SIDES);
            float a1 = (i + 1) * (Mth.TWO_PI / SIDES);
            float c0 = Mth.cos(a0) * radius, s0 = Mth.sin(a0) * radius;
            float c1 = Mth.cos(a1) * radius, s1 = Mth.sin(a1) * radius;

            float x0 = px * c0 + qx * s0, y0 = py * c0 + qy * s0, z0 = pz * c0 + qz * s0;
            float x1 = px * c1 + qx * s1, y1 = py * c1 + qy * s1, z1 = pz * c1 + qz * s1;

            // Emit both windings so tube walls stay visible regardless of culling state
            quadDoubleSided(vc, pose,
                    x0, y0, z0,
                    x1, y1, z1,
                    dx + x1, dy + y1, dz + z1,
                    dx + x0, dy + y0, dz + z0,
                    r, g, b, a);
        }
    }

    /** A soft round glow, bright in the middle and fading to nothing at {@code radius}. */
    private static void drawGlow(VertexConsumer vc, Matrix4f pose, Vec3 centre, Vec3 right, Vec3 up,
                                 float radius, float r, float g, float b, float a) {
        for (int i = 0; i < GLOW_SIDES; i++) {
            Vec3 from = rim(centre, right, up, radius, i);
            Vec3 to = rim(centre, right, up, radius, i + 1);
            glowVertex(vc, pose, centre, r, g, b, a);
            glowVertex(vc, pose, from, r, g, b, 0f);
            glowVertex(vc, pose, to, r, g, b, 0f);
            glowVertex(vc, pose, centre, r, g, b, a);
            glowVertex(vc, pose, centre, r, g, b, a);
            glowVertex(vc, pose, to, r, g, b, 0f);
            glowVertex(vc, pose, from, r, g, b, 0f);
            glowVertex(vc, pose, centre, r, g, b, a);
        }
    }

    private static Vec3 rim(Vec3 centre, Vec3 right, Vec3 up, float radius, int step) {
        double angle = step * (Math.PI * 2.0 / GLOW_SIDES);
        return centre.add(right.scale(Math.cos(angle) * radius)).add(up.scale(Math.sin(angle) * radius));
    }

    private static void glowVertex(VertexConsumer vc, Matrix4f pose, Vec3 at, float r, float g, float b, float a) {
        vc.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(r, g, b, a);
    }

    private static void quadDoubleSided(VertexConsumer vc, Matrix4f pose,
                                        float ax, float ay, float az, float bx, float by, float bz,
                                        float cx, float cy, float cz, float ddx, float ddy, float ddz,
                                        float r, float g, float b, float a) {
        vc.addVertex(pose, ax, ay, az).setColor(r, g, b, a);
        vc.addVertex(pose, bx, by, bz).setColor(r, g, b, a);
        vc.addVertex(pose, cx, cy, cz).setColor(r, g, b, a);
        vc.addVertex(pose, ddx, ddy, ddz).setColor(r, g, b, a);

        vc.addVertex(pose, ddx, ddy, ddz).setColor(r, g, b, a);
        vc.addVertex(pose, cx, cy, cz).setColor(r, g, b, a);
        vc.addVertex(pose, bx, by, bz).setColor(r, g, b, a);
        vc.addVertex(pose, ax, ay, az).setColor(r, g, b, a);
    }
}
