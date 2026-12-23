package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.CargoSpec;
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

/** The painted parts of a vehicle, for one on the road or one still being built. */
final class VehicleMeshes {

    /** From the model script. */
    private static final Vec3 STEERING_HUB = new Vec3(0.5, 1.46, 0.56);
    private static final float STEERING_TILT = 32.0f;
    private static final Vec3 SPEEDOMETER = new Vec3(0.641, 1.35, 0.692);
    private static final Vec3 FUEL_GAUGE = new Vec3(0.354, 1.35, 0.692);
    /** From one end of a dial to the other, with the needle straight up in the middle. */
    private static final float DIAL_SWEEP = 240.0f;

    final RenderType paint;
    final ObjEntityMesh body;
    final ObjEntityMesh wheel;
    private final ObjEntityMesh steering;
    private final ObjEntityMesh bench;
    private final ObjEntityMesh needle;

    VehicleMeshes(ResourceManager resources, VehicleSpec spec) {
        paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + spec.id() + ".png"));
        body = load(resources, spec.id());
        wheel = load(resources, spec.id() + "_wheel");
        steering = load(resources, spec.id() + "_steering");
        bench = load(resources, spec.id() + "_bench");
        needle = load(resources, spec.id() + "_needle");
    }

    static ObjEntityMesh load(ResourceManager resources, String name) {
        return ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/" + name + ".obj"));
    }

    void submitSteering(PoseStack poseStack, SubmitNodeCollector collector, int light, float turned) {
        poseStack.pushPose();
        poseStack.translate(STEERING_HUB.x(), STEERING_HUB.y(), STEERING_HUB.z());
        poseStack.rotate(Axis.XP.rotationDegrees(STEERING_TILT));
        poseStack.rotate(Axis.ZP.rotation(-turned));
        steering.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }

    /** The needles on the dashboard. Both run from 0 to 1. */
    void submitDials(PoseStack poseStack, SubmitNodeCollector collector, int light, float speed, float fuel) {
        submitNeedle(poseStack, collector, light, SPEEDOMETER, speed);
        submitNeedle(poseStack, collector, light, FUEL_GAUGE, fuel);
    }

    private void submitNeedle(PoseStack poseStack, SubmitNodeCollector collector, int light, Vec3 dial, float reading) {
        poseStack.pushPose();
        poseStack.translate(dial.x(), dial.y(), dial.z());
        poseStack.rotate(Axis.ZP.rotationDegrees((Math.clamp(reading, 0.0f, 1.0f) - 0.5f) * DIAL_SWEEP));
        needle.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }

    /** The bench that folds away when there is a chest at this place. */
    void submitBench(PoseStack poseStack, SubmitNodeCollector collector, int light, VehicleSpec spec, CargoSpec place) {
        Vec3 hips = spec.seats().get(place.seat()).hips();
        poseStack.pushPose();
        poseStack.translate(0, 0, hips.z());
        if (hips.x() < 0) {
            poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
        }
        bench.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }

    /** As much of it as has been built, from the ground up to {@code height}. */
    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, VehicleSpec spec, double height) {
        body.submitBelow(poseStack, collector, paint, light, (float) height);
        for (WheelSpec w : spec.wheels()) {
            if (height > w.hub().y() + w.radius()) {
                poseStack.pushPose();
                poseStack.translate(w.hub().x(), w.radius(), w.hub().z());
                if (w.hub().x() < 0) {
                    poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
                }
                wheel.submit(poseStack, collector, paint, light);
                poseStack.popPose();
            }
        }
        if (height > STEERING_HUB.y() + 0.2) {
            submitSteering(poseStack, collector, light, 0);
            submitDials(poseStack, collector, light, 0, 0);
        }
        for (CargoSpec place : spec.cargo()) {
            if (height > place.box().minY() + 0.6) {
                submitBench(poseStack, collector, light, spec, place);
            }
        }
    }
}
