package com.conasg.modernwarfare.mc.client.vehicle;

import java.util.Locale;
import java.util.List;
import java.util.Arrays;
import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.CraneSpec;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

/** A rocket launcher's moving parts, with a rocket in every full tube or a pod and its crane. */
final class LauncherMeshes {

    /** From {@code blender/build_himars.py}. Each lifting ram pushes from its foot on the turntable to its head under the cage, given from the hinge. */
    private static final Vec3 RAM_FOOT = new Vec3(0.30, 0.22, 0.90);
    private static final Vec3 RAM_HEAD = new Vec3(0.30, -0.46, 1.2);
    private static final double BOOM_Y = 0.53;
    private static final double CABLE_X = 0.22;
    private static final double HOOK_TOP = 0.06;

    /** What one frame needs to know. */
    static final class Pose {
        double turn;
        double raise;
        double[] jacks = new double[0];
        /** What is in the rocket in each tube, or null where there is none. */
        Filling[] loaded = new Filling[0];
        @Nullable
        PodKind pod;
        int full;
        double out;
        double cable;
        double lowered;
        double slack;
        double swing;
    }

    private final LauncherSpec spec;
    private final Paintwork paint;
    private final ObjEntityMesh turntable;
    private final ObjEntityMesh packs;
    /** One for each {@link Filling}, or none. */
    private final List<ObjEntityMesh> rockets;
    @Nullable
    private final ObjEntityMesh jack;
    @Nullable
    private final Crane crane;

    /** What a launcher that takes pods has besides. */
    private record Crane(CraneSpec spec, PodMeshes pods, ObjEntityMesh ram, ObjEntityMesh rod, ObjEntityMesh boom,
                         ObjEntityMesh tip, ObjEntityMesh hook, ObjEntityMesh cable) {
    }

    LauncherMeshes(ResourceManager resources, String vehicle, LauncherSpec spec, Paintwork paint) {
        this.spec = spec;
        this.paint = paint;
        turntable = VehicleMeshes.load(resources, vehicle + "_turntable");
        packs = VehicleMeshes.load(resources, vehicle + "_packs");
        crane = spec.crane().map(c -> new Crane(c, new PodMeshes(resources), VehicleMeshes.load(resources, vehicle + "_ram"),
                VehicleMeshes.load(resources, vehicle + "_rod"), VehicleMeshes.load(resources, vehicle + "_boom"),
                VehicleMeshes.load(resources, vehicle + "_boom_tip"), VehicleMeshes.load(resources, vehicle + "_hook"),
                VehicleMeshes.load(resources, vehicle + "_cable"))).orElse(null);
        rockets = crane != null ? List.of() : Arrays.stream(Filling.values())
                .map(kind -> VehicleMeshes.load(resources, vehicle + "_rocket_" + kind.name().toLowerCase(Locale.ROOT))).toList();
        jack = spec.jacks().isEmpty() ? null : VehicleMeshes.load(resources, vehicle + "_jack");
    }

    /** Lying level and empty, for a vehicle still being built. */
    void submitStowed(PoseStack poseStack, SubmitNodeCollector collector, int light) {
        submit(poseStack, collector, light, new Pose());
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        for (int i = 0; jack != null && i < spec.jacks().size(); i++) {
            Vec3 at = spec.jacks().get(i);
            poseStack.pushPose();
            poseStack.translate(at.x(), at.y() - (i < pose.jacks.length ? pose.jacks[i] : 0), at.z());
            jack.submit(poseStack, collector, paint.coat(), light);
            poseStack.popPose();
        }
        poseStack.pushPose();
        poseStack.translate(spec.turntable().x(), spec.turntable().y(), spec.turntable().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        turntable.submit(poseStack, collector, paint.coat(), light);
        if (crane != null) {
            submitRams(poseStack, collector, light, crane, pose.raise);
        }
        poseStack.translate(spec.hinge().x(), spec.hinge().y(), spec.hinge().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.raise));
        paint.submit(packs, "_packs", poseStack, collector, light);
        for (int i = 0; !rockets.isEmpty() && i < pose.loaded.length; i++) {
            if (pose.loaded[i] != null) {
                Vec3 mouth = spec.tubes().get(i);
                poseStack.pushPose();
                poseStack.translate(mouth.x(), mouth.y(), mouth.z());
                rockets.get(pose.loaded[i].ordinal()).submit(poseStack, collector, paint.coat(), light);
                poseStack.popPose();
            }
        }
        if (crane != null) {
            submitCrane(poseStack, collector, light, crane, pose);
        }
        poseStack.popPose();
    }

    /** The rods slide out of their cylinders as the cage rises. */
    private void submitRams(PoseStack poseStack, SubmitNodeCollector collector, int light, Crane crane, double raise) {
        double r = Math.toRadians(raise);
        double y = spec.hinge().y() + RAM_HEAD.y() * Math.cos(r) + RAM_HEAD.z() * Math.sin(r) - RAM_FOOT.y();
        double z = spec.hinge().z() + RAM_HEAD.z() * Math.cos(r) - RAM_HEAD.y() * Math.sin(r) - RAM_FOOT.z();
        float lean = (float) Math.atan2(z, y);
        for (int side = -1; side <= 1; side += 2) {
            poseStack.pushPose();
            poseStack.translate(side * RAM_FOOT.x(), RAM_FOOT.y(), RAM_FOOT.z());
            poseStack.rotate(Axis.XP.rotation(lean));
            crane.ram.submit(poseStack, collector, paint.coat(), light);
            poseStack.translate(0, Math.hypot(y, z), 0);
            crane.rod.submit(poseStack, collector, paint.coat(), light);
            poseStack.popPose();
        }
    }

    /** The beams in two stages, and the hook on its cables, with the pod below it if there is one. */
    private void submitCrane(PoseStack poseStack, SubmitNodeCollector collector, int light, Crane crane, Pose pose) {
        poseStack.pushPose();
        poseStack.translate(0, 0, pose.out / 2);
        crane.boom.submit(poseStack, collector, paint.coat(), light);
        poseStack.translate(0, 0, pose.out / 2);
        crane.tip.submit(poseStack, collector, paint.coat(), light);

        // The cables lean a little if the pod does not lie right below
        double aside = pose.slack * pose.lowered;
        double drop = BOOM_Y - PodKind.HALF_HEIGHT - HOOK_TOP + pose.cable;
        for (int side = -1; side <= 1; side += 2) {
            poseStack.pushPose();
            poseStack.translate(side * CABLE_X, BOOM_Y, crane.spec.seat().z());
            poseStack.rotate(Axis.XP.rotation((float) -Math.atan2(aside, drop)));
            poseStack.scale(1, (float) Math.hypot(aside, drop), 1);
            crane.cable.submit(poseStack, collector, paint.coat(), light);
            poseStack.popPose();
        }
        poseStack.translate(crane.spec.seat().x(), crane.spec.seat().y() - pose.cable, crane.spec.seat().z() + aside);
        poseStack.rotate(Axis.YP.rotationDegrees((float) (pose.swing * pose.lowered)));
        if (pose.pod != null) {
            crane.pods.submit(poseStack, collector, light, pose.pod, pose.full);
        }
        poseStack.translate(0, PodKind.HALF_HEIGHT, 0);
        crane.hook.submit(poseStack, collector, paint.coat(), light);
        poseStack.popPose();
    }
}
