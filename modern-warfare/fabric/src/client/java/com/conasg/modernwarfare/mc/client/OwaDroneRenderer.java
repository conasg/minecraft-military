package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;

/** Draws a flying attack drone ({@link OwaDroneEntity}). */
public final class OwaDroneRenderer extends EntityRenderer<OwaDroneEntity, CruiseMissileRenderer.MissileRenderState> {

    private final OwaDroneModel model;

    public OwaDroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = OwaDroneModel.load(context.getResourceManager());
    }

    @Override
    public CruiseMissileRenderer.MissileRenderState createRenderState() {
        return new CruiseMissileRenderer.MissileRenderState();
    }

    @Override
    public void extractRenderState(OwaDroneEntity drone, CruiseMissileRenderer.MissileRenderState state, float partialTick) {
        super.extractRenderState(drone, state, partialTick);
        state.yaw = Mth.rotLerp(partialTick, drone.yRotO, drone.getYRot());
        state.pitch = Mth.lerp(partialTick, drone.xRotO, drone.getXRot());
        state.propSpinRad = drone.propSpinRad(partialTick);
    }

    @Override
    public void submit(CruiseMissileRenderer.MissileRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        model.submit(poseStack, collector, state.yaw, state.pitch, state.propSpinRad, state.lightCoords);
        super.submit(state, poseStack, collector, camera);
    }
}
