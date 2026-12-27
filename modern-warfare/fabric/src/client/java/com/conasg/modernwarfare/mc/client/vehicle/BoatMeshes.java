package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;

/** A boat's two outboard motors, which turn as it steers, and what keeps the game's flat water out of the boat. */
final class BoatMeshes {

    /** The post that a motor turns about, from {@code blender/build_rib.py}. */
    private static final float APART = 0.34f;
    private static final float POST_Y = 0.80f;
    private static final float POST_Z = -3.02f;
    /** In a boat being built they appear when the work has got this high. */
    static final double MOTORS_TALL = 1.5;

    /** Just under the top of the tubes, inside them: x and z round the edge, in pairs that make a strip. */
    private static final float[][] DRY = {{0.86f, -2.92f}, {0.86f, 1.9f}, {0.62f, 2.75f}, {0.25f, 3.1f}};
    private static final float RIM = 0.86f;

    private final ObjEntityMesh motor;
    private final RenderType paint;

    BoatMeshes(ResourceManager resources, String id, RenderType paint) {
        this.motor = VehicleMeshes.load(resources, id + "_outboard");
        this.paint = paint;
    }

    /** @param turned to the left, in radians */
    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, float turned) {
        for (int side = 1; side >= -1; side -= 2) {
            poseStack.pushPose();
            poseStack.translate(side * APART, POST_Y, POST_Z);
            // The screw swings to the side that the bow turns to, and pushes the stern the other way
            poseStack.rotate(Axis.YP.rotation(-turned));
            motor.submit(poseStack, collector, paint, light);
            poseStack.popPose();
        }
    }

    /** The game draws no water behind this, as with its own boats. Comes after everything that is in the boat. */
    static void keepDry(PoseStack poseStack, OrderedSubmitNodeCollector collector) {
        collector.submitCustomGeometry(poseStack, RenderTypes.waterMask(), (pose, vc) -> {
            for (int i = 0; i + 1 < DRY.length; i++) {
                float[] a = DRY[i];
                float[] b = DRY[i + 1];
                vc.addVertex(pose, -a[0], RIM, a[1]);
                vc.addVertex(pose, -b[0], RIM, b[1]);
                vc.addVertex(pose, b[0], RIM, b[1]);
                vc.addVertex(pose, a[0], RIM, a[1]);
            }
        });
    }
}
