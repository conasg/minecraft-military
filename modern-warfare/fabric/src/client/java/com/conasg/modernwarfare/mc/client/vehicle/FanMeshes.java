package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;

/** The fan in its ring at the tail of a drone. Fast, it blurs into a disc. */
final class FanMeshes {

    private static final RenderType BLUR = RenderTypes.entityTranslucentCull(ModernWarfare.id("textures/entity/rotor_blur.png"));
    /** From {@code blender/build_vbat.py}. */
    private static final float FAN_Y = 0.24f;
    private static final float RADIUS = 0.42f;
    private static final float BLURS = 0.35f;
    /** One being built gets it when the ring around it is there. */
    static final double TALL = 0.5;

    private final ObjEntityMesh blades;
    private final ObjEntityMesh disc;
    private final Paintwork paint;

    FanMeshes(ResourceManager resources, String vehicle, Paintwork paint) {
        this.blades = VehicleMeshes.load(resources, vehicle + "_fan");
        this.disc = VehicleMeshes.load(resources, "rotor_disc");
        this.paint = paint;
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, double turned, float speed, boolean whole) {
        if (!whole) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0, FAN_Y, 0);
        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotation((float) (turned % (Math.PI * 2))));
        blades.submit(poseStack, collector, paint.coat(), light);
        poseStack.popPose();
        if (speed > BLURS) {
            poseStack.scale(RADIUS, RADIUS, RADIUS);
            disc.submit(poseStack, collector, BLUR, light);
        }
        poseStack.popPose();
    }
}
