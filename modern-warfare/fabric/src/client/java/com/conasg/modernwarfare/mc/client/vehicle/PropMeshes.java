package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;

/** The wings of a drone, which it can lose, and the propeller at its back. */
final class PropMeshes {

    private static final RenderType BLUR = RenderTypes.entityTranslucentCull(ModernWarfare.id("textures/entity/rotor_blur.png"));
    /** From {@code blender/build_tb2.py}. */
    private static final float PROP_Y = 1.15f;
    private static final float PROP_Z = -1.72f;
    private static final float RADIUS = 0.72f;
    private static final float BLURS = 0.35f;

    private final ObjEntityMesh left;
    private final ObjEntityMesh right;
    private final ObjEntityMesh blades;
    private final ObjEntityMesh disc;
    private final Paintwork paint;

    PropMeshes(ResourceManager resources, String vehicle, Paintwork paint) {
        this.left = VehicleMeshes.load(resources, vehicle + "_wing_left");
        this.right = VehicleMeshes.load(resources, vehicle + "_wing_right");
        this.blades = VehicleMeshes.load(resources, vehicle + "_fan");
        this.disc = VehicleMeshes.load(resources, "rotor_disc");
        this.paint = paint;
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, double turned, float speed, boolean leftWing, boolean rightWing) {
        if (leftWing) {
            paint.submit(left, "_wing_left", poseStack, collector, light);
        }
        if (rightWing) {
            paint.submit(right, "_wing_right", poseStack, collector, light);
        }
        poseStack.pushPose();
        poseStack.translate(0, PROP_Y, PROP_Z);
        poseStack.pushPose();
        poseStack.rotate(Axis.ZP.rotation((float) (turned % (Math.PI * 2))));
        blades.submit(poseStack, collector, paint.coat(), light);
        poseStack.popPose();
        if (speed > BLURS) {
            poseStack.rotate(Axis.XP.rotationDegrees(90));
            poseStack.scale(RADIUS, RADIUS, RADIUS);
            disc.submit(poseStack, collector, BLUR, light);
        }
        poseStack.popPose();
    }

    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, float height) {
        left.submitBelow(poseStack, collector, paint.coat(), light, height);
        right.submitBelow(poseStack, collector, paint.coat(), light, height);
        if (height > PROP_Y + RADIUS) {
            submit(poseStack, collector, light, 0, 0, false, false);
        }
    }
}
