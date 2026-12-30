package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Draws a flying kamikaze drone ({@link OwaDroneEntity}), and the cradle that falls off it after launch. */
public final class OwaDroneRenderer extends EntityRenderer<OwaDroneEntity, OwaDroneRenderer.DroneRenderState> {

    private final OwaDroneModel model;

    public OwaDroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = OwaDroneModel.load(context.getResourceManager());
    }

    @Override
    public DroneRenderState createRenderState() {
        return new DroneRenderState();
    }

    @Override
    public void extractRenderState(OwaDroneEntity drone, DroneRenderState state, float partialTick) {
        super.extractRenderState(drone, state, partialTick);
        state.yaw = Mth.rotLerp(partialTick, drone.yRotO, drone.getYRot());
        state.pitch = Mth.lerp(partialTick, drone.xRotO, drone.getXRot());
        state.propSpinRad = drone.propSpinRad(partialTick);
        state.onCradle = drone.isOnCradle();
        state.falling = drone.fallingCradle(partialTick);
        state.at = drone.getPosition(partialTick);
    }

    @Override
    public void submit(DroneRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        model.submit(poseStack, collector, state.yaw, state.pitch, state.propSpinRad, state.onCradle, state.lightCoords);
        OwaDroneEntity.FallenCradle falling = state.falling;
        if (falling != null) {
            Vec3 apart = falling.at().subtract(state.at);
            poseStack.pushPose();
            poseStack.translate(apart.x, apart.y, apart.z);
            model.submitCradle(poseStack, collector, falling.yaw(), falling.pitch(), state.lightCoords);
            poseStack.popPose();
        }
        super.submit(state, poseStack, collector, camera);
    }

    /** Its wings reach out of its box, and the cradle falls well behind it. */
    @Override
    protected AABB getBoundingBoxForCulling(OwaDroneEntity drone, float partialTick) {
        AABB box = super.getBoundingBoxForCulling(drone, partialTick).inflate(0.8);
        OwaDroneEntity.FallenCradle falling = drone.fallingCradle(partialTick);
        return falling == null ? box : box.minmax(AABB.ofSize(falling.at(), 2, 2, 2));
    }

    public static final class DroneRenderState extends CruiseMissileRenderer.MissileRenderState {
        private boolean onCradle;
        private OwaDroneEntity.@Nullable FallenCradle falling;
        private Vec3 at = Vec3.ZERO;
    }
}
