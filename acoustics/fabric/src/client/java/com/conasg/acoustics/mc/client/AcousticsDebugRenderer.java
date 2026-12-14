package com.conasg.acoustics.mc.client;

import com.conasg.acoustics.core.TerrainReflectorMap;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Optional 3D debug line renderer enabled via {@code /acoustics debug rays}.
 *
 * <p>Draws subtle cyan rays from the listener to detected local ridge/cliff reflectors in the
 * cached {@link TerrainReflectorMap}, plus bright amber bounce paths for recent directional
 * slap-back echoes so users can visually verify echoes bouncing off real hills and cliffs.
 */
public final class AcousticsDebugRenderer {

    private AcousticsDebugRenderer() {}

    public static void submit(LevelRenderContext ctx) {
        if (!AcousticPropagationManager.isDebugRaysEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        TerrainReflectorMap map = AcousticPropagationManager.reflectorMap();
        List<AcousticPropagationManager.DebugBounceRay> bounces =
                AcousticPropagationManager.debugBounceRays();
        if (map.reflectors().isEmpty() && bounces.isEmpty()) {
            return;
        }

        Camera cam = mc.gameRenderer.mainCamera();
        Vec3 camPos = cam.position();

        SubmitNodeCollector collector = ctx.submitNodeCollector();
        PoseStack poseStack = new PoseStack();

        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (entry, vc) -> {
            Matrix4f pose = entry.pose();

            // 1. Cached terrain reflectors: subtle cyan ray from near listener + vertical pillar marker
            float lx = (float) (map.listenerX() - camPos.x);
            float ly = (float) (map.listenerY() - camPos.y) - 0.35f;
            float lz = (float) (map.listenerZ() - camPos.z);

            for (TerrainReflectorMap.Reflector r : map.reflectors()) {
                float rx = (float) (r.x() - camPos.x);
                float ry = (float) (r.y() - camPos.y);
                float rz = (float) (r.z() - camPos.z);

                emitLine(vc, entry, pose, lx, ly, lz, rx, ry, rz, 0.22f, 0.85f, 0.95f, 0.38f);
                // Vertical ridge highlight marker + inward normal arrow
                emitLine(vc, entry, pose, rx, ry - 2.0f, rz, rx, ry + 3.0f, rz, 0.25f, 1.0f, 0.90f, 0.82f);
                emitLine(vc, entry, pose, rx, ry, rz,
                        rx + (float) (r.normalX() * 4.0),
                        ry + (float) (r.normalY() * 4.0),
                        rz + (float) (r.normalZ() * 4.0),
                        0.45f, 1.0f, 0.65f, 0.78f);
            }

            // 2. Recent slap-back reflection bounce paths: bright amber bounce -> listener & incoming stub
            for (AcousticPropagationManager.DebugBounceRay ray : bounces) {
                float bx = (float) (ray.bounceX() - camPos.x);
                float by = (float) (ray.bounceY() - camPos.y);
                float bz = (float) (ray.bounceZ() - camPos.z);

                float earX = (float) (ray.listenerX() - camPos.x);
                float earY = (float) (ray.listenerY() - camPos.y) - 0.25f;
                float earZ = (float) (ray.listenerZ() - camPos.z);

                // Bounce point -> listener (bright orange/amber)
                emitLine(vc, entry, pose, bx, by, bz, earX, earY, earZ, 1.0f, 0.62f, 0.16f, 0.92f);

                // Incoming wavefront direction stub (clamped to 40 blocks from bounce point so distant 1,000m sources stay crisp)
                double dx = ray.sourceX() - ray.bounceX();
                double dy = ray.sourceY() - ray.bounceY();
                double dz = ray.sourceZ() - ray.bounceZ();
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len > 1.0) {
                    double stub = Math.min(40.0, len);
                    float sx = bx + (float) (dx / len * stub);
                    float sy = by + (float) (dy / len * stub);
                    float sz = bz + (float) (dz / len * stub);
                    emitLine(vc, entry, pose, sx, sy, sz, bx, by, bz, 1.0f, 0.30f, 0.22f, 0.80f);
                }
            }
        });
        poseStack.popPose();
    }

    private static void emitLine(
            VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float r, float g, float b, float a) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5f ? dx / len : 0.0f;
        float ny = len > 1e-5f ? dy / len : 1.0f;
        float nz = len > 1e-5f ? dz / len : 0.0f;
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(entry, nx, ny, nz).setLineWidth(2.0f);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(entry, nx, ny, nz).setLineWidth(2.0f);
    }
}
