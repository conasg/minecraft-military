package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.drone.DronePayload;
import com.conasg.modernwarfare.mc.drone.DroppedPayloadEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

/** Draws what a bomber drone has let go. A warhead turns its nose down, grenades tumble, a mine stays flat. */
final class DroppedPayloadRenderer extends EntityRenderer<DroppedPayloadEntity, DroppedPayloadRenderer.State> {

    private static final float NOSES_OVER = 14;
    private static final float TUMBLES = 9;

    private final PayloadMeshes meshes;

    DroppedPayloadRenderer(EntityRendererProvider.Context context) {
        super(context);
        meshes = new PayloadMeshes(context.getResourceManager());
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(DroppedPayloadEntity drop, State state, float partialTick) {
        super.extractRenderState(drop, state, partialTick);
        state.payload = drop.payload();
        state.yaw = drop.getYRot();
        float age = drop.tickCount + partialTick;
        if (state.payload.mine() != null) {
            state.pitch = 0;
        } else if (state.payload.grenade() != null) {
            state.pitch = age * TUMBLES;
        } else {
            Vec3 going = drop.getDeltaMovement();
            double down = Math.toDegrees(Math.atan2(-going.y, going.horizontalDistance()));
            state.pitch = (float) Math.max(0, down) * Math.min(1, age / NOSES_OVER);
        }
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0, PayloadMeshes.half(state.payload), 0);
        poseStack.rotate(Axis.YP.rotationDegrees(-state.yaw));
        poseStack.rotate(Axis.XP.rotationDegrees(state.pitch));
        meshes.submit(state.payload, poseStack, collector, state.lightCoords);
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    /** What one frame needs to know. */
    static final class State extends EntityRenderState {
        private DronePayload payload = DronePayload.FRAG;
        private float yaw;
        private float pitch;
    }
}
