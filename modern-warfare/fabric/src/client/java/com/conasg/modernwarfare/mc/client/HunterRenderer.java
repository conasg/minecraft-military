package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.vehicle.HunterMissileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;

/** Draws a missile that an aircraft has fired at something on the ground. */
final class HunterRenderer extends EntityRenderer<HunterMissileEntity, HunterRenderer.State> {

    private final ObjEntityMesh mesh;
    private final RenderType paint;

    HunterRenderer(EntityRendererProvider.Context context, String model, String texture) {
        super(context);
        paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + texture + ".png"));
        mesh = ObjEntityMesh.load(context.getResourceManager(), ModernWarfare.id("models/entity/" + model + ".obj"));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(HunterMissileEntity missile, State state, float partialTick) {
        super.extractRenderState(missile, state, partialTick);
        state.yaw = Mth.rotLerp(partialTick, missile.yRotO, missile.getYRot());
        state.pitch = Mth.lerp(partialTick, missile.xRotO, missile.getXRot());
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotationDegrees(-state.yaw));
        poseStack.rotate(Axis.XP.rotationDegrees(state.pitch));
        mesh.submit(poseStack, collector, paint, state.lightCoords);
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    /** What one frame needs to know. */
    static final class State extends EntityRenderState {
        private float yaw;
        private float pitch;
    }
}
