package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.RotorSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;

/** A helicopter's two rotors. Turning fast they blur into a faint disc, with the blades still showing through it. */
final class RotorMeshes {

    private static final RenderType BLUR = RenderTypes.entityTranslucentCull(ModernWarfare.id("textures/entity/rotor_blur.png"));
    /** The blur comes in above this share of the full speed. */
    private static final double BLURS = 0.45;
    /** The tail rotor turns this many times for each turn of the main one. */
    private static final int TAIL_TURNS = 5;
    private static final float DROOP = 2.2f;

    private final RotorSpec spec;
    private final RenderType paint;
    private final ObjEntityMesh hub;
    private final ObjEntityMesh blade;
    private final ObjEntityMesh stub;
    private final ObjEntityMesh tail;
    private final ObjEntityMesh disc;

    RotorMeshes(ResourceManager resources, String vehicle, RotorSpec spec, RenderType paint) {
        this.spec = spec;
        this.paint = paint;
        hub = VehicleMeshes.load(resources, vehicle + "_rotor_hub");
        blade = VehicleMeshes.load(resources, vehicle + "_rotor_blade");
        stub = VehicleMeshes.load(resources, vehicle + "_rotor_stub");
        tail = VehicleMeshes.load(resources, vehicle + "_rotor_tail");
        disc = VehicleMeshes.load(resources, "rotor_disc");
    }

    /**
     * @param turned  which way the main rotor points, in radians
     * @param speed   how fast it turns, from 0 to 1
     * @param whole   whether it still has its blades
     * @param hasTail whether the tail rotor is still there
     */
    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, double turned, float speed, boolean whole, boolean hasTail) {
        poseStack.pushPose();
        poseStack.translate(spec.hub().x(), spec.hub().y(), spec.hub().z());
        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotation((float) (turned % (Math.PI * 2))));
        hub.submit(poseStack, collector, paint, light);
        for (int i = 0; i < 4; i++) {
            poseStack.pushPose();
            poseStack.rotate(Axis.YP.rotationDegrees(90.0f * i));
            // At rest they hang; turning, they fly out straight and then lift a little
            poseStack.rotate(Axis.ZP.rotationDegrees(DROOP * (1.6f * speed * speed - 1)));
            (whole ? blade : stub).submit(poseStack, collector, paint, light);
            poseStack.popPose();
        }
        poseStack.popPose();
        if (whole && speed > BLURS) {
            float size = (float) spec.radius();
            poseStack.scale(size, size, size);
            disc.submit(poseStack, collector, BLUR, light);
        }
        poseStack.popPose();
        if (!hasTail) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(spec.tail().x(), spec.tail().y(), spec.tail().z());
        poseStack.pushPose();
        poseStack.rotate(Axis.XP.rotation((float) (turned * TAIL_TURNS % (Math.PI * 2))));
        tail.submit(poseStack, collector, paint, light);
        poseStack.popPose();
        if (speed > BLURS) {
            float size = (float) spec.tailRadius();
            poseStack.rotate(Axis.ZP.rotationDegrees(90.0f));
            poseStack.scale(size, size, size);
            disc.submit(poseStack, collector, BLUR, light);
        }
        poseStack.popPose();
    }
}
