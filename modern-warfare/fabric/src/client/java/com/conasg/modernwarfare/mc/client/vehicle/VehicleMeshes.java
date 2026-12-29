package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.CargoSpec;
import com.conasg.modernwarfare.core.vehicle.Cockpit;
import com.conasg.modernwarfare.core.vehicle.RampSpec;
import com.conasg.modernwarfare.core.vehicle.SeatSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.core.vehicle.WheelSpec;
import com.conasg.modernwarfare.core.vehicle.WingSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** The painted parts of a vehicle, for one on the road or one still being built. */
final class VehicleMeshes {

    /**
     * Where the driver's things are, from the model scripts.
     *
     * @param tilt how far the steering wheel leans, in degrees
     * @param lock how far it turns to one side, in radians
     */
    private record Controls(Vec3 steering, float tilt, float lock, Vec3 speedometer, Vec3 fuelGauge) {
    }

    private static final float WHEEL_LOCK = 2.6f;
    private static final Controls TRUCK = new Controls(new Vec3(0.5, 1.46, 0.56), 32.0f, WHEEL_LOCK,
            new Vec3(0.641, 1.35, 0.692), new Vec3(0.354, 1.35, 0.692));
    private static final Controls LARS = new Controls(new Vec3(0.58, 2.14, 3.58), 40.0f, WHEEL_LOCK,
            new Vec3(0.721, 1.97, 3.734), new Vec3(0.434, 1.97, 3.734));
    private static final Controls HIMARS = new Controls(new Vec3(0.66, 2.06, 2.88), 40.0f, WHEEL_LOCK,
            new Vec3(0.801, 1.87, 3.034), new Vec3(0.514, 1.87, 3.034));
    private static final Controls BRADLEY = new Controls(new Vec3(0.72, 1.28, 1.82), 50.0f, 0.6f,
            new Vec3(0.812, 1.39, 1.974), new Vec3(0.524, 1.39, 1.974));
    private static final Controls LEOPARD = new Controls(new Vec3(-0.55, 0.98, 2.44), 50.0f, 0.6f,
            new Vec3(-0.438, 1.071, 2.594), new Vec3(-0.698, 1.071, 2.594));
    private static final Controls GEPARD = new Controls(new Vec3(-0.55, 0.98, 2.24), 50.0f, 0.6f, Vec3.ZERO, Vec3.ZERO);
    /** The stick between the pilot's knees. */
    private static final Controls APACHE = new Controls(new Vec3(0, 1.20, 1.88), 0.0f, 0.22f, Vec3.ZERO, Vec3.ZERO);
    private static final Controls GRIPEN = new Controls(new Vec3(0, 1.52, 4.40), 0.0f, 0.22f, Vec3.ZERO, Vec3.ZERO);
    private static final Controls CHINOOK = new Controls(new Vec3(-0.56, 1.00, 6.30), 0.0f, 0.22f, Vec3.ZERO, Vec3.ZERO);
    private static final Controls A400M = new Controls(new Vec3(1.30, 3.17, 13.62), 0.0f, 0.22f, Vec3.ZERO, Vec3.ZERO);
    private static final Controls RIB = new Controls(new Vec3(0.42, 1.18, 0.98), 32.0f, WHEEL_LOCK, Vec3.ZERO, Vec3.ZERO);
    // The Panzerhaubitze's driver has the Leopard's compartment
    private static final Map<String, Controls> CONTROLS = Map.ofEntries(Map.entry(Vehicles.UTILITY_TRUCK.id(), TRUCK),
            Map.entry(Vehicles.LARS.id(), LARS), Map.entry(Vehicles.HIMARS.id(), HIMARS), Map.entry(Vehicles.BRADLEY.id(), BRADLEY),
            Map.entry(Vehicles.LEOPARD.id(), LEOPARD), Map.entry(Vehicles.PZH.id(), LEOPARD), Map.entry(Vehicles.GEPARD.id(), GEPARD),
            Map.entry(Vehicles.APACHE.id(), APACHE), Map.entry(Vehicles.CHINOOK.id(), CHINOOK), Map.entry(Vehicles.A400M.id(), A400M), Map.entry(Vehicles.GRIPEN.id(), GRIPEN),
            Map.entry(Vehicles.RIB.id(), RIB));
    /** A launcher being built appears when the work has got this far above its turntable. */
    static final double LAUNCHER_TALL = 1.2;
    /** From one end of a dial to the other, with the needle straight up in the middle. */
    private static final float DIAL_SWEEP = 240.0f;

    final RenderType paint;
    final ObjEntityMesh body;
    final ObjEntityMesh wheel;
    private final Controls controls;
    private final ObjEntityMesh steering;
    @Nullable
    private final ObjEntityMesh bench;
    @Nullable
    final LauncherMeshes launcher;
    @Nullable
    final TrackMeshes tracks;
    @Nullable
    private final ObjEntityMesh ramp;
    /** Only for the plain dashboards of vehicles without a {@link Cockpit}. */
    @Nullable
    private final ObjEntityMesh needle;
    @Nullable
    final CockpitMeshes cockpit;
    @Nullable
    final TurretGunMeshes turret;
    @Nullable
    final ArmsMeshes arms;
    @Nullable
    final RotorMeshes rotor;
    @Nullable
    final PlaneMeshes plane;
    @Nullable
    final TurbopropMeshes turboprop;
    @Nullable
    final BoatMeshes boat;
    @Nullable
    final FanMeshes fan;
    @Nullable
    final PropMeshes prop;

    VehicleMeshes(ResourceManager resources, VehicleSpec spec) {
        paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + spec.id() + ".png"));
        body = load(resources, spec.id());
        boolean bare = spec.seats().isEmpty();
        boolean fanned = spec.fan().isPresent();
        wheel = spec.boat().isPresent() || fanned ? ObjEntityMesh.EMPTY : load(resources, spec.id() + "_wheel");
        boat = spec.boat().isPresent() ? new BoatMeshes(resources, spec.id(), paint) : null;
        steering = bare ? ObjEntityMesh.EMPTY : load(resources, spec.id() + "_steering");
        fan = fanned ? new FanMeshes(resources, spec.id(), paint) : null;
        controls = CONTROLS.getOrDefault(spec.id(), TRUCK);
        bench = spec.cargo().isEmpty() && spec.ramp().filter(RampSpec::whole).isEmpty() ? null : load(resources, spec.id() + "_bench");
        launcher = spec.launcher().map(l -> new LauncherMeshes(resources, spec.id(), l, paint)).orElse(null);
        tracks = spec.tracks().map(t -> new TrackMeshes(resources, spec, t, paint)).orElse(null);
        ramp = spec.ramp().isPresent() ? load(resources, spec.id() + "_ramp") : null;
        cockpit = Cockpit.of(spec).map(c -> new CockpitMeshes(resources, spec, c)).orElse(null);
        needle = cockpit == null && !bare ? load(resources, spec.id() + "_needle") : null;
        rotor = spec.rotor().map(r -> new RotorMeshes(resources, spec.id(), r, paint)).orElse(null);
        prop = spec.wing().isPresent() && bare ? new PropMeshes(resources, spec.id(), paint) : null;
        turboprop = spec.wing().filter(w -> !w.isJet()).isPresent() && !bare ? new TurbopropMeshes(resources, spec, paint) : null;
        plane = spec.wing().filter(WingSpec::isJet).isPresent() ? new PlaneMeshes(resources, spec, paint) : null;
        arms = spec.arms().map(a -> new ArmsMeshes(resources, spec.id(), a, paint)).orElse(null);
        turret = spec.turret().map(t -> new TurretGunMeshes(resources, spec.id(), t, paint,
                RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + spec.id() + "_wreck.png")))).orElse(null);
    }

    static ObjEntityMesh load(ResourceManager resources, String name) {
        return ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/" + name + ".obj"));
    }

    /** @param open from 0, shut, to 1 */
    void submitRamp(PoseStack poseStack, SubmitNodeCollector collector, int light, VehicleSpec spec, float open) {
        if (ramp == null) {
            return;
        }
        RampSpec at = spec.ramp().orElseThrow();
        poseStack.pushPose();
        poseStack.translate(at.hinge().x(), at.hinge().y(), at.hinge().z());
        poseStack.rotate(Axis.XP.rotationDegrees((float) -at.opens() * open));
        ramp.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }

    /**
     * @param steer  from -1 to 1
     * @param pushed how far a stick leans forwards, in radians. A wheel does not
     */
    void submitSteering(PoseStack poseStack, SubmitNodeCollector collector, int light, float steer, float pushed) {
        poseStack.pushPose();
        poseStack.translate(controls.steering.x(), controls.steering.y(), controls.steering.z());
        poseStack.rotate(Axis.XP.rotationDegrees(controls.tilt));
        poseStack.rotate(Axis.XP.rotation(pushed));
        poseStack.rotate(Axis.ZP.rotation(-steer * controls.lock));
        steering.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }

    /** The needles on the dashboard. Both run from 0 to 1. */
    void submitDials(PoseStack poseStack, SubmitNodeCollector collector, int light, float speed, float fuel) {
        submitNeedle(poseStack, collector, light, controls.speedometer, speed);
        submitNeedle(poseStack, collector, light, controls.fuelGauge, fuel);
    }

    private void submitNeedle(PoseStack poseStack, SubmitNodeCollector collector, int light, Vec3 dial, float reading) {
        if (needle == null) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(dial.x(), dial.y(), dial.z());
        poseStack.rotate(Axis.ZP.rotationDegrees((Math.clamp(reading, 0.0f, 1.0f) - 0.5f) * DIAL_SWEEP));
        needle.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }

    /** The bench that folds away when there is a chest at this place. */
    void submitBench(PoseStack poseStack, SubmitNodeCollector collector, int light, VehicleSpec spec, CargoSpec place) {
        submitBench(poseStack, collector, light, spec.seats().get(place.seat()), false);
    }

    private static final float WALL = 1.76f;

    /** All the benches of a hold that does not take chests. */
    void submitBenches(PoseStack poseStack, SubmitNodeCollector collector, int light, VehicleSpec spec, boolean[] folded) {
        if (spec.cargo().isEmpty() && bench != null) {
            for (int i = 0; i < spec.seats().size(); i++) {
                if (spec.ramp().orElseThrow().leadsTo(spec.seats().get(i))) {
                    submitBench(poseStack, collector, light, spec.seats().get(i), folded[i]);
                }
            }
        }
    }

    private void submitBench(PoseStack poseStack, SubmitNodeCollector collector, int light, SeatSpec seat, boolean folded) {
        if (bench == null) {
            return;
        }
        Vec3 hips = seat.hips();
        poseStack.pushPose();
        poseStack.translate(0, 0, hips.z());
        if (hips.x() < 0) {
            poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
        }
        if (folded) {
            // Up against the wall
            poseStack.translate(WALL, 0, 0);
            poseStack.scale(0.2f, 1, 1);
            poseStack.translate(-WALL, 0, 0);
        }
        bench.submit(poseStack, collector, paint, light);
        poseStack.popPose();
    }

    /** All the wheels are one model, made for the first. A smaller one is drawn smaller. */
    static void fit(PoseStack poseStack, VehicleSpec spec, WheelSpec wheel) {
        float size = (float) (wheel.radius() / spec.wheels().getFirst().radius());
        poseStack.scale(size, size, size);
    }

    /** How far the road wheels are pressed in when their tracks stand on level ground. */
    private static float[] onTheGround(VehicleSpec spec) {
        float[] pressed = new float[spec.wheels().size()];
        for (int i = 0; i < pressed.length; i++) {
            pressed[i] = (float) (spec.wheels().get(i).radius() - spec.wheels().get(i).hub().y());
        }
        return pressed;
    }

    /** As much of it as has been built, from the ground up to {@code height}. */
    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, VehicleSpec spec, double height) {
        body.submitBelow(poseStack, collector, paint, light, (float) height);
        if (cockpit != null) {
            cockpit.submitUnfinished(poseStack, collector, light, (float) height);
        }
        if (boat != null && height > BoatMeshes.MOTORS_TALL) {
            boat.submit(poseStack, collector, light, 0);
        }
        if (fan != null && height > FanMeshes.TALL) {
            fan.submit(poseStack, collector, light, 0, 0, true);
        }
        if (prop != null) {
            prop.submitUnfinished(poseStack, collector, light, (float) height);
        }
        if (turboprop != null) {
            turboprop.submitUnfinished(poseStack, collector, light, spec.parts().size(), (float) height);
        }
        if (plane != null) {
            plane.submitUnfinished(poseStack, collector, light, (float) height);
        }
        for (WheelSpec w : spec.wheels()) {
            if (height > w.hub().y() + w.radius()) {
                poseStack.pushPose();
                poseStack.translate(w.hub().x(), w.radius(), w.hub().z());
                fit(poseStack, spec, w);
                if (w.hub().x() < 0) {
                    poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
                }
                wheel.submit(poseStack, collector, paint, light);
                poseStack.popPose();
            }
        }
        if (tracks != null && height > 1.3) {
            tracks.submit(poseStack, collector, light, 1, 0, onTheGround(spec), false);
            tracks.submit(poseStack, collector, light, -1, 0, onTheGround(spec), false);
        }
        if (height > 1.95) {
            submitRamp(poseStack, collector, light, spec, 0);
        }
        if (height > controls.steering.y() + 0.2) {
            submitSteering(poseStack, collector, light, 0, 0);
            if (rotor != null) {
                rotor.submit(poseStack, collector, light, 0, 0, true, true);
            }
            submitDials(poseStack, collector, light, 0, 0);
        }
        if (arms != null && !spec.arms().orElseThrow().doors().isEmpty() && height > spec.arms().orElseThrow().doors().getFirst().gun().pivot().y() + 0.2) {
            arms.submit(poseStack, collector, light, new ArmsMeshes.Pose());
        }
        if (arms != null && spec.arms().orElseThrow().pods().filter(p -> height > p.pivots().getFirst().y() + 0.5).isPresent()) {
            arms.submit(poseStack, collector, light, new ArmsMeshes.Pose());
        }
        if (turret != null) {
            turret.submitUnfinished(poseStack, collector, light, height);
        }
        if (launcher != null && height > spec.launcher().orElseThrow().turntable().y() + LAUNCHER_TALL) {
            launcher.submitStowed(poseStack, collector, light);
        }
        for (CargoSpec place : spec.cargo()) {
            if (height > place.box().minY() + 0.6) {
                submitBench(poseStack, collector, light, spec, place);
            }
        }
    }
}
