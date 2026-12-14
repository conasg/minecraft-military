package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Renders the High-Energy Laser (HEL) optical dome turret smoothly slewing onto its locked target. */
public final class LaserTurretRenderer
        implements BlockEntityRenderer<LaserTurretBlockEntity, LaserTurretRenderer.LaserRenderState> {

    public static final Identifier TEXTURE = ModernWarfare.id("textures/block/laser_turret.png");

    private static final float SLEW_RAD_PER_SEC = 5.0f; // ~286°/s smooth optical gimbal traverse
    private static final Map<BlockPos, SlewState> SLEW_STATES = new HashMap<>();

    private final LaserTurretModel model;

    public LaserTurretRenderer(BlockEntityRendererProvider.Context context) {
        this.model = new LaserTurretModel(context.bakeLayer(ModernWarfareModelLayers.LASER_TURRET));
    }

    static void clearSlewCache() {
        SLEW_STATES.clear();
    }

    @Override
    public LaserRenderState createRenderState() {
        return new LaserRenderState();
    }

    @Override
    public void extractRenderState(LaserTurretBlockEntity laser, LaserRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(laser, state, crumbling);
        state.firing = laser.isFiring();

        float desiredYaw;
        float desiredPitch;
        if (laser.isFiring()) {
            Vec3 origin = laser.apertureWorldPos();
            Vec3 aim = resolveClientTargetPos(laser, partialTick);
            double dx = aim.x - origin.x;
            double dy = aim.y - origin.y;
            double dz = aim.z - origin.z;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            desiredYaw = (float) Math.atan2(dx, dz);
            desiredPitch = (float) Math.atan2(dy, Math.max(1.0E-4, horiz));
        } else {
            desiredYaw = laser.turretYawRad();
            desiredPitch = laser.activeTargetId() >= 0
                    ? laser.turretPitchRad()
                    : Math.max(0.15f, laser.turretPitchRad());
        }

        long now = System.nanoTime();
        BlockPos pos = laser.getBlockPos();
        SlewState slew = SLEW_STATES.get(pos);
        if (slew == null) {
            slew = new SlewState(desiredYaw, desiredPitch, now);
            SLEW_STATES.put(pos, slew);
        } else {
            double dt = Math.min(0.05, Math.max(0.0, (now - slew.lastNanos) * 1.0E-9));
            slew.lastNanos = now;
            if (dt > 1.0E-6) {
                float maxStep = (float) (SLEW_RAD_PER_SEC * dt);
                float dYaw = wrapRadians(desiredYaw - slew.yawRad);
                float dPitch = desiredPitch - slew.pitchRad;
                float err = (float) Math.sqrt(dYaw * dYaw + dPitch * dPitch);
                if (err <= maxStep || err < 1.0E-5f) {
                    slew.yawRad = desiredYaw;
                    slew.pitchRad = desiredPitch;
                } else {
                    float scale = maxStep / err;
                    slew.yawRad = wrapRadians(slew.yawRad + dYaw * scale);
                    slew.pitchRad = slew.pitchRad + dPitch * scale;
                }
            }
        }

        state.yawRad = slew.yawRad;
        state.pitchRad = slew.pitchRad;
    }

    private static float wrapRadians(float rad) {
        float twoPi = (float) (Math.PI * 2.0);
        float r = rad % twoPi;
        if (r > Math.PI) {
            r -= twoPi;
        } else if (r < -Math.PI) {
            r += twoPi;
        }
        return r;
    }

    static Vec3 resolveClientTargetPos(LaserTurretBlockEntity laser, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && laser.activeTargetId() >= 0) {
            Entity target = mc.level.getEntity(laser.activeTargetId());
            if (target != null && target.isAlive()) {
                return target.getPosition(partialTick).add(0.0, target.getBbHeight() * 0.5, 0.0);
            }
        }
        return laser.beamEndFallback();
    }

    @Override
    public void submit(LaserRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        poseStack.scale(1f, -1f, 1f);
        collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE),
                state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }

    private static final class SlewState {
        float yawRad;
        float pitchRad;
        long lastNanos;

        SlewState(float yawRad, float pitchRad, long lastNanos) {
            this.yawRad = yawRad;
            this.pitchRad = pitchRad;
            this.lastNanos = lastNanos;
        }
    }

    public static final class LaserRenderState extends BlockEntityRenderState {
        public boolean firing;
        public float yawRad;
        public float pitchRad;
    }
}
