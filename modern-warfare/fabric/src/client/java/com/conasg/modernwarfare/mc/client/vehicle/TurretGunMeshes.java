package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.vehicle.LoaderSpec;
import com.conasg.modernwarfare.core.vehicle.SearchRadar;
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

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** A vehicle's turret, the mount that tips in it, and the barrel, which also kicks back. */
final class TurretGunMeshes {

    /** How many ticks the barrel takes to come most of the way out again, for each block that it slid back. */
    private static final double RETURN = 7.7;
    /** How far the breech block drops to let a round in. */
    private static final double DROP = 0.21;
    /** When the breech opens, the round leaves its rack, it is rammed in and the breech shuts, as shares of the whole. */
    private static final double OPEN = 0.12;
    private static final double AT_BREECH = 0.62;
    private static final double IN = 0.85;
    private static final double SHUT = 0.95;
    /** How far behind the breech a round is held before it is rammed. */
    private static final double BEHIND = 0.95;
    /** A burnt-out vehicle sinks on its springs. */
    private static final float SUNK = 0.06f;

    /** What one frame needs to know. */
    static final class Pose {
        double turn;
        double raise;
        double kicked;
        /** The same for the right one of a pair. */
        double kickedRight;
        double radarUp;
        double radarSpin;
        double open;
        int missiles;
        double loaded = 1;
        ShellKind round = ShellKind.HEAT;
        boolean any;

        void take(VehicleTurret turret, float partialTick) {
            turn = turret.turn(partialTick);
            raise = turret.raise(partialTick);
            double kick = turret.spec().kick();
            kicked = kick * Math.exp(-(turret.sinceShot(1) + partialTick) / (kick * RETURN));
            kickedRight = kick * Math.exp(-(turret.sinceShot(-1) + partialTick) / (kick * RETURN));
            radarUp = turret.mast().up(partialTick);
            radarSpin = turret.mast().spin(partialTick);
            loaded = turret.loaded(partialTick);
            round = turret.gun().chosen();
            any = turret.gun().rounds(round) > 0;
            open = turret.towOpen(partialTick);
            missiles = turret.gun().rounds(ShellKind.MISSILE);
        }
    }

    private final TurretSpec spec;
    private final Paintwork paint;
    private final RenderType burnt;
    private final ObjEntityMesh turret;
    private final ObjEntityMesh mount;
    private final ObjEntityMesh barrel;
    @Nullable
    private final ObjEntityMesh tow;
    @Nullable
    private final ObjEntityMesh towRound;
    /** What shuts the breech of a gun that is loaded by hand, and what goes into it. */
    @Nullable
    private final ObjEntityMesh breech;
    /** The arm of its radar, and the antenna that turns on the end of it. */
    @Nullable
    private final ObjEntityMesh arm;
    @Nullable
    private final ObjEntityMesh antenna;
    private final Map<ShellKind, ObjEntityMesh> rounds = new EnumMap<>(ShellKind.class);
    private final ObjEntityMesh turretWreck;
    private final ObjEntityMesh mountWreck;
    private final ObjEntityMesh barrelWreck;

    TurretGunMeshes(ResourceManager resources, String vehicle, TurretSpec spec, Paintwork paint, RenderType burnt) {
        this.spec = spec;
        this.paint = paint;
        this.burnt = burnt;
        turret = VehicleMeshes.load(resources, vehicle + "_turret");
        mount = VehicleMeshes.load(resources, vehicle + "_mount");
        barrel = VehicleMeshes.load(resources, vehicle + "_barrel");
        tow = spec.tow().isPresent() ? VehicleMeshes.load(resources, vehicle + "_tow") : null;
        towRound = spec.tow().isPresent() ? VehicleMeshes.load(resources, vehicle + "_tow_round") : null;
        arm = spec.radar().isPresent() ? VehicleMeshes.load(resources, vehicle + "_radar_arm") : null;
        antenna = spec.radar().isPresent() ? VehicleMeshes.load(resources, vehicle + "_radar") : null;
        breech = spec.loader().isPresent() ? VehicleMeshes.load(resources, vehicle + "_breech") : null;
        if (spec.loader().isPresent()) {
            for (ShellKind kind : spec.choices()) {
                rounds.put(kind, VehicleMeshes.load(resources, vehicle + "_round_" + kind.name().toLowerCase(Locale.ROOT)));
            }
        }
        turretWreck = VehicleMeshes.load(resources, vehicle + "_turret_wreck");
        mountWreck = VehicleMeshes.load(resources, vehicle + "_mount_wreck");
        barrelWreck = VehicleMeshes.load(resources, vehicle + "_barrel_wreck");
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        submit(poseStack, collector, light, pose, pose.raise, paint.coat(), turret, mount, barrel);
        submitTow(poseStack, collector, light, pose);
        submitLoading(poseStack, collector, light, pose);
        submitRadar(poseStack, collector, light, pose);
    }

    /** Folded, the arm lies back over the engine with the antenna facing up. */
    private void submitRadar(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        SearchRadar at = spec.radar().orElse(null);
        if (at == null || arm == null || antenna == null) {
            return;
        }
        double smooth = pose.radarUp * pose.radarUp * (3 - 2 * pose.radarUp);
        poseStack.pushPose();
        toRing(poseStack, pose);
        poseStack.translate(at.foot().x(), at.foot().y(), at.foot().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) (-SearchRadar.FOLDED * (1 - smooth))));
        arm.submit(poseStack, collector, paint.coat(), light);
        poseStack.translate(0, at.arm(), 0);
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.radarSpin));
        antenna.submit(poseStack, collector, paint.coat(), light);
        poseStack.popPose();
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
        tow.submit(poseStack, collector, paint.coat(), light);
        for (int tube = 0; tube < pose.missiles; tube++) {
            Vec3 middle = at.folded(tube);
            poseStack.pushPose();
            poseStack.translate(middle.x(), middle.y(), middle.z());
            towRound.submit(poseStack, collector, paint.coat(), light);
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static double part(double from, double to, double at) {
        double t = Math.clamp((at - from) / (to - from), 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }

    /** How far the breech has dropped open, from 0 to 1. */
    static double breechOpen(Pose pose) {
        return pose.any ? Math.min(part(0, OPEN, pose.loaded), 1 - part(IN, SHUT, pose.loaded)) : 1;
    }

    /** The breech dropping open, and the next round on its way from the rack, into line, and in. */
    private void submitLoading(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        LoaderSpec at = spec.loader().orElse(null);
        if (at == null || breech == null) {
            return;
        }
        double open = breechOpen(pose);
        poseStack.pushPose();
        poseStack.translate(spec.ring().x(), spec.ring().y(), spec.ring().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        poseStack.pushPose();
        poseStack.translate(spec.trunnion().x(), spec.trunnion().y(), spec.trunnion().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.raise));
        poseStack.translate(at.breech().x(), at.breech().y() - DROP * open, at.breech().z() - pose.kicked);
        breech.submit(poseStack, collector, paint.coat(), light);
        poseStack.popPose();
        ObjEntityMesh round = rounds.get(pose.round);
        if (round != null && pose.any && pose.loaded > OPEN && pose.loaded < IN + 0.02) {
            // It swings round from lying across the rack to lying along the barrel
            double carried = part(OPEN, AT_BREECH, pose.loaded);
            double rammed = part(AT_BREECH, IN, pose.loaded);
            Vec3 along = LauncherSpec.direction(0, pose.raise);
            Vec3 behind = spec.trunnion().add(along.scale(at.breech().z() - BEHIND + rammed * (BEHIND + 0.05)));
            Vec3 now = at.rack().lerp(behind, carried).add(0, 0.12 * Math.sin(Math.PI * carried), 0);
            poseStack.translate(now.x(), now.y(), now.z());
            poseStack.rotate(Axis.YP.rotationDegrees((float) (-24 * Math.sin(Math.PI * carried))));
            poseStack.rotate(Axis.XP.rotationDegrees((float) (-pose.raise * carried)));
            round.submit(poseStack, collector, paint.coat(), light);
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
        if (top == turret) {
            paint.submit(turret, "_turret", poseStack, collector, light);
        } else {
            top.submit(poseStack, collector, type, light);
        }
        poseStack.translate(spec.trunnion().x(), spec.trunnion().y(), spec.trunnion().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) -raise));
        if (tipping == mount) {
            paint.submit(mount, "_mount", poseStack, collector, light);
        } else {
            tipping.submit(poseStack, collector, type, light);
        }
        submitBarrels(poseStack, collector, type, light, tube, pose);
        poseStack.popPose();
    }

    private void submitBarrels(PoseStack poseStack, SubmitNodeCollector collector, RenderType type, int light, ObjEntityMesh tube, Pose pose) {
        for (int side = 1; side >= (spec.isTwin() ? -1 : 1); side -= 2) {
            poseStack.pushPose();
            poseStack.translate(side * spec.apart(), 0, -(side > 0 ? pose.kicked : pose.kickedRight));
            tube.submit(poseStack, collector, type, light);
            poseStack.popPose();
        }
    }

    /** As much as has been built, up to {@code height} above the ground. */
    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, double height) {
        Vec3 at = spec.ring();
        double pivot = at.y() + spec.trunnion().y();
        poseStack.pushPose();
        poseStack.translate(at.x(), at.y(), at.z());
        turret.submitBelow(poseStack, collector, paint.coat(), light, (float) (height - at.y()));
        if (height > pivot) {
            poseStack.translate(spec.trunnion().x(), spec.trunnion().y(), spec.trunnion().z());
            mount.submit(poseStack, collector, paint.coat(), light);
            submitBarrels(poseStack, collector, paint.coat(), light, barrel, new Pose());
        }
        poseStack.popPose();
        if (height > pivot) {
            submitTow(poseStack, collector, light, new Pose());
            submitRadar(poseStack, collector, light, new Pose());
        }
    }

    /** To the middle of the ring that it turns on. */
    void toRing(PoseStack poseStack, Pose pose) {
        poseStack.translate(spec.ring().x(), spec.ring().y(), spec.ring().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
    }

    /** To what the gun tips about, for something that slides back with the barrel. */
    void toBarrel(PoseStack poseStack, Pose pose) {
        toRing(poseStack, pose);
        poseStack.translate(spec.trunnion().x(), spec.trunnion().y(), spec.trunnion().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.raise));
        poseStack.translate(0, 0, -pose.kicked);
    }

    /** Moves something drawn in the vehicle's space to where it belongs on the turret. */
    void swing(PoseStack poseStack, Pose pose) {
        poseStack.translate(spec.ring().x(), spec.ring().y(), spec.ring().z());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        poseStack.translate(-spec.ring().x(), -spec.ring().y(), -spec.ring().z());
    }
}
