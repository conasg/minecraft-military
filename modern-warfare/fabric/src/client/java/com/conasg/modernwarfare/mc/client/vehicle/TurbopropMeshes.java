package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.WheelSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.List;
import java.util.stream.IntStream;

/**
 * The wings of a big plane with a propeller on each engine, and the legs of its wheels, which go straight up into the
 * fuselage. Sizes are those in {@code blender/build_a400m.py}.
 */
final class TurbopropMeshes {

    private static final RenderType BLUR = RenderTypes.entityTranslucentCull(ModernWarfare.id("textures/entity/rotor_blur.png"));
    private static final float HUB_Y = 4.95f;
    private static final float HUB_Z = 5.45f;
    private static final float RADIUS = 2.13f;
    private static final float BLURS = 0.35f;
    private static final float NOSE_UP = 1.15f;
    private static final float MAIN_UP = 0.80f;
    /** The nose leg has a wheel on either side. */
    static final float TWIN = 0.24f;

    private final ObjEntityMesh left;
    private final ObjEntityMesh right;
    private final ObjEntityMesh blades;
    private final ObjEntityMesh disc;
    private final ObjEntityMesh noseLeg;
    private final ObjEntityMesh mainLeg;
    private final Paintwork paint;
    private final List<WheelSpec> wheels;
    /** Which parts are engines, and how far to the left each of them is. */
    private final int[] engines;
    private final float[] across;

    TurbopropMeshes(ResourceManager resources, VehicleSpec spec, Paintwork paint) {
        this.left = VehicleMeshes.load(resources, spec.id() + "_wing_left");
        this.right = VehicleMeshes.load(resources, spec.id() + "_wing_right");
        this.blades = VehicleMeshes.load(resources, spec.id() + "_fan");
        this.disc = VehicleMeshes.load(resources, "rotor_disc");
        this.noseLeg = VehicleMeshes.load(resources, spec.id() + "_leg_nose");
        this.mainLeg = VehicleMeshes.load(resources, spec.id() + "_leg_main");
        this.paint = paint;
        this.wheels = spec.wheels();
        this.engines = IntStream.range(0, spec.parts().size()).filter(i -> spec.parts().get(i).kind() == PartSpec.Kind.ENGINE).toArray();
        this.across = new float[engines.length];
        for (int i = 0; i < engines.length; i++) {
            Vec3 middle = spec.parts().get(engines[i]).box().middle();
            across[i] = (float) middle.x();
        }
    }

    /** @param broken for each part of the vehicle, 2 if it is gone */
    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, double turned, float speed, float gear, int[] broken, boolean leftWing, boolean rightWing) {
        if (leftWing) {
            paint.submit(left, "_wing_left", poseStack, collector, light);
        }
        if (rightWing) {
            paint.submit(right, "_wing_right", poseStack, collector, light);
        }
        for (int i = 0; i < engines.length; i++) {
            if (across[i] > 0 ? !leftWing : !rightWing) {
                continue;
            }
            boolean turns = broken[engines[i]] < 2;
            poseStack.pushPose();
            poseStack.translate(across[i], HUB_Y, HUB_Z);
            poseStack.pushPose();
            // The two on each wing turn against each other, as on the real one
            poseStack.rotate(Axis.ZP.rotation(turns ? (float) ((i % 2 == 0 ? turned : -turned) % (Math.PI * 2)) + i : i * 0.7f));
            blades.submit(poseStack, collector, paint.coat(), light);
            poseStack.popPose();
            if (turns && speed > BLURS) {
                poseStack.rotate(Axis.XP.rotationDegrees(90));
                poseStack.scale(RADIUS, RADIUS, RADIUS);
                disc.submit(poseStack, collector, BLUR, light);
            }
            poseStack.popPose();
        }
        if (gear > GONE) {
            for (int i = 0; i < wheels.size(); i++) {
                Vec3 hub = wheels.get(i).hub();
                poseStack.pushPose();
                fold(poseStack, i, gear);
                poseStack.translate(hub.x(), wheels.get(i).radius(), hub.z());
                (i == 0 ? noseLeg : mainLeg).submit(poseStack, collector, paint.coat(), light);
                poseStack.popPose();
            }
        }
    }

    private static final float GONE = 0.03f;

    static boolean hasWheels(float gear) {
        return gear > GONE;
    }

    static void fold(PoseStack poseStack, int wheel, float gear) {
        poseStack.translate(0, (1 - gear) * (wheel == 0 ? NOSE_UP : MAIN_UP), 0);
    }

    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, int parts, float height) {
        left.submitBelow(poseStack, collector, paint.coat(), light, height);
        right.submitBelow(poseStack, collector, paint.coat(), light, height);
        if (height > HUB_Y + RADIUS) {
            submit(poseStack, collector, light, 0, 0, 1, new int[parts], true, true);
        }
    }
}
