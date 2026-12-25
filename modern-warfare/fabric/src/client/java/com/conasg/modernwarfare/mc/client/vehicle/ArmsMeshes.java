package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.server.packs.resources.ResourceManager;

/** An aircraft's gun, rocket pods and missiles, as they point now and with what is left. */
final class ArmsMeshes {

    /** How far the barrel slides back, and for how many ticks. */
    private static final float KICK = 0.05f;
    private static final float KICK_TICKS = 1.6f;

    /** What one frame needs to know. */
    static final class Pose {
        private double turn;
        private double raise;
        private double podRaise;
        private float kicked;
        private int rockets;
        private int missiles;

        void take(VehicleArms arms, float partialTick) {
            turn = arms.turn(partialTick);
            raise = arms.raise(partialTick);
            podRaise = arms.podRaise(partialTick);
            kicked = Math.max(0, 1 - (arms.sinceShot() + partialTick) / KICK_TICKS);
            rockets = arms.store().rounds(ShellKind.ROCKET);
            missiles = arms.store().rounds(ShellKind.HUNTER);
        }
    }

    private final ArmsSpec spec;
    private final RenderType paint;
    private final ObjEntityMesh mount;
    private final ObjEntityMesh gun;
    private final ObjEntityMesh pod;
    private final ObjEntityMesh rocket;
    private final ObjEntityMesh missile;

    ArmsMeshes(ResourceManager resources, String vehicle, ArmsSpec spec, RenderType paint) {
        this.spec = spec;
        this.paint = paint;
        mount = VehicleMeshes.load(resources, vehicle + "_gun_mount");
        gun = VehicleMeshes.load(resources, vehicle + "_gun");
        pod = VehicleMeshes.load(resources, vehicle + "_pod");
        rocket = VehicleMeshes.load(resources, vehicle + "_pod_rocket");
        missile = VehicleMeshes.load(resources, "hunter_missile");
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        at(poseStack, spec.gun().pivot());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        mount.submit(poseStack, collector, paint, light);
        poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.raise));
        poseStack.translate(0, 0, -KICK * pose.kicked);
        gun.submit(poseStack, collector, paint, light);
        poseStack.popPose();
        int pods = spec.pods().pivots().size();
        for (int i = 0; i < pods; i++) {
            at(poseStack, spec.pods().pivots().get(i));
            poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.podRaise));
            pod.submit(poseStack, collector, paint, light);
            int left = (pose.rockets + (pods - i) % pods) / pods;
            for (int tube = 0; tube < Math.min(left, TUBES.length); tube++) {
                poseStack.pushPose();
                poseStack.translate(TUBES[tube][0], TUBES[tube][1], spec.pods().length());
                rocket.submit(poseStack, collector, paint, light);
                poseStack.popPose();
            }
            poseStack.popPose();
        }
        for (int i = 0; i < Math.min(pose.missiles, spec.rails().places().size()); i++) {
            at(poseStack, spec.rails().places().get(i));
            missile.submit(poseStack, collector, paint, light);
            poseStack.popPose();
        }
    }

    private static void at(PoseStack poseStack, Vec3 place) {
        poseStack.pushPose();
        poseStack.translate(place.x(), place.y(), place.z());
    }

    /** The nineteen tubes of a pod: one, six round it, and twelve round those. Must match {@code build_apache.py}. */
    private static final float[][] TUBES = tubes();

    private static float[][] tubes() {
        float[][] out = new float[19][2];
        int n = 1;
        for (int ring = 1; ring <= 2; ring++) {
            for (int i = 0; i < 6 * ring; i++) {
                double a = Math.PI * 2 * i / (6 * ring);
                out[n++] = new float[] {(float) (Math.sin(a) * ring * 0.078), (float) (Math.cos(a) * ring * 0.078)};
            }
        }
        return out;
    }
}
