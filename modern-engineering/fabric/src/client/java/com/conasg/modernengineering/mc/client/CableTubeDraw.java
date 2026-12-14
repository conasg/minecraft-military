package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.core.CableEndpoint;
import com.conasg.modernengineering.core.CableSpec;
import com.conasg.modernengineering.core.Vec3d;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;

/**
 * Generates smooth 6-sided cylindrical tube geometry along a cable polyline using
 * parallel-transport (Bishop) frames, directional shading, real world lightmaps,
 * pinned clamp collars, exposed cut caps, and cutter aim highlights.
 */
public final class CableTubeDraw {

    private static final int SIDES = 6;
    private static final double[] COS_TABLE = new double[SIDES + 1];
    private static final double[] SIN_TABLE = new double[SIDES + 1];

    static {
        for (int i = 0; i <= SIDES; i++) {
            double angle = (i % SIDES) * (Math.PI * 2.0 / SIDES);
            COS_TABLE[i] = Math.cos(angle);
            SIN_TABLE[i] = Math.sin(angle);
        }
    }

    private CableTubeDraw() {
    }

    /** Draws a full 3D lit cable tube (nodes are in world coordinates; pose is already camera-shifted). */
    public static void drawCable(
            Matrix4f pose,
            VertexConsumer vc,
            Level level,
            Vec3d[] nodes,
            CableSpec spec,
            CableEndpoint start,
            CableEndpoint end,
            int overrideRgb,
            boolean fullBright,
            int highlightSegment
    ) {
        int n = nodes.length;
        if (n < 2) {
            return;
        }
        int rgb = overrideRgb >= 0 ? overrideRgb : spec.bodyRgb();
        float baseR = ((rgb >> 16) & 0xFF) / 255.0f;
        float baseG = ((rgb >> 8) & 0xFF) / 255.0f;
        float baseB = (rgb & 0xFF) / 255.0f;
        double radius = spec.radius();

        // Precompute per-node world lightcoords
        int[] lights = new int[n];
        if (fullBright) {
            for (int i = 0; i < n; i++) {
                lights[i] = LightCoordsUtil.FULL_BRIGHT;
            }
        } else {
            BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
            for (int i = 0; i < n; i++) {
                Vec3d p = nodes[i];
                bp.set(p.floorX(), p.floorY(), p.floorZ());
                lights[i] = LightCoordsUtil.getLightCoords(level, bp);
            }
        }

        // Parallel-transport frames along the polyline
        Vec3d[] tangents = new Vec3d[n];
        for (int i = 0; i < n; i++) {
            Vec3d t;
            if (i == 0) {
                t = nodes[1].sub(nodes[0]);
            } else if (i == n - 1) {
                t = nodes[n - 1].sub(nodes[n - 2]);
            } else {
                t = nodes[i + 1].sub(nodes[i - 1]);
            }
            tangents[i] = t.lengthSq() > 1.0e-9 ? t.normalized() : Vec3d.UP;
        }

        Vec3d[] normals = new Vec3d[n];
        Vec3d[] binormals = new Vec3d[n];

        Vec3d refUp = Math.abs(tangents[0].y()) < 0.92 ? Vec3d.UP : new Vec3d(1.0, 0.0, 0.0);
        normals[0] = refUp.sub(tangents[0].scale(refUp.dot(tangents[0]))).normalized();
        binormals[0] = tangents[0].cross(normals[0]).normalized();

        for (int i = 1; i < n; i++) {
            Vec3d prevN = normals[i - 1];
            Vec3d t = tangents[i];
            Vec3d proj = prevN.sub(t.scale(prevN.dot(t)));
            if (proj.lengthSq() < 1.0e-8) {
                Vec3d fallback = Math.abs(t.y()) < 0.92 ? Vec3d.UP : new Vec3d(1.0, 0.0, 0.0);
                proj = fallback.sub(t.scale(fallback.dot(t)));
            }
            normals[i] = proj.normalized();
            binormals[i] = t.cross(normals[i]).normalized();
        }

        // Extrude 6-sided cylindrical tube segments
        for (int i = 0; i < n - 1; i++) {
            Vec3d p0 = nodes[i];
            Vec3d p1 = nodes[i + 1];
            Vec3d n0 = normals[i], b0 = binormals[i];
            Vec3d n1 = normals[i + 1], b1 = binormals[i + 1];
            int light0 = lights[i];
            int light1 = lights[i + 1];

            boolean isHighlighted = (i == highlightSegment);
            float segR = isHighlighted ? 1.0f : baseR;
            float segG = isHighlighted ? 0.25f : baseG;
            float segB = isHighlighted ? 0.15f : baseB;
            double segRadius = isHighlighted ? radius * 1.45 : radius;
            int l0 = isHighlighted ? LightCoordsUtil.FULL_BRIGHT : light0;
            int l1 = isHighlighted ? LightCoordsUtil.FULL_BRIGHT : light1;

            for (int k = 0; k < SIDES; k++) {
                double c0 = COS_TABLE[k], s0 = SIN_TABLE[k];
                double c1 = COS_TABLE[k + 1], s1 = SIN_TABLE[k + 1];

                double rx0a = n0.x() * c0 + b0.x() * s0;
                double ry0a = n0.y() * c0 + b0.y() * s0;
                double rz0a = n0.z() * c0 + b0.z() * s0;

                double rx0b = n0.x() * c1 + b0.x() * s1;
                double ry0b = n0.y() * c1 + b0.y() * s1;
                double rz0b = n0.z() * c1 + b0.z() * s1;

                double rx1a = n1.x() * c0 + b1.x() * s0;
                double ry1a = n1.y() * c0 + b1.y() * s0;
                double rz1a = n1.z() * c0 + b1.z() * s0;

                double rx1b = n1.x() * c1 + b1.x() * s1;
                double ry1b = n1.y() * c1 + b1.y() * s1;
                double rz1b = n1.z() * c1 + b1.z() * s1;

                // Subtle directional shading so the cylindrical profile reads cleanly in 3D
                float faceNy = (float) (0.5 * (ry0a + ry0b));
                float shade = isHighlighted ? 1.0f : (0.76f + 0.24f * (0.5f + 0.5f * faceNy));
                float r = segR * shade;
                float g = segG * shade;
                float b = segB * shade;

                vc.addVertex(pose,
                        (float) (p0.x() + rx0a * segRadius),
                        (float) (p0.y() + ry0a * segRadius),
                        (float) (p0.z() + rz0a * segRadius))
                        .setColor(r, g, b, 1.0f).setLight(l0);
                vc.addVertex(pose,
                        (float) (p0.x() + rx0b * segRadius),
                        (float) (p0.y() + ry0b * segRadius),
                        (float) (p0.z() + rz0b * segRadius))
                        .setColor(r, g, b, 1.0f).setLight(l0);
                vc.addVertex(pose,
                        (float) (p1.x() + rx1b * segRadius),
                        (float) (p1.y() + ry1b * segRadius),
                        (float) (p1.z() + rz1b * segRadius))
                        .setColor(r, g, b, 1.0f).setLight(l1);
                vc.addVertex(pose,
                        (float) (p1.x() + rx1a * segRadius),
                        (float) (p1.y() + ry1a * segRadius),
                        (float) (p1.z() + rz1a * segRadius))
                        .setColor(r, g, b, 1.0f).setLight(l1);
            }
        }

        // Draw endpoint clamp collars (pinned) or copper tips (cut/free)
        if (overrideRgb < 0) {
            drawEndHardware(pose, vc, nodes[0], tangents[0], normals[0], binormals[0],
                    radius, start.pinned(), spec.endCapRgb(), lights[0]);
            drawEndHardware(pose, vc, nodes[n - 1], tangents[n - 1].scale(-1.0), normals[n - 1], binormals[n - 1],
                    radius, end.pinned(), spec.endCapRgb(), lights[n - 1]);
        }
    }

    /** Renders a crisp glowing target marker at a snapped block-face/insulator/hub attachment slot. */
    public static void drawSnapMarker(Matrix4f pose, VertexConsumer vc, Vec3d center, double size, int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        float s = (float) size;
        float cx = (float) center.x();
        float cy = (float) center.y();
        float cz = (float) center.z();
        int light = LightCoordsUtil.FULL_BRIGHT;

        // 6 faces of a crisp small indicator cube
        quad(vc, pose, cx - s, cy - s, cz + s, cx + s, cy - s, cz + s, cx + s, cy + s, cz + s, cx - s, cy + s, cz + s, r, g, b, light);
        quad(vc, pose, cx + s, cy - s, cz - s, cx - s, cy - s, cz - s, cx - s, cy + s, cz - s, cx + s, cy + s, cz - s, r, g, b, light);
        quad(vc, pose, cx - s, cy + s, cz + s, cx + s, cy + s, cz + s, cx + s, cy + s, cz - s, cx - s, cy + s, cz - s, r, g, b, light);
        quad(vc, pose, cx - s, cy - s, cz - s, cx + s, cy - s, cz - s, cx + s, cy - s, cz + s, cx - s, cy - s, cz + s, r, g, b, light);
        quad(vc, pose, cx + s, cy - s, cz + s, cx + s, cy - s, cz - s, cx + s, cy + s, cz - s, cx + s, cy + s, cz + s, r, g, b, light);
        quad(vc, pose, cx - s, cy - s, cz - s, cx - s, cy - s, cz + s, cx - s, cy + s, cz + s, cx - s, cy + s, cz - s, r, g, b, light);
    }

    private static void quad(VertexConsumer vc, Matrix4f pose,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float r, float g, float b, int light) {
        vc.addVertex(pose, ax, ay, az).setColor(r, g, b, 1.0f).setLight(light);
        vc.addVertex(pose, bx, by, bz).setColor(r, g, b, 1.0f).setLight(light);
        vc.addVertex(pose, cx, cy, cz).setColor(r, g, b, 1.0f).setLight(light);
        vc.addVertex(pose, dx, dy, dz).setColor(r, g, b, 1.0f).setLight(light);
    }

    private static void drawEndHardware(
            Matrix4f pose,
            VertexConsumer vc,
            Vec3d tip,
            Vec3d inwardDir,
            Vec3d n,
            Vec3d b,
            double radius,
            boolean pinned,
            int freeCapRgb,
            int light
    ) {
        // Pinned end: dark steel mounting crimp collar; Free/cut end: exposed metallic copper core tip
        int rgb = pinned ? 0x585E66 : freeCapRgb;
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float bl = (rgb & 0xFF) / 255.0f;

        double collarRadius = pinned ? radius * 1.55 : radius * 0.85;
        double collarLen = pinned ? 0.055 : 0.045;
        Vec3d p0 = pinned ? tip.sub(inwardDir.scale(0.015)) : tip;
        Vec3d p1 = pinned ? tip.add(inwardDir.scale(collarLen)) : tip.sub(inwardDir.scale(collarLen));

        for (int k = 0; k < SIDES; k++) {
            double c0 = COS_TABLE[k], s0 = SIN_TABLE[k];
            double c1 = COS_TABLE[k + 1], s1 = SIN_TABLE[k + 1];

            double rxa = n.x() * c0 + b.x() * s0;
            double rya = n.y() * c0 + b.y() * s0;
            double rza = n.z() * c0 + b.z() * s0;

            double rxb = n.x() * c1 + b.x() * s1;
            double ryb = n.y() * c1 + b.y() * s1;
            double rzb = n.z() * c1 + b.z() * s1;

            vc.addVertex(pose, (float) (p0.x() + rxa * collarRadius), (float) (p0.y() + rya * collarRadius), (float) (p0.z() + rza * collarRadius))
                    .setColor(r, g, bl, 1.0f).setLight(light);
            vc.addVertex(pose, (float) (p0.x() + rxb * collarRadius), (float) (p0.y() + ryb * collarRadius), (float) (p0.z() + rzb * collarRadius))
                    .setColor(r, g, bl, 1.0f).setLight(light);
            vc.addVertex(pose, (float) (p1.x() + rxb * collarRadius), (float) (p1.y() + ryb * collarRadius), (float) (p1.z() + rzb * collarRadius))
                    .setColor(r, g, bl, 1.0f).setLight(light);
            vc.addVertex(pose, (float) (p1.x() + rxa * collarRadius), (float) (p1.y() + rya * collarRadius), (float) (p1.z() + rza * collarRadius))
                    .setColor(r, g, bl, 1.0f).setLight(light);
        }
    }
}
