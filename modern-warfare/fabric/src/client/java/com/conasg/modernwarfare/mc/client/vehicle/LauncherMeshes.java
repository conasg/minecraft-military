package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.CraneSpec;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.LightCoordsUtil;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** A rocket launcher's moving parts, with a rocket in every full tube or a pod and its crane, and the gunner's panel. */
final class LauncherMeshes {

    /** The gunner's screen: its middle, how wide it is, and the height of a line. */
    private record Panel(Vec3 at, float width, float line) {
    }

    /** From {@code blender/build_lars.py}, measured from the turntable's middle. */
    private static final Panel ON_TURNTABLE = new Panel(new Vec3(0, 1.0, 0.076), 0.5f, 0.058f);
    /** The rest is from {@code blender/build_himars.py}. This is measured from the vehicle's own middle. */
    private static final Panel IN_CAB = new Panel(new Vec3(0, 1.968, 2.944), 0.44f, 0.05f);
    /** Each lifting ram pushes from its foot on the turntable to its head under the cage, given from the hinge. */
    private static final Vec3 RAM_FOOT = new Vec3(0.30, 0.22, 0.90);
    private static final Vec3 RAM_HEAD = new Vec3(0.30, -0.46, 1.2);
    private static final double BOOM_Y = 0.53;
    private static final double CABLE_X = 0.22;
    private static final double HOOK_TOP = 0.06;
    private static final int GREEN = 0xFF50E070;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5040;
    private static final double SMALLEST = 0.1;

    /** What one frame needs to know. */
    static final class Pose {
        double turn;
        double raise;
        double[] jacks = new double[0];
        boolean[] loaded = new boolean[0];
        List<Integer> aim = List.of();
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
    private final RenderType paint;
    private final ObjEntityMesh turntable;
    private final ObjEntityMesh packs;
    @Nullable
    private final ObjEntityMesh rocket;
    @Nullable
    private final ObjEntityMesh jack;
    @Nullable
    private final Crane crane;

    /** What a launcher that takes pods has besides. */
    private record Crane(CraneSpec spec, PodMeshes pods, ObjEntityMesh ram, ObjEntityMesh rod, ObjEntityMesh boom,
                         ObjEntityMesh tip, ObjEntityMesh hook, ObjEntityMesh cable) {
    }

    LauncherMeshes(ResourceManager resources, String vehicle, LauncherSpec spec, RenderType paint) {
        this.spec = spec;
        this.paint = paint;
        turntable = VehicleMeshes.load(resources, vehicle + "_turntable");
        packs = VehicleMeshes.load(resources, vehicle + "_packs");
        crane = spec.crane().map(c -> new Crane(c, new PodMeshes(resources), VehicleMeshes.load(resources, vehicle + "_ram"),
                VehicleMeshes.load(resources, vehicle + "_rod"), VehicleMeshes.load(resources, vehicle + "_boom"),
                VehicleMeshes.load(resources, vehicle + "_boom_tip"), VehicleMeshes.load(resources, vehicle + "_hook"),
                VehicleMeshes.load(resources, vehicle + "_cable"))).orElse(null);
        rocket = crane != null ? null : VehicleMeshes.load(resources, vehicle + "_rocket");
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
            jack.submit(poseStack, collector, paint, light);
            poseStack.popPose();
        }
        if (!pose.aim.isEmpty() && !spec.gunnerTurns()) {
            submitPanel(poseStack, collector, pose, IN_CAB);
        }
        poseStack.pushPose();
        poseStack.translate(spec.turntable().x(), spec.turntable().y(), spec.turntable().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        turntable.submit(poseStack, collector, paint, light);
        if (!pose.aim.isEmpty() && spec.gunnerTurns()) {
            submitPanel(poseStack, collector, pose, ON_TURNTABLE);
        }
        if (crane != null) {
            submitRams(poseStack, collector, light, crane, pose.raise);
        }
        poseStack.translate(spec.hinge().x(), spec.hinge().y(), spec.hinge().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.raise));
        packs.submit(poseStack, collector, paint, light);
        for (int i = 0; rocket != null && i < pose.loaded.length; i++) {
            if (pose.loaded[i]) {
                Vec3 mouth = spec.tubes().get(i);
                poseStack.pushPose();
                poseStack.translate(mouth.x(), mouth.y(), mouth.z());
                rocket.submit(poseStack, collector, paint, light);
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
            crane.ram.submit(poseStack, collector, paint, light);
            poseStack.translate(0, Math.hypot(y, z), 0);
            crane.rod.submit(poseStack, collector, paint, light);
            poseStack.popPose();
        }
    }

    /** The beams in two stages, and the hook on its cables, with the pod below it if there is one. */
    private void submitCrane(PoseStack poseStack, SubmitNodeCollector collector, int light, Crane crane, Pose pose) {
        poseStack.pushPose();
        poseStack.translate(0, 0, pose.out / 2);
        crane.boom.submit(poseStack, collector, paint, light);
        poseStack.translate(0, 0, pose.out / 2);
        crane.tip.submit(poseStack, collector, paint, light);

        // The cables lean a little if the pod does not lie right below
        double aside = pose.slack * pose.lowered;
        double drop = BOOM_Y - PodKind.HALF_HEIGHT - HOOK_TOP + pose.cable;
        for (int side = -1; side <= 1; side += 2) {
            poseStack.pushPose();
            poseStack.translate(side * CABLE_X, BOOM_Y, crane.spec.seat().z());
            poseStack.rotate(Axis.XP.rotation((float) -Math.atan2(aside, drop)));
            poseStack.scale(1, (float) Math.hypot(aside, drop), 1);
            crane.cable.submit(poseStack, collector, paint, light);
            poseStack.popPose();
        }
        poseStack.translate(crane.spec.seat().x(), crane.spec.seat().y() - pose.cable, crane.spec.seat().z() + aside);
        poseStack.rotate(Axis.YP.rotationDegrees((float) (pose.swing * pose.lowered)));
        if (pose.pod != null) {
            crane.pods.submit(poseStack, collector, light, pose.pod, pose.full);
        }
        poseStack.translate(0, PodKind.HALF_HEIGHT, 0);
        crane.hook.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }

    /** Which way to turn and raise it to be on target, how many rockets are left, and what is wrong. */
    private static void submitPanel(PoseStack poseStack, SubmitNodeCollector collector, Pose pose, Panel panel) {
        int rockets = 0;
        for (boolean full : pose.loaded) {
            rockets += full ? 1 : 0;
        }
        int tubes = pose.pod == null ? pose.loaded.length : pose.pod.tubes().size();
        Snag snag = Snag.values()[Math.clamp(pose.aim.getFirst(), 0, Snag.values().length - 1)];
        poseStack.pushPose();
        poseStack.translate(panel.at.x(), panel.at.y(), panel.at.z());
        poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
        if (pose.aim.size() > 2) {
            double left = wrap(pose.aim.get(1) / 100.0 - 180 - pose.turn);
            double up = (pose.aim.get(2) - 9000) / 100.0 - pose.raise;
            line(poseStack, collector, panel, 1, left > 0 ? "LEFT" : "RIGHT", left);
            line(poseStack, collector, panel, 2, up > 0 ? "UP" : "DOWN", up);
        } else {
            text(poseStack, collector, panel, 1, "RAISED", true, GREEN);
            text(poseStack, collector, panel, 1, String.format("%.1f°", pose.raise), false, GREEN);
            text(poseStack, collector, panel, 2, "NO TARGET SET", true, AMBER);
        }
        text(poseStack, collector, panel, 3, pose.pod == PodKind.MISSILE ? "MISSILE" : "ROCKETS", true, GREEN);
        text(poseStack, collector, panel, 3, rockets + "/" + tubes, false, rockets > 0 ? GREEN : RED);
        text(poseStack, collector, panel, 0, Component.translatable("panel.modern_warfare.launcher."
                + snag.name().toLowerCase(java.util.Locale.ROOT)).getString(), true, snag == Snag.NONE ? GREEN : RED);
        poseStack.popPose();
    }

    private static void line(PoseStack poseStack, SubmitNodeCollector collector, Panel panel, int row, String what, double degrees) {
        boolean there = Math.abs(degrees) < SMALLEST;
        text(poseStack, collector, panel, row, there ? row == 1 ? "TURNED" : "RAISED" : what, true, there ? GREEN : AMBER);
        text(poseStack, collector, panel, row, there ? "OK" : String.format("%.1f°", Math.abs(degrees)), false, there ? GREEN : AMBER);
    }

    private static void text(PoseStack poseStack, SubmitNodeCollector collector, Panel panel, int row, String text,
                             boolean atLeft, int colour) {
        Font font = Minecraft.getInstance().font;
        float scale = Math.min(panel.line / 9.0f, panel.width / Math.max(1, font.width(text)));
        poseStack.pushPose();
        poseStack.translate(atLeft ? -panel.width / 2 : panel.width / 2, (1.81 - row) * panel.line, 0);
        poseStack.scale(scale, -scale, scale);
        collector.submitText(poseStack, atLeft ? 0 : -font.width(text), 0, Component.literal(text).getVisualOrderText(),
                false, Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, colour, 0, 0);
        poseStack.popPose();
    }

    private static double wrap(double degrees) {
        return degrees - 360 * Math.round(degrees / 360);
    }
}
