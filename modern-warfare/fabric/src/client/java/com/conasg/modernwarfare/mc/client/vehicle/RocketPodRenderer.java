package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.mc.vehicle.RocketPodEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/** Draws a launch pod lying on the ground. */
public final class RocketPodRenderer extends EntityRenderer<RocketPodEntity, RocketPodRenderer.State> {

    private final PodMeshes pods;

    public RocketPodRenderer(EntityRendererProvider.Context context) {
        super(context);
        pods = new PodMeshes(context.getResourceManager());
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(RocketPodEntity pod, State state, float partialTick) {
        super.extractRenderState(pod, state, partialTick);
        state.kind = pod.kind();
        state.full = pod.full();
        state.yaw = pod.getYRot();
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0, PodKind.HALF_HEIGHT + 0.012, 0);
        poseStack.rotate(Axis.YP.rotationDegrees(-state.yaw));
        pods.submit(poseStack, collector, state.lightCoords, state.kind, state.full);
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    /** What one frame needs to know. */
    public static final class State extends EntityRenderState {
        private PodKind kind = PodKind.ROCKETS;
        private int full;
        private float yaw;
    }
}
