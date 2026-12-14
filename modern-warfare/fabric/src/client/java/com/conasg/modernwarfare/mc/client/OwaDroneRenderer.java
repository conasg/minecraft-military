package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Renders the Blender-modeled Shahed-136 style OWA attack drone ({@link OwaDroneEntity}) using
 * separate body and spinning pusher-propeller {@link ObjEntityMesh} assets.
 *
 * <p>The exported OBJ meshes are already scaled to 80% of real-world Shahed-136 dimensions
 * (~2.80 blocks long x 2.00 blocks wingspan x 0.52 blocks wingtip height). Tweak {@link #RENDER_SCALE}
 * if you want to resize it further in-game without re-exporting from Blender.
 */
public final class OwaDroneRenderer extends EntityRenderer<OwaDroneEntity, CruiseMissileRenderer.MissileRenderState> {

    private static final Identifier BODY_OBJ = ModernWarfare.id("models/entity/owa_drone_body.obj");
    private static final Identifier PROP_OBJ = ModernWarfare.id("models/entity/owa_drone_prop.obj");
    private static final Identifier TEXTURE = ModernWarfare.id("textures/entity/owa_drone.png");

    /** Optional uniform runtime scale multiplier (1.0 = exported 80% Shahed scale: 2.80 x 2.00 blocks). */
    public static final float RENDER_SCALE = 1.0f;

    /**
     * Vertical offset centering the mesh Y span [-0.200, +0.320] (midpoint +0.060) inside the
     * 0.65-block-tall hitbox [0.000, +0.650] (midpoint +0.325) -> 0.325 - 0.060 = 0.265.
     */
    private static final float CENTER_Y_OFFSET = 0.265f;

    /**
     * Fore-aft offset centering the tip-to-tip Z span [-1.440, +1.364] (midpoint -0.038)
     * cleanly around Z = 0 inside the hitbox.
     */
    private static final float CENTER_Z_OFFSET = 0.038f;

    /** Propeller spinner hub position in local OBJ space (aft +Z behind the rear boxer engine). */
    private static final float PROP_HUB_Z = 1.248f;
    private static final float PROP_HUB_Y = 0.0f;

    private final ObjEntityMesh bodyMesh;
    private final ObjEntityMesh propMesh;

    public OwaDroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.bodyMesh = ObjEntityMesh.load(context.getResourceManager(), BODY_OBJ);
        this.propMesh = ObjEntityMesh.load(context.getResourceManager(), PROP_OBJ);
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
        RenderType renderType = RenderTypes.entityCutoutCull(TEXTURE);
        int light = state.lightCoords;

        poseStack.pushPose();
        poseStack.translate(0.0f, CENTER_Y_OFFSET, 0.0f);
        poseStack.rotate(Axis.YP.rotationDegrees(180.0f + state.yaw));
        poseStack.rotate(Axis.XP.rotationDegrees(state.pitch));
        if (RENDER_SCALE != 1.0f) {
            poseStack.scale(RENDER_SCALE, RENDER_SCALE, RENDER_SCALE);
        }
        poseStack.translate(0.0f, 0.0f, CENTER_Z_OFFSET);

        if (!bodyMesh.isEmpty()) {
            collector.submitCustomGeometry(poseStack, renderType,
                    (pose, vc) -> bodyMesh.render(pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF));
        }

        if (!propMesh.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(0.0f, PROP_HUB_Y, PROP_HUB_Z);
            poseStack.rotate(Axis.ZP.rotation(state.propSpinRad));
            collector.submitCustomGeometry(poseStack, renderType,
                    (pose, vc) -> propMesh.render(pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF));
            poseStack.popPose();
        }

        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }
}
