package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.CiwsBlockEntity;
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

/** Renders the Phalanx / C-RAM CIWS turret with smoothly slewing carriage and high-speed spinning barrels. */
public final class CiwsRenderer
        implements BlockEntityRenderer<CiwsBlockEntity, CiwsRenderer.CiwsRenderState> {

    public static final Identifier TEXTURE = ModernWarfare.id("textures/block/ciws.png");

    private static final float FIRE_SLEW_RAD_PER_SEC = 3.6f; // ~206°/s visible sweeping arc
    private static final float IDLE_SLEW_RAD_PER_SEC = 4.2f; // ~240°/s fast mechanical traverse matching server slew

    private static final Map<BlockPos, SlewState> SLEW_STATES = new HashMap<>();

    private final CiwsModel model;

    public CiwsRenderer(BlockEntityRendererProvider.Context context) {
        this.model = new CiwsModel(context.bakeLayer(ModernWarfareModelLayers.CIWS));
    }

    static void clearSlewCache() {
        SLEW_STATES.clear();
    }

    @Override
    public CiwsRenderState createRenderState() {
        return new CiwsRenderState();
    }

    @Override
    public void extractRenderState(CiwsBlockEntity ciws, CiwsRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(ciws, state, crumbling);
        state.firing = ciws.isFiring();
        double ticks = ciws.getLevel() != null ? ciws.getLevel().getGameTime() + partialTick : 0.0;

        AimVector aim = resolveSlewedAim(ciws, partialTick);
        state.yawRad = aim.yawRad();
        state.pitchRad = ciws.isFiring() ? aim.pitchRad() : Math.max(0.12f, aim.pitchRad());
        // Blinding rotary spin (~42 rad/s while ripping bursts)
        state.barrelRollRad = ciws.isFiring() ? (float) ((ticks * 2.1) % (Math.PI * 2.0)) : 0f;
    }

    /**
     * Computes a frame-smooth slewed barrel direction shared by both {@link CiwsRenderer} and
     * {@link CiwsTracerRenderer} so the 6-barrel gun, muzzle flash, and sweeping tracer arc move
     * in lockstep when jumping between targets.
     */
    static AimVector resolveSlewedAim(CiwsBlockEntity ciws, float partialTick) {
        Vec3 muzzle = ciws.muzzleWorldPos();
        float desiredYaw;
        float desiredPitch;
        double targetDist;

        if (ciws.isFiring()) {
            Vec3 aim = resolveClientAimPoint(ciws, partialTick);
            Vec3 delta = aim.subtract(muzzle);
            targetDist = Math.max(1.0, delta.length());
            double horiz = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
            desiredYaw = (float) Math.atan2(delta.x, delta.z);
            desiredPitch = (float) Math.atan2(delta.y, Math.max(1.0E-4, horiz));
        } else {
            desiredYaw = ciws.turretYawRad();
            desiredPitch = ciws.turretPitchRad();
            targetDist = Math.max(10.0, muzzle.distanceTo(ciws.aimPoint()));
        }

        long now = System.nanoTime();
        BlockPos pos = ciws.getBlockPos();
        SlewState slew = SLEW_STATES.get(pos);
        if (slew == null) {
            slew = new SlewState(desiredYaw, desiredPitch, now);
            SLEW_STATES.put(pos, slew);
        } else {
            double dt = Math.min(0.05, Math.max(0.0, (now - slew.lastNanos) * 1.0E-9));
            slew.lastNanos = now;
            if (dt > 1.0E-6) {
                float maxStep = (float) ((ciws.isFiring() ? FIRE_SLEW_RAD_PER_SEC : IDLE_SLEW_RAD_PER_SEC) * dt);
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

        double cosPitch = Math.cos(slew.pitchRad);
        Vec3 dir = new Vec3(
                Math.sin(slew.yawRad) * cosPitch,
                Math.sin(slew.pitchRad),
                Math.cos(slew.yawRad) * cosPitch);
        return new AimVector(slew.yawRad, slew.pitchRad, dir, targetDist);
    }

    static Vec3 resolveClientAimPoint(CiwsBlockEntity ciws, float partialTick) {
        Vec3 serverLead = ciws.aimPoint();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && ciws.activeTargetId() >= 0) {
            Entity target = mc.level.getEntity(ciws.activeTargetId());
            if (target != null && target.isAlive()) {
                Vec3 livePos = target.getPosition(partialTick).add(0.0, target.getBbHeight() * 0.5, 0.0);
                Vec3 vel = target.getDeltaMovement().scale(20.0);
                double dist = ciws.muzzleWorldPos().distanceTo(livePos);
                double tof = Math.min(1.0, dist / CiwsBlockEntity.PROJECTILE_SPEED);
                return livePos.add(vel.scale(tof));
            }
        }
        return serverLead;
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

    @Override
    public void submit(CiwsRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        poseStack.scale(1f, -1f, 1f);
        collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE),
                state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }

    record AimVector(float yawRad, float pitchRad, Vec3 dir, double targetDist) {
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

    public static final class CiwsRenderState extends BlockEntityRenderState {
        public boolean firing;
        public float yawRad;
        public float pitchRad;
        public float barrelRollRad;
    }
}
