package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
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

import java.util.List;

/** A rocket launcher's moving parts, with a rocket in every full tube, and the gunner's panel. */
final class LauncherMeshes {

    /** From {@code blender/build_lars.py}, measured from the turntable's middle. */
    private static final Vec3 PANEL = new Vec3(0, 1.0, 0.076);
    private static final float PANEL_WIDTH = 0.5f;
    private static final float LINE = 0.058f;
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
    }

    private final LauncherSpec spec;
    private final RenderType paint;
    private final ObjEntityMesh turntable;
    private final ObjEntityMesh packs;
    private final ObjEntityMesh rocket;
    private final ObjEntityMesh jack;

    LauncherMeshes(ResourceManager resources, String vehicle, LauncherSpec spec, RenderType paint) {
        this.spec = spec;
        this.paint = paint;
        turntable = VehicleMeshes.load(resources, vehicle + "_turntable");
        packs = VehicleMeshes.load(resources, vehicle + "_packs");
        rocket = VehicleMeshes.load(resources, vehicle + "_rocket");
        jack = VehicleMeshes.load(resources, vehicle + "_jack");
    }

    /** Lying level and empty, for a vehicle still being built. */
    void submitStowed(PoseStack poseStack, SubmitNodeCollector collector, int light) {
        submit(poseStack, collector, light, new Pose());
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        for (int i = 0; i < spec.jacks().size(); i++) {
            Vec3 at = spec.jacks().get(i);
            poseStack.pushPose();
            poseStack.translate(at.x(), at.y() - (i < pose.jacks.length ? pose.jacks[i] : 0), at.z());
            jack.submit(poseStack, collector, paint, light);
            poseStack.popPose();
        }
        poseStack.pushPose();
        poseStack.translate(spec.turntable().x(), spec.turntable().y(), spec.turntable().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        turntable.submit(poseStack, collector, paint, light);
        if (!pose.aim.isEmpty()) {
            submitPanel(poseStack, collector, pose);
        }
        poseStack.translate(spec.hinge().x(), spec.hinge().y(), spec.hinge().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.raise));
        packs.submit(poseStack, collector, paint, light);
        for (int i = 0; i < pose.loaded.length; i++) {
            if (pose.loaded[i]) {
                Vec3 mouth = spec.tubes().get(i);
                poseStack.pushPose();
                poseStack.translate(mouth.x(), mouth.y(), mouth.z());
                rocket.submit(poseStack, collector, paint, light);
                poseStack.popPose();
            }
        }
        poseStack.popPose();
    }

    /** Which way to turn and raise it to be on target, how many rockets are left, and what is wrong. */
    private static void submitPanel(PoseStack poseStack, SubmitNodeCollector collector, Pose pose) {
        int rockets = 0;
        for (boolean full : pose.loaded) {
            rockets += full ? 1 : 0;
        }
        Snag snag = Snag.values()[Math.clamp(pose.aim.getFirst(), 0, Snag.values().length - 1)];
        poseStack.pushPose();
        poseStack.translate(PANEL.x(), PANEL.y(), PANEL.z());
        poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
        if (pose.aim.size() > 2) {
            double left = wrap(pose.aim.get(1) / 100.0 - 180 - pose.turn);
            double up = (pose.aim.get(2) - 9000) / 100.0 - pose.raise;
            line(poseStack, collector, 1, left > 0 ? "LEFT" : "RIGHT", left);
            line(poseStack, collector, 2, up > 0 ? "UP" : "DOWN", up);
        } else {
            text(poseStack, collector, 1, "RAISED", true, GREEN);
            text(poseStack, collector, 1, String.format("%.1f°", pose.raise), false, GREEN);
            text(poseStack, collector, 2, "NO TARGET SET", true, AMBER);
        }
        text(poseStack, collector, 3, "ROCKETS", true, GREEN);
        text(poseStack, collector, 3, rockets + "/" + pose.loaded.length, false, rockets > 0 ? GREEN : RED);
        text(poseStack, collector, 0, Component.translatable("panel.modern_warfare.launcher."
                + snag.name().toLowerCase(java.util.Locale.ROOT)).getString(), true, snag == Snag.NONE ? GREEN : RED);
        poseStack.popPose();
    }

    private static void line(PoseStack poseStack, SubmitNodeCollector collector, int row, String what, double degrees) {
        boolean there = Math.abs(degrees) < SMALLEST;
        text(poseStack, collector, row, there ? row == 1 ? "TURNED" : "RAISED" : what, true, there ? GREEN : AMBER);
        text(poseStack, collector, row, there ? "OK" : String.format("%.1f°", Math.abs(degrees)), false, there ? GREEN : AMBER);
    }

    private static void text(PoseStack poseStack, SubmitNodeCollector collector, int row, String text, boolean atLeft,
                             int colour) {
        Font font = Minecraft.getInstance().font;
        float scale = Math.min(LINE / 9.0f, PANEL_WIDTH / Math.max(1, font.width(text)));
        poseStack.pushPose();
        poseStack.translate(atLeft ? -PANEL_WIDTH / 2 : PANEL_WIDTH / 2, 0.105 - row * LINE, 0);
        poseStack.scale(scale, -scale, scale);
        collector.submitText(poseStack, atLeft ? 0 : -font.width(text), 0, Component.literal(text).getVisualOrderText(),
                false, Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, colour, 0, 0);
        poseStack.popPose();
    }

    private static double wrap(double degrees) {
        return degrees - 360 * Math.round(degrees / 360);
    }
}
