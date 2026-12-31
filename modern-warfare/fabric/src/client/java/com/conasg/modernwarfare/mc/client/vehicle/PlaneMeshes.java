package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.LightCoordsUtil;

/**
 * What moves on a plane: the small wings in front, the flaps behind the big ones, the airbrakes and the legs of its
 * wheels. The places they turn about are the ones in {@code blender/build_gripen.py}. Its wings are here because they can
 * be lost.
 */
final class PlaneMeshes {

    private static final Vec3 CANARD = new Vec3(1.05, 2.22, 2.05);
    private static final Vec3 ELEVON = new Vec3(0, 1.98, -3.50);
    private static final Vec3 BRAKE = new Vec3(0.86, 1.90, -4.35);
    /** The nose wheel, then the left and right, as the wheels are listed in the vehicle's spec. */
    private static final Vec3[] LEGS = {new Vec3(0, 1.40, 4.5), new Vec3(0.95, 1.36, -0.7), new Vec3(-0.95, 1.36, -0.7)};
    private static final Vec3 NOZZLE = new Vec3(0, 1.81, -6.1);

    /** Degrees. The front leg folds back and the others forward, and all of them a little inwards. */
    private static final float FOLDS = 92;
    private static final double DRAWN_IN = 0.36;
    private static final double DRAWN_UP = 0.14;
    private static final float BRAKE_OPENS = 48;
    /** On the ground the front wings tip right over to hold the wheels down and catch the air. */
    private static final double CANARD_BRAKES = 0.95;

    private static final int FLAME_SIDES = 10;
    /** How far back it reaches and how wide it is there, from the middle of the flame outwards. */
    private static final float[][] FLAMES = {{1.9f, 0.20f}, {3.3f, 0.30f}, {4.6f, 0.40f}};
    private static final int[] FLAME_COLOURS = {0xB0FFF1D0, 0x70FFB060, 0x38FF6A28};

    /** What one frame needs to know. */
    static final class Pose {
        private float gear = 1;
        private float canard;
        private float elevonLeft;
        private float elevonRight;
        private float brakes;
        private float burner;
        private float flicker;
        private boolean leftWing = true;
        private boolean rightWing = true;

        void take(VehicleEntity vehicle, VehicleState now, float partialTick) {
            gear = (float) vehicle.gear(partialTick);
            brakes = (float) vehicle.airbrakes(partialTick);
            leftWing = !vehicle.damage().isWingLost(true);
            rightWing = !vehicle.damage().isWingLost(false);
            double speed = now.velocity().length();
            Vec3 air = now.rotation().inverse().rotate(now.velocity());
            double working = Math.clamp((speed - 8) / 12, 0.0, 1.0);
            double meets = speed < 3 ? 0 : Math.atan2(-air.y(), Math.max(1, air.z()));
            double pull = vehicle.load() - 1;
            boolean stopping = !vehicle.isFlying() && brakes > 0;
            canard = (float) (stopping ? CANARD_BRAKES * brakes : working * Math.clamp(0.6 * meets - 0.05 * pull, -0.5, 0.5));
            double roll = now.spin().dot(now.forward());
            double raise = working * Math.clamp(0.045 * pull, -0.3, 0.3);
            elevonLeft = (float) (raise - working * Math.clamp(roll * 0.11, -0.35, 0.35));
            elevonRight = (float) (raise + working * Math.clamp(roll * 0.11, -0.35, 0.35));
            burner = vehicle.burner();
            flicker = 0.92f + 0.08f * (float) Math.sin((vehicle.tickCount + partialTick) * 5.1);
        }

        boolean hasWheels() {
            return gear > 0.03f;
        }
    }

    private final Paintwork paint;
    private final ObjEntityMesh[] wings;
    private final ObjEntityMesh[] canards;
    private final ObjEntityMesh[] elevons;
    private final ObjEntityMesh[] brakes;
    private final ObjEntityMesh[] legs;

    PlaneMeshes(ResourceManager resources, VehicleSpec spec, Paintwork paint) {
        this.paint = paint;
        wings = pair(resources, spec, "wing");
        canards = pair(resources, spec, "canard");
        elevons = pair(resources, spec, "elevon");
        brakes = pair(resources, spec, "brake");
        ObjEntityMesh[] main = pair(resources, spec, "leg");
        legs = new ObjEntityMesh[] {VehicleMeshes.load(resources, spec.id() + "_leg_nose"), main[0], main[1]};
    }

    private static ObjEntityMesh[] pair(ResourceManager resources, VehicleSpec spec, String what) {
        return new ObjEntityMesh[] {VehicleMeshes.load(resources, spec.id() + "_" + what + "_left"), VehicleMeshes.load(resources, spec.id() + "_" + what + "_right")};
    }

    /** Moves something that hangs on a leg, given in the vehicle's space, to where the leg has folded it. */
    static void fold(PoseStack poseStack, int leg, Pose pose) {
        float up = 1 - pose.gear;
        if (up <= 0 || leg >= LEGS.length) {
            return;
        }
        Vec3 at = LEGS[leg];
        poseStack.translate(at.x() - Math.signum(at.x()) * DRAWN_IN * up, at.y() + DRAWN_UP * up, at.z());
        poseStack.rotate(Axis.XP.rotationDegrees((leg == 0 ? FOLDS : -FOLDS) * up));
        poseStack.translate(-at.x(), -at.y(), -at.z());
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        for (int side = 0; side < 2; side++) {
            int way = side == 0 ? 1 : -1;
            if (side == 0 ? pose.leftWing : pose.rightWing) {
                paint.submit(wings[side], side == 0 ? "_wing_left" : "_wing_right", poseStack, collector, light);
                turned(poseStack, collector, light, elevons[side], ELEVON, 1, Axis.XP, side == 0 ? pose.elevonLeft : pose.elevonRight);
            }
            turned(poseStack, collector, light, canards[side], CANARD, way, Axis.XP, pose.canard);
            // Its front edge is the hinge, and the back swings out
            turned(poseStack, collector, light, brakes[side], BRAKE, way, Axis.YP, (float) Math.toRadians(-way * BRAKE_OPENS * pose.brakes));
        }
        if (pose.hasWheels()) {
            for (int i = 0; i < legs.length; i++) {
                poseStack.pushPose();
                fold(poseStack, i, pose);
                poseStack.translate(LEGS[i].x(), LEGS[i].y(), LEGS[i].z());
                legs[i].submit(poseStack, collector, paint.coat(), light);
                poseStack.popPose();
            }
        }
        if (pose.burner > 0) {
            submitFlame(poseStack, collector, pose.burner * pose.flicker);
        }
    }

    private void turned(PoseStack poseStack, SubmitNodeCollector collector, int light, ObjEntityMesh mesh, Vec3 at, int side, Axis axis, float by) {
        poseStack.pushPose();
        poseStack.translate(side * at.x(), at.y(), at.z());
        poseStack.rotate(axis.rotation(by));
        mesh.submit(poseStack, collector, paint.coat(), light);
        poseStack.popPose();
    }

    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, float height) {
        for (ObjEntityMesh wing : wings) {
            wing.submitBelow(poseStack, collector, paint.coat(), light, height);
        }
        for (int i = 0; i < legs.length; i++) {
            poseStack.pushPose();
            poseStack.translate(LEGS[i].x(), LEGS[i].y(), LEGS[i].z());
            legs[i].submitBelow(poseStack, collector, paint.coat(), light, (float) (height - LEGS[i].y()));
            poseStack.popPose();
        }
        if (height > CANARD.y() + 0.1) {
            for (int side = 0; side < 2; side++) {
                int way = side == 0 ? 1 : -1;
                turned(poseStack, collector, light, canards[side], CANARD, way, Axis.XP, 0);
                turned(poseStack, collector, light, elevons[side], ELEVON, 1, Axis.XP, 0);
                turned(poseStack, collector, light, brakes[side], BRAKE, way, Axis.YP, 0);
            }
        }
    }

    /** Three long cones, one inside the other, that fade toward their ends. */
    private static void submitFlame(PoseStack poseStack, SubmitNodeCollector collector, float strength) {
        poseStack.pushPose();
        poseStack.translate(NOZZLE.x(), NOZZLE.y(), NOZZLE.z());
        collector.submitCustomGeometry(poseStack, PanelCanvas.SHINING, (pose, vc) -> {
            for (int f = 0; f < FLAMES.length; f++) {
                float length = FLAMES[f][0] * (0.55f + 0.45f * strength);
                float wide = FLAMES[f][1];
                int solid = FLAME_COLOURS[f];
                int faint = solid & 0xFFFFFF;
                for (int i = 0; i < FLAME_SIDES; i++) {
                    double a = i * Math.PI * 2 / FLAME_SIDES;
                    double b = (i + 1) * Math.PI * 2 / FLAME_SIDES;
                    // Widest a little way out, then drawn to a point, and seen from inside as well
                    ring(pose, vc, a, b, 0, wide * 0.92f, length * 0.25f, wide, solid, solid);
                    ring(pose, vc, a, b, length * 0.25f, wide, length, wide * 0.15f, solid, faint);
                    ring(pose, vc, b, a, 0, wide * 0.92f, length * 0.25f, wide, solid, solid);
                    ring(pose, vc, b, a, length * 0.25f, wide, length, wide * 0.15f, solid, faint);
                }
            }
        });
        poseStack.popPose();
    }

    private static void ring(PoseStack.Pose pose, VertexConsumer vc, double a, double b, float from, float r0, float to, float r1, int near, int far) {
        flame(pose, vc, a, r0, from, near);
        flame(pose, vc, b, r0, from, near);
        flame(pose, vc, b, r1, to, far);
        flame(pose, vc, a, r1, to, far);
    }

    private static void flame(PoseStack.Pose pose, VertexConsumer vc, double turn, float r, float back, int colour) {
        vc.addVertex(pose, (float) Math.cos(turn) * r, (float) Math.sin(turn) * r, -back).setColor(colour).setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }
}
