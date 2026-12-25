package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.TowSpec;
import com.conasg.modernwarfare.core.vehicle.TurretSpec;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

/** A vehicle's turret, the mount that tips in it, and the barrel, which also kicks back. */
final class TurretGunMeshes {

    /** How far the barrel slides back as it fires, and how many ticks it takes to come most of the way out. */
    private static final double KICK = 0.17;
    private static final double RETURN = 1.3;
    /** A burnt-out vehicle sinks on its springs. */
    private static final float SUNK = 0.06f;

    /** What one frame needs to know. */
    static final class Pose {
        double turn;
        double raise;
        double kicked;
        double open;
        int missiles;

        void take(VehicleTurret turret, float partialTick) {
            turn = turret.turn(partialTick);
            raise = turret.raise(partialTick);
            kicked = KICK * Math.exp(-(turret.sinceShot() + partialTick) / RETURN);
            open = turret.towOpen(partialTick);
            missiles = turret.gun().rounds(ShellKind.MISSILE);
        }
    }

    private final TurretSpec spec;
    private final RenderType paint;
    private final RenderType burnt;
    private final ObjEntityMesh turret;
    private final ObjEntityMesh mount;
    private final ObjEntityMesh barrel;
    @Nullable
    private final ObjEntityMesh tow;
    @Nullable
    private final ObjEntityMesh towRound;
    private final ObjEntityMesh turretWreck;
    private final ObjEntityMesh mountWreck;
    private final ObjEntityMesh barrelWreck;

    TurretGunMeshes(ResourceManager resources, String vehicle, TurretSpec spec, RenderType paint, RenderType burnt) {
        this.spec = spec;
        this.paint = paint;
        this.burnt = burnt;
        turret = VehicleMeshes.load(resources, vehicle + "_turret");
        mount = VehicleMeshes.load(resources, vehicle + "_mount");
        barrel = VehicleMeshes.load(resources, vehicle + "_barrel");
        tow = spec.tow().isPresent() ? VehicleMeshes.load(resources, vehicle + "_tow") : null;
        towRound = spec.tow().isPresent() ? VehicleMeshes.load(resources, vehicle + "_tow_round") : null;
        turretWreck = VehicleMeshes.load(resources, vehicle + "_turret_wreck");
        mountWreck = VehicleMeshes.load(resources, vehicle + "_mount_wreck");
        barrelWreck = VehicleMeshes.load(resources, vehicle + "_barrel_wreck");
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        submit(poseStack, collector, light, pose, pose.raise, paint, turret, mount, barrel);
        submitTow(poseStack, collector, light, pose);
    }

    /** The missile launcher, which swings up and out from the turret's side and then tips with the gun. */
    private void submitTow(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        TowSpec at = spec.tow().orElse(null);
        if (at == null || tow == null || towRound == null) {
            return;
        }
        Vec3 pivot = spec.ring().add(at.hinge()).add(at.pivot());
        double smooth = pose.open * pose.open * (3 - 2 * pose.open);
        poseStack.pushPose();
        poseStack.translate(spec.ring().x(), spec.ring().y(), spec.ring().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        poseStack.translate(pivot.x() - spec.ring().x(), pivot.y() - spec.ring().y(), pivot.z() - spec.ring().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) (-at.tip(pose.raise) * smooth)));
        poseStack.translate(-at.pivot().x(), -at.pivot().y(), -at.pivot().z());
        poseStack.rotate(Axis.ZP.rotationDegrees((float) (90 * smooth)));
        tow.submit(poseStack, collector, paint, light);
        for (int tube = 0; tube < pose.missiles; tube++) {
            Vec3 middle = at.folded(tube);
            poseStack.pushPose();
            poseStack.translate(middle.x(), middle.y(), middle.z());
            towRound.submit(poseStack, collector, paint, light);
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    /** With no pressure left to hold it, the gun droops. */
    void submitWreck(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        poseStack.pushPose();
        poseStack.translate(0, -SUNK, 0);
        submit(poseStack, collector, light, pose, spec.lowestAt(pose.turn), burnt, turretWreck, mountWreck, barrelWreck);
        poseStack.popPose();
    }

    private void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, double raise,
                        RenderType type, ObjEntityMesh top, ObjEntityMesh tipping, ObjEntityMesh tube) {
        poseStack.pushPose();
        poseStack.translate(spec.ring().x(), spec.ring().y(), spec.ring().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        top.submit(poseStack, collector, type, light);
        poseStack.translate(spec.trunnion().x(), spec.trunnion().y(), spec.trunnion().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) -raise));
        tipping.submit(poseStack, collector, type, light);
        poseStack.translate(0, 0, -pose.kicked);
        tube.submit(poseStack, collector, type, light);
        poseStack.popPose();
    }

    /** As much as has been built, up to {@code height} above the ground. */
    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, double height) {
        Vec3 at = spec.ring();
        double pivot = at.y() + spec.trunnion().y();
        poseStack.pushPose();
        poseStack.translate(at.x(), at.y(), at.z());
        turret.submitBelow(poseStack, collector, paint, light, (float) (height - at.y()));
        if (height > pivot) {
            poseStack.translate(spec.trunnion().x(), spec.trunnion().y(), spec.trunnion().z());
            mount.submit(poseStack, collector, paint, light);
            barrel.submit(poseStack, collector, paint, light);
        }
        poseStack.popPose();
        if (height > pivot) {
            submitTow(poseStack, collector, light, new Pose());
        }
    }

    /** Moves something drawn in the vehicle's space to where it belongs on the turret. */
    void swing(PoseStack poseStack, Pose pose) {
        poseStack.translate(spec.ring().x(), spec.ring().y(), spec.ring().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        poseStack.translate(-spec.ring().x(), -spec.ring().y(), -spec.ring().z());
    }
}
