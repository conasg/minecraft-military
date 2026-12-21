package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.sim.IncendiaryPlanner;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Iris-shader-native world-space VFX pass complementing {@link BlastPostEffect}'s 3D volumetric
 * raymarched clouds and toxic gas:
 * <ul>
 *   <li>White Phosphorus trailing white smoke ribbons ({@code entityShadow}, {@code depthWrite = false}
 *       so water behind trails never vanishes).</li>
 *   <li>Crisp rising firestorm embers, incandescent WP falling heads, EMP ionization star, and
 *       emissive fireball cores ({@code entityTranslucentEmissive}) — driving real Iris HDR bloom
 *       and live water reflections under shaderpacks like Complementary.</li>
 * </ul>
 */
public final class BlastWorldRenderer {

    private BlastWorldRenderer() {}

    public static void submit(LevelRenderContext ctx) {
        if (OverpressureIrisGuard.isShadowPass()) {
            return;
        }
        List<ClientBlastInstance> blasts = ClientBlastManager.active();
        boolean showRadDebug = ClientRadiationState.debugEnabled();
        if (blasts.isEmpty() && !showRadDebug) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        BlastTextures.ensureRegistered();

        Camera cam = mc.gameRenderer.mainCamera();
        Vec3 camPos = cam.position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);

        Vector3f camRight = new Vector3f(cam.leftVector()).negate();
        Vector3f camUp = new Vector3f(cam.upVector());

        SubmitNodeCollector collector = ctx.submitNodeCollector();
        PoseStack poseStack = new PoseStack();

        // 0. Optional green debug outlines for radioactive blocks (/blast radiation debug)
        if (showRadDebug) {
            long[] debugBlocks = ClientRadiationState.debugBlocks();
            poseStack.pushPose();
            collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (entry, vc) -> {
                Matrix4f pose = entry.pose();
                BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
                for (long posLong : debugBlocks) {
                    bp.set(posLong);
                    float x0 = (float) (bp.getX() - camPos.x) - 0.005f;
                    float y0 = (float) (bp.getY() - camPos.y) - 0.005f;
                    float z0 = (float) (bp.getZ() - camPos.z) - 0.005f;
                    float x1 = x0 + 1.01f;
                    float y1 = y0 + 1.01f;
                    float z1 = z0 + 1.01f;
                    emitBoxOutline(vc, entry, pose, x0, y0, z0, x1, y1, z1, 0.18f, 1.0f, 0.24f, 0.90f);
                }
            });
            poseStack.popPose();
        }
        if (blasts.isEmpty()) {
            return;
        }

        // 1. White Phosphorus trailing white smoke ribbons (no depth write -> zero water occlusion!)
        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityShadow(BlastTextures.CLOUD_PUFF), (entry, vc) -> {
            Matrix4f pose = entry.pose();
            int dayLight = LightCoordsUtil.pack(14, 15);
            for (ClientBlastInstance blast : blasts) {
                if (blast.wpStreamers.isEmpty() || !withinVisualRange(blast, camPos)) {
                    continue;
                }
                float globalFade = blast.globalFade(partialTick);
                List<ClientBlastInstance.CloudPuff> sorted = new ArrayList<>();
                for (ClientBlastInstance.CloudPuff p : blast.puffs) {
                    if (p.kind == ClientBlastInstance.PuffKind.WP_SMOKE) {
                        sorted.add(p);
                    }
                }
                sorted.sort(Comparator.comparingDouble(
                        (ClientBlastInstance.CloudPuff p) -> -distSq(p.x, p.y, p.z, camPos)));

                for (ClientBlastInstance.CloudPuff p : sorted) {
                    float alpha = p.alpha(partialTick, globalFade);
                    if (alpha <= 0.015f) {
                        continue;
                    }
                    double px = Mth.lerp(partialTick, p.prevX, p.x) - camPos.x;
                    double py = Mth.lerp(partialTick, p.prevY, p.y) - camPos.y;
                    double pz = Mth.lerp(partialTick, p.prevZ, p.z) - camPos.z;
                    float size = p.size(partialTick);
                    float spin = p.spinAngle + p.spinSpeed * (p.age + partialTick);

                    emitBillboard(vc, entry, pose, (float) px, (float) py, (float) pz,
                            camRight, camUp, size, spin, p.r, p.g, p.b, alpha, dayLight);
                }
            }
        });
        poseStack.popPose();

        // 2. Emissive world-space highlights (sparks/embers, WP burning heads, EMP ionization star, Iris-reflective core)
        BlockPos camBlock = BlockPos.containing(camPos.x, camPos.y, camPos.z);
        boolean camSeesSky = hasOpenSkyOverhead(mc.level, camPos, camBlock);

        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(BlastTextures.RADIAL_GLOW), (entry, vc) -> {
            Matrix4f pose = entry.pose();
            for (ClientBlastInstance blast : blasts) {
                if (blast.containedUnderground || !withinVisualRange(blast, camPos)) {
                    continue;
                }
                if (!camSeesSky && !hasVisualLosToBlast(mc.level, camPos, blast, partialTick)) {
                    continue;
                }
                float globalFade = blast.globalFade(partialTick);
                float ox = (float) (blast.spec.origin().x() - camPos.x);
                float oy = (float) (blast.spec.origin().y() - camPos.y);
                float oz = (float) (blast.spec.origin().z() - camPos.z);

                // A. Glowing firestorm embers rising inside the volumetric stem
                for (ClientBlastInstance.CloudPuff p : blast.puffs) {
                    if (p.kind != ClientBlastInstance.PuffKind.EMBER) {
                        continue;
                    }
                    float alpha = p.alpha(partialTick, globalFade);
                    if (alpha <= 0.02f) {
                        continue;
                    }
                    double px = Mth.lerp(partialTick, p.prevX, p.x) - camPos.x;
                    double py = Mth.lerp(partialTick, p.prevY, p.y) - camPos.y;
                    double pz = Mth.lerp(partialTick, p.prevZ, p.z) - camPos.z;
                    float size = p.size(partialTick);
                    emitBillboard(vc, entry, pose, (float) px, (float) py, (float) pz,
                            camRight, camUp, size, 0.0f, p.r, p.g, p.b, alpha, LightCoordsUtil.FULL_BRIGHT);
                }

                // B. Overhead EMP ionization star OR Iris-reflective incandescent fireball core
                float fbStrength = blast.fireballStrength(partialTick);
                if (blast.highAltEmp) {
                    if (fbStrength > 0.01f) {
                        float fbR = (float) Math.max(18.0, blast.currentFireballRadius(partialTick));
                        emitBillboard(vc, entry, pose, ox, oy, oz,
                                camRight, camUp, fbR * 4.2f, 0.0f,
                                0.36f, 0.62f, 1.0f, fbStrength * 0.65f, LightCoordsUtil.FULL_BRIGHT);
                        emitBillboard(vc, entry, pose, ox, oy, oz,
                                camRight, camUp, fbR * 1.8f, 0.0f,
                                0.88f, 0.96f, 1.0f, Math.min(1.0f, fbStrength * 1.1f), LightCoordsUtil.FULL_BRIGHT);
                    }
                } else if (fbStrength > 0.01f && blast.volumetricStyle() != 3) {
                    // Small emissive bloom/reflection hint only: the textured fireball itself is raymarched in
                    // blast.fsh. Kept inside the fireball so Iris HDR bloom & water reflections still pick it up
                    // without a smooth Gaussian blob washing out the turbulent surface.
                    var vs = blast.visualState(partialTick);
                    float fbR = (float) vs.fireballRadius();
                    float cy = oy + (float) (blast.volumetricOriginY() - blast.spec.origin().y() + vs.fireballCenterY());
                    float distToCore = (float) Math.sqrt(ox * ox + cy * cy + oz * oz);
                    float safeOuterR = Math.min(fbR * 1.10f, Math.max(0.5f, distToCore * 0.45f));
                    float safeInnerR = Math.min(fbR * 0.55f, Math.max(0.3f, distToCore * 0.30f));
                    float[] hot = blackbodyRgb(vs.fireballTemperatureK());
                    emitBillboard(vc, entry, pose, ox, cy, oz,
                            camRight, camUp, safeOuterR, 0.0f,
                            hot[0], hot[1], hot[2], Math.min(0.30f, fbStrength * 0.30f), LightCoordsUtil.FULL_BRIGHT);
                    emitBillboard(vc, entry, pose, ox, cy, oz,
                            camRight, camUp, safeInnerR, 0.0f,
                            Math.min(1.0f, hot[0] * 0.5f + 0.5f), Math.min(1.0f, hot[1] * 0.5f + 0.5f), Math.min(1.0f, hot[2] * 0.5f + 0.5f),
                            Math.min(0.55f, fbStrength * 0.55f), LightCoordsUtil.FULL_BRIGHT);
                }

                // C. White Phosphorus incandescent falling burning streamer heads
                if (!blast.wpStreamers.isEmpty()) {
                    double ageSec = (blast.ageTicks + partialTick) / 20.0;
                    for (IncendiaryPlanner.WpStreamer st : blast.wpStreamers) {
                        if (blast.ageTicks >= st.lifetimeTicks()) {
                            continue;
                        }
                        com.conasg.overpressure.core.math.Vec3 pos = st.positionAt(ageSec);
                        float sx = (float) (pos.x() - camPos.x);
                        float sy = (float) (pos.y() - camPos.y);
                        float sz = (float) (pos.z() - camPos.z);
                        emitBillboard(vc, entry, pose, sx, sy, sz,
                                camRight, camUp, 1.35f, 0.0f,
                                0.95f, 0.98f, 1.0f, 0.95f, LightCoordsUtil.FULL_BRIGHT);
                    }
                }
            }
        });
        poseStack.popPose();
    }

    /**
     * Returns true only when open sky is directly overhead with no solid roof or closed
     * trapdoor/hatch blocking upward sight (Minecraft's {@code LightLayer.SKY} passes straight
     * through closed trapdoors).
     */
    static boolean hasOpenSkyOverhead(
            net.minecraft.client.multiplayer.ClientLevel level, Vec3 pos, BlockPos block) {
        if (!level.canSeeSky(block)) {
            return false;
        }
        var upHit = level.clip(new net.minecraft.world.level.ClipContext(
                pos, pos.add(0.0, 24.0, 0.0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return upHit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /**
     * Measures genuine sky exposure {@code [0..1]} at {@code pos}, properly distinguishing an open
     * tunnel/shaft or doorway from a sealed underground room beneath a closed trapdoor:
     * <ul>
     *   <li>Outdoors ({@link #hasOpenSkyOverhead}): {@code 1.0}.</li>
     *   <li>Sealed underground ({@code skyLight == 0}): {@code 0.0}.</li>
     *   <li>Inside an open tunnel/shaft ({@code skyLight > 0}): walks uphill along {@code LightLayer.SKY}
     *       to the shaft/opening and verifies {@link #hasOpenSkyOverhead} there. If a closed trapdoor
     *       caps the shaft, returns {@code 0.0}; if genuinely open, returns {@code skyLight / 15.0}.</li>
     * </ul>
     */
    static float measureSkyExposure(
            net.minecraft.client.multiplayer.ClientLevel level, Vec3 pos, BlockPos startBlock) {
        if (hasOpenSkyOverhead(level, pos, startBlock)) {
            return 1.0f;
        }
        int startSky = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, startBlock);
        if (startSky <= 0) {
            return 0.0f;
        }
        BlockPos cur = startBlock;
        int curSky = startSky;
        int[][] dirs = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};
        for (int step = 0; step < 14; step++) {
            if (hasOpenSkyOverhead(level, Vec3.atCenterOf(cur), cur)) {
                return startSky / 15.0f;
            }
            BlockPos best = null;
            int bestSky = curSky;
            for (int[] d : dirs) {
                BlockPos nb = cur.offset(d[0], d[1], d[2]);
                int s = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, nb);
                if (s > bestSky) {
                    bestSky = s;
                    best = nb;
                }
            }
            if (best == null) {
                // Also test one block directly above the local peak (handles open shaft rims)
                BlockPos above = cur.above();
                if (hasOpenSkyOverhead(level, Vec3.atCenterOf(above), above)
                        && level.getBlockState(cur).getCollisionShape(level, cur).isEmpty()) {
                    return startSky / 15.0f;
                }
                return 0.0f;
            }
            cur = best;
            curSky = bestSky;
        }
        return hasOpenSkyOverhead(level, Vec3.atCenterOf(cur), cur) ? (startSky / 15.0f) : 0.0f;
    }

    private static boolean hasVisualLosToBlast(
            net.minecraft.client.multiplayer.ClientLevel level, Vec3 camPos, ClientBlastInstance blast, float partialTick) {
        if (blast.highAltEmp) {
            return false;
        }
        var vs = blast.visualState(partialTick);
        Vec3 fbTarget = new Vec3(
                blast.spec.origin().x(),
                blast.volumetricOriginY() + Math.max(1.5, vs.fireballCenterY()),
                blast.spec.origin().z());
        if (camPos.distanceToSqr(fbTarget) > 420.0 * 420.0) {
            return false;
        }
        var hit = level.clip(new net.minecraft.world.level.ClipContext(
                camPos, fbTarget,
                net.minecraft.world.level.ClipContext.Block.VISUAL,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(fbTarget) < 9.0;
    }

    private static void emitBillboard(
            VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose,
            float cx, float cy, float cz,
            Vector3f camRight, Vector3f camUp,
            float halfSize, float spinRad,
            float r, float g, float b, float a, int light) {

        float cos = Mth.cos(spinRad);
        float sin = Mth.sin(spinRad);

        float rx = (camRight.x * cos - camUp.x * sin) * halfSize;
        float ry = (camRight.y * cos - camUp.y * sin) * halfSize;
        float rz = (camRight.z * cos - camUp.z * sin) * halfSize;

        float ux = (camRight.x * sin + camUp.x * cos) * halfSize;
        float uy = (camRight.y * sin + camUp.y * cos) * halfSize;
        float uz = (camRight.z * sin + camUp.z * cos) * halfSize;

        // Front-facing CCW winding (BL -> BR -> TR -> TL) for no-depth-write pipelines
        vc.addVertex(pose, cx - rx - ux, cy - ry - uy, cz - rz - uz)
                .setColor(r, g, b, a).setUv(0.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0.0f, 1.0f, 0.0f);
        vc.addVertex(pose, cx + rx - ux, cy + ry - uy, cz + rz - uz)
                .setColor(r, g, b, a).setUv(1.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0.0f, 1.0f, 0.0f);
        vc.addVertex(pose, cx + rx + ux, cy + ry + uy, cz + rz + uz)
                .setColor(r, g, b, a).setUv(1.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0.0f, 1.0f, 0.0f);
        vc.addVertex(pose, cx - rx + ux, cy - ry + uy, cz - rz + uz)
                .setColor(r, g, b, a).setUv(0.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0.0f, 1.0f, 0.0f);
    }

    private static void emitBoxOutline(
            VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float r, float g, float b, float a) {
        // Bottom square
        emitLine(vc, entry, pose, x0, y0, z0, x1, y0, z0, r, g, b, a);
        emitLine(vc, entry, pose, x1, y0, z0, x1, y0, z1, r, g, b, a);
        emitLine(vc, entry, pose, x1, y0, z1, x0, y0, z1, r, g, b, a);
        emitLine(vc, entry, pose, x0, y0, z1, x0, y0, z0, r, g, b, a);
        // Top square
        emitLine(vc, entry, pose, x0, y1, z0, x1, y1, z0, r, g, b, a);
        emitLine(vc, entry, pose, x1, y1, z0, x1, y1, z1, r, g, b, a);
        emitLine(vc, entry, pose, x1, y1, z1, x0, y1, z1, r, g, b, a);
        emitLine(vc, entry, pose, x0, y1, z1, x0, y1, z0, r, g, b, a);
        // Vertical edges
        emitLine(vc, entry, pose, x0, y0, z0, x0, y1, z0, r, g, b, a);
        emitLine(vc, entry, pose, x1, y0, z0, x1, y1, z0, r, g, b, a);
        emitLine(vc, entry, pose, x1, y0, z1, x1, y1, z1, r, g, b, a);
        emitLine(vc, entry, pose, x0, y0, z1, x0, y1, z1, r, g, b, a);
    }

    private static void emitLine(
            VertexConsumer vc, PoseStack.Pose entry, Matrix4f pose,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float r, float g, float b, float a) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5f ? dx / len : 0.0f;
        float ny = len > 1e-5f ? dy / len : 1.0f;
        float nz = len > 1e-5f ? dz / len : 0.0f;
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(entry, nx, ny, nz).setLineWidth(2.0f);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(entry, nx, ny, nz).setLineWidth(2.0f);
    }

    /** Normalised blackbody RGB (same Tanner Helland fit as {@code blast.fsh}). */
    static float[] blackbodyRgb(double kelvin) {
        double t = Math.max(800.0, Math.min(12000.0, kelvin)) / 100.0;
        double r = t <= 66.0 ? 1.0 : 1.292936 * Math.pow(t - 60.0, -0.1332047592);
        double g = t <= 66.0 ? 0.3900815788 * Math.log(t) - 0.6318414438 : 1.129890861 * Math.pow(t - 60.0, -0.0755148492);
        double b = t >= 66.0 ? 1.0 : (t <= 19.0 ? 0.0 : 0.5432067891 * Math.log(t - 10.0) - 1.19625408914);
        return new float[] {(float) Mth.clamp(r, 0.0, 1.0), (float) Mth.clamp(g, 0.0, 1.0), (float) Mth.clamp(b, 0.0, 1.0)};
    }

    private static boolean withinVisualRange(ClientBlastInstance blast, Vec3 camPos) {
        double maxR = blast.radii.visualRange();
        return distSq(blast.spec.origin().x(), blast.spec.origin().y(), blast.spec.origin().z(), camPos) <= maxR * maxR;
    }

    private static double distSq(double x, double y, double z, Vec3 camPos) {
        double dx = x - camPos.x;
        double dy = y - camPos.y;
        double dz = z - camPos.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
