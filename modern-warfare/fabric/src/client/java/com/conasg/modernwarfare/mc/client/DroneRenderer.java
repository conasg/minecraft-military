package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** Renders the FPV quadcopter and hides the airframe when the local player is looking through its eye. */
public final class DroneRenderer extends EntityRenderer<DroneEntity, DroneRenderer.DroneRenderState> {

    private static final Identifier TEXTURE = ModernWarfare.id("textures/entity/drone.png");
    private static final float SPIN_REV_PER_TICK = 0.9f;

    private final DroneModel model;
    private final PayloadMeshes payloads;

    public DroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new DroneModel(context.bakeLayer(ModernWarfareModelLayers.DRONE));
        this.payloads = new PayloadMeshes(context.getResourceManager());
    }

    @Override
    public DroneRenderState createRenderState() {
        return new DroneRenderState();
    }

    @Override
    public void extractRenderState(DroneEntity drone, DroneRenderState state, float partialTick) {
        super.extractRenderState(drone, state, partialTick);
        state.hiddenForFpvCamera = Minecraft.getInstance().getCameraEntity() == drone;
        state.yaw = Mth.rotLerp(partialTick, drone.yRotO, drone.getYRot());
        state.spool = drone.spool();
        state.rotorSpinRad = (float) ((drone.tickCount + partialTick) * SPIN_REV_PER_TICK * Math.PI * 2.0);
        state.droneType = drone.droneType();
        state.payload = drone.payload();
    }

    @Override
    public void submit(DroneRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.hiddenForFpvCamera) {
            return;
        }
        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotationDegrees(180f - state.yaw));
        if (state.droneType == DroneType.BOMBER) {
            poseStack.translate(0, DroneModel.LEGS, 0);
            if (state.payload != null) {
                poseStack.pushPose();
                poseStack.translate(0, DroneModel.HOLDER - PayloadMeshes.half(state.payload), 0);
                poseStack.rotate(Axis.YP.rotationDegrees(180));
                payloads.submit(state.payload, poseStack, collector, state.lightCoords);
                poseStack.popPose();
            }
        }
        poseStack.scale(1f, -1f, 1f);
        collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE),
                state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    public static final class DroneRenderState extends EntityRenderState {
        public boolean hiddenForFpvCamera;
        public float yaw;
        public float spool;
        public float rotorSpinRad;
        public DroneType droneType = DroneType.SURVEILLANCE;
        /** What a bomber carries, or null. */
        @Nullable
        public DronePayload payload;
    }
}
