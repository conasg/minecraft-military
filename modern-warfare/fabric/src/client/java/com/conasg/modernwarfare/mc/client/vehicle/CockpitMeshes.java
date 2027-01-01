package com.conasg.modernwarfare.mc.client.vehicle;

import java.util.Optional;
import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Cockpit;
import com.conasg.modernwarfare.core.vehicle.FlakControl;
import com.conasg.modernwarfare.core.vehicle.Instruments;
import com.conasg.modernwarfare.core.vehicle.MapView;
import com.conasg.modernwarfare.core.vehicle.PanelSpec;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Job;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Shape;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.PodKind;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.SightControl;
import com.conasg.modernwarfare.core.vehicle.Turret;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WindowSpec;
import com.conasg.modernwarfare.core.vehicle.WingSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.vehicle.AirSensors;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleLauncher;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import com.conasg.modernengineering.mc.client.display.IrisRenderGuard;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The inside of a vehicle that has a {@link Cockpit}: its walls and fittings, and on its panels the needles, lamps,
 * switches and screens that show what the vehicle is really doing. Made by {@code blender/cockpit_kit.py}.
 */
final class CockpitMeshes {

    /** From farther away than this, squared, nobody can tell what is inside. */
    static final double SEEN_FROM = 24 * 24;
    /** Through big windows the walls and seats show from farther off. */
    static final double LINING_SEEN_FROM = 96 * 96;
    /** The side of the smallest face that is a piece of wall rather than something fixed to it. */
    private static final float WALL = 0.12f;
    private static final float CRANK_TURNS = 3 * 360.0f;
    /** The last number on the speedometer, in blocks per second. */
    private static final double FASTEST = 80 / 3.6;
    private static final float DIAL_SWEEP = 240.0f;
    private static final float FLICKED = 25.0f;
    private static final double PRESSED = 0.006;
    /** From one line on a screen to the next. */
    private static final double LINE = 0.0205;
    /** How large a row of tubes is on the screen. */
    private static final double TUBES = 0.073;
    /** A launcher this near to where it should point, in degrees, is there. */
    private static final double CLOSE = 0.5;

    private static final String READY = "READY";

    private static final int GREEN = 0xFF66F07A;
    private static final int FAINT = 0xFF2E7A3C;
    private static final int AMBER = 0xFFFFB43C;
    private static final int RED = 0xFFFF4A34;
    private static final int BLUE = 0xFF6FB4FF;
    private static final int SHADE = 0xFF101410;
    private static final int WHITE = 0xFFE8F4E8;

    /**
     * The rocket launcher on its back.
     *
     * @param turn     how far it points to the left of the nose, in degrees
     * @param left     how far it still has to turn to the left to be on target, if there is one
     * @param up       and how far up
     * @param range    how far off the target is, or -1
     * @param mouths   where the mouth of each tube is
     * @param full     what is in the rocket in each of them, if there is one
     * @param chosen   which of those go when it fires
     * @param health   how whole the launcher is
     */
    private record Rack(double turn, double raise, double left, double up, int range, @Nullable PodKind pod, List<Vec3> mouths,
                        List<Optional<Filling>> full, Filling chosen, int rockets, int tubes, Snag snag, double health) {

        static Rack of(VehicleLauncher launcher, List<Integer> aim, double health, float partialTick) {
            RocketLauncher rack = launcher.rack();
            boolean aimed = aim.size() > 3;
            List<Vec3> mouths = rack.pod() != null ? rack.pod().tubes() : rack.crane() == null ? rack.spec().tubes() : List.of();
            List<Optional<Filling>> full = java.util.stream.IntStream.range(0, mouths.size()).mapToObj(i -> rack.isLoaded(i) ? Optional.of(rack.filling(i)) : Optional.<Filling>empty()).toList();
            double raise = launcher.raise(partialTick);
            return new Rack(launcher.turn(partialTick), raise, aimed ? rack.turnLeftTo(aim.get(1) / 100.0 - 180) : 0,
                    aimed ? (aim.get(2) - 9000) / 100.0 - raise : 0, aimed ? aim.get(3) : -1, rack.pod(), mouths, full, rack.chosen(),
                    rack.crane() != null ? rack.rockets() : rack.rockets(rack.chosen()), rack.tubes(), Snag.values()[aim.isEmpty() ? 0 : aim.getFirst()], health);
        }

        boolean hasTarget() {
            return range >= 0;
        }
    }

    /**
     * A howitzer's plan.
     *
     * @param left  how far the gun still has to turn to the left to be on target
     * @param up    and how far up
     * @param range how far off the target is, or -1 if there is none
     */
    private record Mission(Snag snag, double left, double up, int range) {

        static Mission of(List<Integer> aim, double turn, double raise) {
            boolean aimed = aim.size() > 3;
            return new Mission(Snag.values()[aim.isEmpty() ? 0 : aim.getFirst()], aimed ? Turret.wrap(aim.get(1) / 100.0 - 180 - turn) : 0,
                    aimed ? (aim.get(2) - 9000) / 100.0 - raise : 0, aimed ? aim.get(3) : -1);
        }

        boolean hasTarget() {
            return range >= 0;
        }
    }

    /** What one frame needs to know. */
    static final class Pose {
        /** Whether the walls are drawn, and whether what is on them is too. */
        boolean lined;
        /** Seen from outside through gaps too narrow for anything but the walls. */
        boolean closed;
        /** How far the turret or turntable has turned to the left, in degrees. */
        double swung;
        boolean shown;
        Instruments tells = new Instruments(0, 1, 0, 1, false, 0, 1, true, 0, false, 0, false, true);
        int vehicle;
        double lift;
        double rotor;
        /** Of a plane: how hard it pulls, and where its wheels are. */
        double load;
        double gear;
        double nose;
        double bank;
        double height;
        double climb;
        double x;
        double z;
        double heading;
        double throttle;
        double braking;
        double turning;
        double raising;
        boolean rotary;
        boolean[] windowOpen = new boolean[0];
        float[] cranked = new float[0];
        boolean armed;
        boolean floats;
        double hull;
        double turret;
        int crew;
        int seats;
        double raise;
        double loaded;
        @Nullable
        private String missile;
        double range;
        boolean aiming;
        ShellKind kind = ShellKind.HEAT;
        List<ShellKind> choices = List.of();
        @Nullable
        private Rack rack;
        @Nullable
        private Mission mission;
        /** How far the radar on the turret sees, and how far round it has turned. */
        double radarRange;
        double sweep;
        FlakControl.Mode flakMode = FlakControl.Mode.MANUAL;
        long flakTarget = FlakControl.NO_TARGET;
        FlakControl.Status flakStatus = FlakControl.Status.OFF;
        final Map<ShellKind, Integer> rounds = new EnumMap<>(ShellKind.class);

        void take(VehicleEntity vehicle, VehicleState now, float partialTick) {
            VehicleSpec spec = vehicle.spec();
            VehicleTurret gun = vehicle.turret();
            var engine = VehicleSound.engine(vehicle);
            this.vehicle = vehicle.getId();
            lift = now.throttle();
            rotary = spec.rotor().isPresent();
            rotor = vehicle.rotorSpeed();
            load = vehicle.load();
            gear = vehicle.gear(partialTick);
            nose = Math.toDegrees(Math.asin(Math.clamp(now.forward().y(), -1, 1)));
            bank = FlightHud.bank(now);
            height = FlightHud.height(vehicle);
            climb = now.velocity().y();
            x = now.position().x();
            z = now.position().z();
            heading = Math.atan2(now.forward().x(), now.forward().z());
            boolean slowing = now.throttle() * now.forwardSpeed() < -0.5;
            throttle = slowing || !vehicle.isRunning() ? 0 : Math.abs(now.throttle());
            braking = slowing ? 1 : 0;
            hull = vehicle.damage().health();
            turret = whole(vehicle, PartSpec.Kind.TURRET);
            seats = spec.seats().size();
            crew = vehicle.getPassengers().size();
            windowOpen = new boolean[seats];
            cranked = new float[seats];
            armed = gun != null;
            floats = vehicle.spec().boat().isPresent();
            for (int i = 0; i < spec.fittings().windows().size(); i++) {
                WindowSpec window = spec.fittings().windows().get(i);
                windowOpen[window.seats().getFirst()] |= vehicle.isWindowOpen(i);
                cranked[window.seats().getFirst()] = (float) vehicle.window(i, partialTick);
            }
            VehicleLauncher launcher = vehicle.launcher();
            rack = launcher == null ? null : Rack.of(launcher, vehicle.aim(), whole(vehicle, PartSpec.Kind.LAUNCHER), partialTick);
            rounds.clear();
            if (gun != null) {
                raise = gun.raise(partialTick);
                radarRange = gun.spec().radar().map(r -> r.sees().range()).orElse(0.0);
                sweep = gun.mast().spin(partialTick);
                FlakControl flak = gun.flak();
                flakMode = flak != null ? flak.mode() : FlakControl.Mode.MANUAL;
                flakTarget = flak != null ? flak.targetId() : FlakControl.NO_TARGET;
                flakStatus = flak != null ? flak.status() : FlakControl.Status.OFF;
                mission = gun.spec().artillery().isPresent() ? Mission.of(vehicle.aim(), gun.turn(partialTick), raise) : null;
                turning = (gun.turn(1) - gun.turn(0)) * 20 / gun.spec().turning();
                raising = (gun.raise(1) - gun.raise(0)) * 20 / gun.spec().raising();
                loaded = gun.loaded(partialTick);
                kind = gun.gun().chosen();
                choices = gun.spec().choices();
                range = gun.range();
                missile = kind == ShellKind.MISSILE ? missile(gun) : null;
                aiming = gun.hands() != SightControl.Hands.NOBODY;
                for (ShellKind each : ShellKind.values()) {
                    if (gun.spec().room(each) > 0) {
                        rounds.put(each, gun.gun().rounds(each));
                    }
                }
            }
            tells = new Instruments(vehicle.spec().wing().isPresent() ? now.velocity().length() : vehicle.spec().rotor().isPresent() ? now.velocity().horizontalLength() : now.forwardSpeed(), FASTEST, engine.revs(), engine.gear(), vehicle.isRunning(), vehicle.fuel().share(),
                    whole(vehicle, PartSpec.Kind.ENGINE), vehicle.damage().flatWheels() == 0 && !vehicle.damage().isTubeLost(true) && !vehicle.damage().isTubeLost(false), gun != null ? gun.turn(partialTick) : rack != null ? rack.turn : 0,
                    gun != null ? isReady() : rack != null && rack.snag == Snag.NONE, vehicle.smokeGrenades(), vehicle.isLit(), isParked(vehicle), vehicle.gear(partialTick) >= 1, vehicle.isRampDown());
        }

        /** What the missile launcher beside the gun is doing. */
        private static String missile(VehicleTurret gun) {
            return switch (gun.towSnag()) {
                case NONE -> READY;
                case EMPTY -> "EMPTY";
                case FLYING -> "GUIDING";
                case MOVING -> "STOP TO FIRE";
                case SWINGING -> gun.towOpen(1) > 0 ? "MOVING" : "FOLDED";
            };
        }

        private boolean isReady() {
            return missile == null ? loaded >= 1 : missile.equals(READY);
        }

        private static double whole(VehicleEntity vehicle, PartSpec.Kind kind) {
            List<PartSpec> parts = vehicle.spec().parts();
            for (int i = 0; i < parts.size(); i++) {
                if (parts.get(i).kind() == kind) {
                    return vehicle.damage().isBroken(i) ? 0 : vehicle.damage().part(i);
                }
            }
            return 1;
        }

        /** The brake is on while nobody drives, or while whoever plays here is the driver and pulls it. */
        private static boolean isParked(VehicleEntity vehicle) {
            Entity driving = vehicle.driverSeat();
            Minecraft mc = Minecraft.getInstance();
            return driving == null || (driving == mc.player && mc.gui.screen() == null && VehicleKeys.HANDBRAKE.isDown());
        }

        private boolean hasPower() {
            return turret > 0;
        }
    }

    private final Cockpit cockpit;
    private final RenderType lining;
    private final RenderType fittings;
    private final ObjEntityMesh below;
    /** What the turret or turntable turns about. */
    @Nullable
    private final Vec3 swivel;
    private final boolean gunnerOutside;
    @Nullable
    private final ObjEntityMesh above;
    private final Map<String, ObjEntityMesh> moving;

    CockpitMeshes(ResourceManager resources, VehicleSpec spec, Cockpit cockpit) {
        this.cockpit = cockpit;
        lining = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + spec.id() + "_inside.png"));
        fittings = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/cockpit.png"));
        below = VehicleMeshes.load(resources, spec.id() + "_inside");
        swivel = spec.swivel().orElse(null);
        gunnerOutside = spec.turret().isEmpty();
        above = swivel != null ? VehicleMeshes.load(resources, spec.id() + "_turret_inside") : null;
        moving = new java.util.HashMap<>();
        for (String name : List.of("toggle", "knob", "button_smoke", "button_stow", "needle", "gear", "pedal", "grips", "breech", "button_horn", "button_lay", "button_crane", "button_fire", "button_jacks", "crank", "parking", "collective")) {
            moving.put(name, VehicleMeshes.load(resources, "cockpit_" + name));
        }
    }

    /**
     * Whether the camera is outside a vehicle that has nothing but armoured slits to look in through.
     *
     * @param ramp how far down its ramp is, from 0 to 1
     */
    static boolean isClosed(VehicleSpec spec, VehicleState now, float ramp) {
        List<WindowSpec> windows = spec.fittings().windows();
        return ramp <= 0 && !windows.isEmpty() && windows.stream().allMatch(WindowSpec::shutter)
                && !spec.outline().contains(now.toLocal(Conv.core(Minecraft.getInstance().gameRenderer.mainCamera().position())));
    }

    /** Only the walls, up to {@code height}, for a vehicle that is being built. */
    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, float height) {
        below.submitBelow(poseStack, collector, lining, light, height);
        // A turntable comes all at once
        if (above != null && swivel != null && (!gunnerOutside || height > swivel.y() + VehicleMeshes.LAUNCHER_TALL)) {
            poseStack.pushPose();
            poseStack.translate(swivel.x(), swivel.y(), swivel.z());
            above.submitBelow(poseStack, collector, lining, light, (float) (height - swivel.y()));
            poseStack.popPose();
        }
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, @Nullable TurretGunMeshes turret,
                TurretGunMeshes.Pose gun) {
        if (!pose.lined) {
            return;
        }
        // Nor does a shadow show more than that
        boolean shadow = IrisRenderGuard.isShadowPass();
        float least = pose.closed || shadow ? WALL : 0;
        below.submitLarge(poseStack, collector, lining, light, least);
        if (above != null && swivel != null) {
            poseStack.pushPose();
            poseStack.translate(swivel.x(), swivel.y(), swivel.z());
            poseStack.rotate(Axis.YP.rotationDegrees((float) pose.swung));
            above.submitLarge(poseStack, collector, lining, light, least);
            poseStack.popPose();
        }
        if (!pose.shown || shadow) {
            return;
        }
        for (PanelSpec panel : cockpit.panels()) {
            poseStack.pushPose();
            if (panel.onTurret()) {
                swing(poseStack, pose);
            }
            poseStack.translate(panel.at().x(), panel.at().y(), panel.at().z());
            poseStack.rotate(Axis.YP.rotationDegrees((float) (180 + panel.yaw())));
            poseStack.rotate(Axis.XP.rotationDegrees((float) -panel.tilt()));
            submitPanel(poseStack, collector, light, pose, panel);
            poseStack.popPose();
        }
        for (Cockpit.Lever lever : cockpit.levers()) {
            poseStack.pushPose();
            if (lever.mount() == Cockpit.Mount.TURRET) {
                swing(poseStack, pose);
            } else if (turret != null && lever.mount() == Cockpit.Mount.GUN) {
                turret.toBarrel(poseStack, gun);
            }
            poseStack.translate(lever.at().x(), lever.at().y(), lever.at().z());
            submitLever(poseStack, collector, light, pose, lever.what(), turret == null ? 0 : TurretGunMeshes.breechOpen(gun));
            poseStack.popPose();
        }
    }

    /** Moves something drawn in the vehicle's space to where it belongs on what turns. */
    private void swing(PoseStack poseStack, Pose pose) {
        if (swivel != null) {
            poseStack.translate(swivel.x(), swivel.y(), swivel.z());
            poseStack.rotate(Axis.YP.rotationDegrees((float) pose.swung));
            poseStack.translate(-swivel.x(), -swivel.y(), -swivel.z());
        }
    }

    private void submitLever(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, Cockpit.Moves what, double breech) {
        String mesh = switch (what) {
            case GEAR -> {
                String gear = pose.tells.gearName();
                poseStack.rotate(Axis.XP.rotationDegrees(gear.equals("N") ? 0 : gear.equals("R") ? -16 : 16));
                yield "gear";
            }
            case THROTTLE -> {
                poseStack.rotate(Axis.XP.rotationDegrees((float) (-20 * pose.throttle)));
                yield "pedal";
            }
            case BRAKE -> {
                poseStack.rotate(Axis.XP.rotationDegrees((float) (-20 * pose.braking)));
                yield "pedal";
            }
            case GRIPS -> {
                poseStack.rotate(Axis.YP.rotationDegrees((float) (24 * Math.clamp(pose.turning, -1.0, 1.0))));
                poseStack.rotate(Axis.XP.rotationDegrees((float) (-20 * Math.clamp(pose.raising, -1.0, 1.0))));
                yield "grips";
            }
            case BREECH -> {
                poseStack.rotate(Axis.XP.rotationDegrees((float) (-60 * breech)));
                yield "breech";
            }
            case PARKING -> {
                poseStack.rotate(Axis.XP.rotationDegrees(pose.tells.parked() ? -38 : 0));
                yield "parking";
            }
            case COLLECTIVE -> {
                poseStack.rotate(Axis.XP.rotationDegrees((float) (-32 * pose.lift)));
                yield "collective";
            }
            case THRUST -> {
                poseStack.rotate(Axis.XP.rotationDegrees((float) (-24 + 52 * Math.max(0, pose.lift))));
                yield "gear";
            }
        };
        moving.get(mesh).submit(poseStack, collector, fittings, light);
    }

    private void submitPanel(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, PanelSpec panel) {
        for (PanelSpec.Dial dial : panel.dials()) {
            poseStack.pushPose();
            poseStack.translate(dial.x(), dial.y(), 0);
            poseStack.rotate(Axis.ZP.rotationDegrees((float) (0.5 - pose.tells.read(dial.reading())) * DIAL_SWEEP));
            float size = (float) dial.radius();
            poseStack.scale(size, size, size);
            moving.get("needle").submit(poseStack, collector, fittings, light);
            poseStack.popPose();
        }
        for (PanelSpec.Switch each : panel.switches()) {
            poseStack.pushPose();
            poseStack.translate(each.x(), each.y(), 0);
            submitSwitch(poseStack, collector, light, pose, panel, each);
            poseStack.popPose();
        }
        PanelCanvas canvas = new PanelCanvas();
        for (PanelSpec.Light lamp : panel.lights()) {
            if (pose.tells.isLit(lamp.tells())) {
                int colour = switch (lamp.tells()) {
                    case HEADLIGHTS -> BLUE;
                    case ENGINE, TRACKS, BRAKES -> RED;
                    case FUEL, TURRET, RAMP -> AMBER;
                    case LOADED, SMOKE, WHEELS -> GREEN;
                };
                canvas.rect(lamp.x() - 0.0065, lamp.y() - 0.0065, 0.013, 0.013, colour);
            }
        }
        for (PanelSpec.Screen screen : panel.screens()) {
            switch (screen.view()) {
                case DRIVER -> drawDriver(canvas, screen, pose);
                case GUNNER -> drawGunner(canvas, screen, pose);
                case COMMANDER -> drawCommander(canvas, screen, pose);
                case RADAR -> drawRadar(canvas, screen, pose);
                case LOADER -> drawLoader(canvas, screen, pose);
                case MAP -> drawMap(canvas, screen, pose);
                case FLIGHT -> drawFlight(canvas, screen, pose);
                case JET -> {
                    AirSensors.Picture picture = SensorHud.of(pose.vehicle);
                    if (picture != null && picture.on()) {
                        drawScope(canvas, screen, pose, picture);
                    } else {
                        drawJet(canvas, screen, pose);
                    }
                }
                case LAUNCHER -> drawLauncher(canvas, screen, pose);
                case HOWITZER -> drawHowitzer(canvas, screen, pose);
                case GEARS -> canvas.text(pose.tells.gearName(), screen.x(), screen.y(), screen.height() * 0.6, screen.width() * 0.8, 0, GREEN);
            }
        }
        canvas.submit(poseStack, collector);
    }

    private void submitSwitch(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, PanelSpec panel, PanelSpec.Switch each) {
        String mesh = each.shape().name().toLowerCase(Locale.ROOT);
        if (each.shape() == Shape.TOGGLE) {
            boolean on = each.job() == Job.HEADLIGHTS ? pose.tells.headlights() : each.job() == Job.GEAR ? pose.gear > 0.5 : each.job() == Job.RADAR ? SensorHud.isOn(pose.vehicle) : each.job() == Job.RAMP ? pose.tells.ramp() : pose.windowOpen[panel.seats().getFirst()];
            poseStack.rotate(Axis.XP.rotationDegrees(on ? -FLICKED : FLICKED));
        } else if (each.shape() == Shape.KNOB) {
            if (each.job() == Job.FLAK_MODE) {
                poseStack.rotate(Axis.ZP.rotationDegrees(45.0f - 45.0f * pose.flakMode.ordinal()));
            } else {
                int all = pose.choices.size();
                poseStack.rotate(Axis.ZP.rotationDegrees(all < 2 ? 0 : 45.0f - 90.0f * pose.choices.indexOf(pose.kind) / (all - 1)));
            }
        } else if (each.shape() == Shape.CRANK) {
            poseStack.rotate(Axis.ZP.rotationDegrees(pose.cranked[panel.seats().getFirst()] * CRANK_TURNS));
        } else {
            mesh += "_" + each.job().name().toLowerCase(Locale.ROOT);
            if (CockpitHands.isPressing(pose.vehicle, each)) {
                poseStack.translate(0, 0, -PRESSED);
            }
        }
        moving.get(mesh).submit(poseStack, collector, fittings, light);
    }

    // --- What the screens show -----------------------------------------------------------------

    private static int percent(double share) {
        return (int) Math.ceil(share * 100);
    }

    private static int health(double share) {
        return share <= 0 ? RED : share < 0.5 ? AMBER : GREEN;
    }

    private static String name(ShellKind kind) {
        return switch (kind) {
            case ARMOUR_PIERCING, FLAK_PIERCING -> "AP";
            case EXPLOSIVE, HOWITZER, FLAK -> "HE";
            case THERMITE -> "INC";
            case MINES -> "MINE";
            case SMOKE -> "SMK";
            case ILLUMINATION -> "ILL";
            case BULLET -> "MG";
            case MISSILE -> "TOW";
            default -> kind.name();
        };
    }

    /** The hull from above with its nose up, and which way the gun points. */
    private static void drawTurret(PanelCanvas c, double x, double y, double size, double turn) {
        c.frame(x - size * 0.42, y - size * 0.85, size * 0.84, size * 1.7, 0.002, FAINT);
        c.line(x - size * 0.42, y + size * 0.85, x, y + size, 0.002, FAINT);
        c.line(x + size * 0.42, y + size * 0.85, x, y + size, 0.002, FAINT);
        double way = Math.toRadians(turn);
        c.line(x, y, x - Math.sin(way) * size, y + Math.cos(way) * size, 0.005, GREEN);
        double side = size * 0.24;
        for (int i = 0; i < 4; i++) {
            double a = way + Math.PI / 4 + i * Math.PI / 2;
            double b = a + Math.PI / 2;
            c.line(x - Math.sin(a) * side, y + Math.cos(a) * side, x - Math.sin(b) * side, y + Math.cos(b) * side, 0.003, GREEN);
        }
    }

    private static void drawDriver(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        double w = s.width();
        double top = s.y() + s.height() / 2;
        c.text(pose.tells.gearName(), s.x() - w * 0.25, top - 0.036, 0.036, w * 0.4, 0, WHITE);
        c.text(String.valueOf(Math.round(Math.abs(pose.tells.speed()) * 3.6)), s.x() + w * 0.22, top - 0.030, 0.026, w * 0.4, 0, GREEN);
        c.text("KM/H", s.x() + w * 0.22, top - 0.054, 0.009, w * 0.4, 0, FAINT);
        c.rect(s.x() - w * 0.46, top - 0.066, w * 0.92, 0.0015, FAINT);
        drawTurret(c, s.x(), s.y() - 0.026, 0.046, pose.tells.turn());
        int off = (int) Math.round(Math.abs(pose.tells.turn()));
        c.text(off < 3 ? "GUN AHEAD" : "GUN " + off + (pose.tells.turn() > 0 ? " LEFT" : " RIGHT"), s.x(), s.y() - s.height() / 2 + 0.010, 0.010, w * 0.9, 0,
                off < 3 ? FAINT : AMBER);
    }

    private static void drawGunner(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        double left = s.x() - s.width() / 2 + 0.010;
        double right = s.x() + s.width() / 2 - 0.010;
        double top = s.y() + s.height() / 2;
        if (!pose.hasPower()) {
            c.text("TURRET BROKEN", s.x(), s.y(), 0.018, s.width() * 0.9, 0, RED);
            return;
        }
        drawTurret(c, left + 0.058, s.y() + 0.018, 0.058, pose.tells.turn());
        c.text((pose.raise < -0.5 ? "DOWN " : "UP ") + Math.round(Math.abs(pose.raise)), left + 0.058, s.y() - s.height() / 2 + 0.014, 0.011, 0.11, 0, GREEN);
        double column = left + 0.130;
        double y = top - 0.018;
        for (Map.Entry<ShellKind, Integer> each : pose.rounds.entrySet()) {
            boolean chosen = each.getKey() == pose.kind;
            int colour = each.getValue() == 0 ? RED : chosen ? WHITE : FAINT;
            if (chosen) {
                c.rect(column, y - 0.006, 0.004, 0.012, WHITE);
            }
            c.text(name(each.getKey()), column + 0.010, y, 0.012, 0.09, -1, colour);
            c.text(String.valueOf(each.getValue()), right, y, 0.012, 0.05, 1, colour);
            y -= 0.022;
        }
        double low = s.y() - s.height() / 2;
        c.text(pose.aiming ? String.format("RANGE %03d", Math.round(pose.range)) : "RANGE ---", column, low + 0.048, 0.013, right - column, -1, GREEN);
        drawLoading(c, column, low + 0.012, right - column, pose);
    }

    private static void drawLoading(PanelCanvas c, double x, double y, double width, Pose pose) {
        if (pose.rounds.getOrDefault(pose.kind, 0) == 0) {
            c.text("EMPTY", x, y + 0.008, 0.014, width, -1, RED);
        } else if (pose.missile != null) {
            c.text(pose.missile, x, y + 0.008, 0.014, width, -1, pose.isReady() ? GREEN : AMBER);
        } else if (pose.loaded >= 1) {
            c.text("LOADED", x, y + 0.008, 0.014, width, -1, GREEN);
        } else {
            c.bar(x, y, width, 0.016, pose.loaded, AMBER);
        }
    }

    private static void drawCommander(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        if (!pose.hasPower()) {
            c.text("NO SIGNAL", s.x(), s.y(), 0.018, s.width() * 0.9, 0, RED);
            return;
        }
        drawMap(c, s, pose);
    }

    /** For a pilot: the horizon as it lies outside, speed on its left and height on its right, and how the rotor turns. */
    private static void drawFlight(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        double w = s.width();
        double h = s.height();
        double y = s.y() + h * 0.08;
        double reach = h * 0.27;
        double roll = Math.toRadians(pose.bank);
        for (int up = -20; up <= 20; up += 10) {
            double off = (up - pose.nose) / 30 * reach * 1.6;
            if (Math.abs(off) < reach) {
                double half = up == 0 ? w * 0.20 : w * 0.07;
                double x = s.x() - Math.sin(roll) * off;
                double at = y + Math.cos(roll) * off;
                c.line(x - Math.cos(roll) * half, at - Math.sin(roll) * half, x + Math.cos(roll) * half, at + Math.sin(roll) * half, up == 0 ? 0.004 : 0.002, up == 0 ? BLUE : FAINT);
            }
        }
        c.rect(s.x() - w * 0.07, y - 0.0015, w * 0.05, 0.003, WHITE);
        c.rect(s.x() + w * 0.02, y - 0.0015, w * 0.05, 0.003, WHITE);
        c.text(String.valueOf(Math.round(Math.abs(pose.tells.speed()) * 3.6)), s.x() - w * 0.46, y, h * 0.09, w * 0.2, -1, WHITE);
        c.text("KM/H", s.x() - w * 0.46, y - h * 0.11, h * 0.05, w * 0.2, -1, FAINT);
        c.text(String.valueOf(Math.round(pose.height)), s.x() + w * 0.46, y, h * 0.09, w * 0.2, 1, pose.height < 10 ? AMBER : WHITE);
        c.text((pose.climb < -0.5 ? "DOWN " : "UP ") + Math.round(Math.abs(pose.climb)), s.x() + w * 0.46, y - h * 0.11, h * 0.05, w * 0.2, 1, FAINT);
        c.text(String.format("%03d", Math.floorMod(Math.round(Math.toDegrees(-pose.heading) + 180), 360L)), s.x(), s.y() + h * 0.42, h * 0.075, w * 0.3, 0, GREEN);
        if (!pose.rotary) {
            return;
        }
        double low = s.y() - h * 0.43;
        c.text("ROTOR", s.x() - w * 0.46, low + h * 0.035, h * 0.05, w * 0.16, -1, FAINT);
        c.bar(s.x() - w * 0.28, low, w * 0.24, h * 0.07, pose.rotor, pose.rotor < 0.8 ? AMBER : GREEN);
        c.text("LIFT", s.x() + w * 0.04, low + h * 0.035, h * 0.05, w * 0.14, -1, FAINT);
        c.bar(s.x() + w * 0.20, low, w * 0.26, h * 0.07, pose.lift, GREEN);
    }

    /** For a jet's pilot: the throttle with its afterburner, the engine, the fuel, how hard it pulls, and the wheels. */
    private static void drawJet(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        double w = s.width();
        double h = s.height();
        double left = s.x() - w * 0.44;
        double right = s.x() + w * 0.44;
        double top = s.y() + h * 0.40;
        double lever = Math.max(0, pose.lift);
        boolean burning = lever > WingSpec.DRY + 0.01;
        c.text("THRUST", left, top, h * 0.06, w * 0.3, -1, FAINT);
        c.text(pose.lift < 0 ? "BRAKES" : burning ? "BURNER" : percent(lever / WingSpec.DRY) + "%", right, top, h * 0.07, w * 0.5, 1, pose.lift < 0 || burning ? AMBER : WHITE);
        c.bar(left, top - h * 0.16, w * 0.88, h * 0.08, lever, burning ? AMBER : GREEN);
        c.over();
        c.rect(left + w * 0.88 * WingSpec.DRY, top - h * 0.17, 0.002, h * 0.10, WHITE);
        double y = top - h * 0.27;
        for (Object[] each : new Object[][] {{"ENGINE", pose.rotor, pose.rotor < 0.2 ? RED : GREEN}, {"FUEL", pose.tells.fuel(), health(pose.tells.fuel() * 2)}}) {
            c.text((String) each[0], left, y, h * 0.055, w * 0.3, -1, FAINT);
            c.bar(left + w * 0.34, y - h * 0.035, w * 0.54, h * 0.07, (double) each[1], (int) each[2]);
            y -= h * 0.12;
        }
        c.text("PULL", left, y, h * 0.055, w * 0.3, -1, FAINT);
        c.text(String.format(Locale.ROOT, "%.1f G", pose.load), right, y, h * 0.065, w * 0.5, 1, pose.load > 3.5 ? AMBER : WHITE);
        y -= h * 0.14;
        boolean moving = pose.gear > 0 && pose.gear < 1;
        c.text("WHEELS", left, y, h * 0.055, w * 0.3, -1, FAINT);
        c.text(moving ? "MOVING" : pose.gear >= 1 ? "DOWN" : "UP", right, y, h * 0.065, w * 0.5, 1, moving ? AMBER : pose.gear >= 1 ? GREEN : WHITE);
    }

    /** What the radar sees and the listener hears, from above, with the plane near the bottom and its nose up. */
    private static void drawScope(PanelCanvas c, PanelSpec.Screen s, Pose pose, AirSensors.Picture picture) {
        double w = s.width();
        double h = s.height();
        double range = Vehicles.GRIPEN.arms().orElseThrow().radar().orElseThrow().range();
        double edge = Math.toRadians(Vehicles.GRIPEN.arms().orElseThrow().radar().orElseThrow().halfWidth());
        double ox = s.x();
        double oy = s.y() - h * 0.34;
        double scale = h * 0.76 / range;
        for (int ring = 1; ring <= 2; ring++) {
            double far = range * scale * ring / 2;
            for (int i = -6; i < 6; i++) {
                double a = edge * i / 6;
                double b = edge * (i + 1) / 6;
                scopeLine(c, s, ox + Math.sin(a) * far, oy + Math.cos(a) * far, ox + Math.sin(b) * far, oy + Math.cos(b) * far, 0.0012, FAINT);
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            scopeLine(c, s, ox, oy, ox + side * Math.sin(edge) * range * scale, oy + Math.cos(edge) * range * scale, 0.0012, FAINT);
            c.line(ox, oy + 0.006, ox + side * 0.005, oy - 0.005, 0.002, WHITE);
        }
        c.over();
        double sin = Math.sin(pose.heading);
        double cos = Math.cos(pose.heading);
        for (AirSensors.Heard one : picture.heard()) {
            int colour = one.friendly() ? BLUE : one.quiet() ? FAINT : AMBER;
            double dx = one.place().map(p -> p.x - pose.x).orElse(one.way().x * 2 * range);
            double dz = one.place().map(p -> p.z - pose.z).orElse(one.way().z * 2 * range);
            double px = ox + (dz * sin - dx * cos) * scale;
            double py = oy + (dx * sin + dz * cos) * scale;
            if (one.place().isEmpty()) {
                scopeLine(c, s, ox, oy, px, py, 0.0016, colour);
            } else if (within(s, px, py)) {
                c.frame(px - 0.005, py - 0.005, 0.010, 0.010, 0.0018, colour);
            }
        }
        for (AirSensors.Contact one : picture.contacts()) {
            double dx = one.at().x - pose.x;
            double dz = one.at().z - pose.z;
            double px = ox + (dz * sin - dx * cos) * scale;
            double py = oy + (dx * sin + dz * cos) * scale;
            if (within(s, px, py)) {
                int colour = one.coasting() ? FAINT : one.friendly() ? BLUE : GREEN;
                double vx = (one.velocity().z * sin - one.velocity().x * cos) * scale * 2;
                double vy = (one.velocity().x * sin + one.velocity().z * cos) * scale * 2;
                scopeLine(c, s, px, py, px + vx, py + vy, 0.0014, colour);
                blip(c, px, py, one.friendly() || one.coasting(), colour);
            }
        }
        c.text("RADAR", s.x() - w * 0.46, s.y() + h * 0.42, h * 0.055, w * 0.3, -1, GREEN);
        c.text(String.valueOf((int) range), s.x() + w * 0.46, s.y() + h * 0.42, h * 0.055, w * 0.3, 1, FAINT);
    }

    /** What a radar that sees all round has found, from above: the vehicle in the middle, its nose up, and a line where the guns point. */
    private static void drawRadar(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        double radius = Math.min(s.width(), s.height()) / 2 - 0.012;
        double x = s.x();
        double y = s.y();
        AirSensors.Picture picture = SensorHud.of(pose.vehicle);
        boolean on = pose.radarRange > 0 && picture != null && picture.on();
        for (int ring = 1; ring <= 2; ring++) {
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                double b = (i + 1) * Math.PI / 12;
                double far = radius * ring / 2;
                c.line(x + Math.sin(a) * far, y + Math.cos(a) * far, x + Math.sin(b) * far, y + Math.cos(b) * far, 0.0012, FAINT);
            }
        }
        double gun = Math.toRadians(pose.tells.turn());
        c.line(x, y, x - Math.sin(gun) * radius, y + Math.cos(gun) * radius, 0.0016, on ? WHITE : FAINT);
        if (!on || picture == null) {
            c.over();
            c.text("RADAR OFF", x, y - radius * 0.5, 0.013, s.width() * 0.8, 0, AMBER);
            return;
        }
        double sweep = gun + Math.toRadians(pose.sweep);
        c.line(x, y, x - Math.sin(sweep) * radius, y + Math.cos(sweep) * radius, 0.0022, GREEN);
        c.over();
        double sin = Math.sin(pose.heading);
        double cos = Math.cos(pose.heading);
        double scale = radius / pose.radarRange;
        for (AirSensors.Contact one : picture.contacts()) {
            double dx = one.at().x - pose.x;
            double dz = one.at().z - pose.z;
            double px = (dz * sin - dx * cos) * scale;
            double py = (dx * sin + dz * cos) * scale;
            if (Math.hypot(px, py) < radius) {
                boolean locked = !one.coasting() && one.id() == pose.flakTarget;
                int colour = one.coasting() ? FAINT : one.friendly() ? BLUE : locked ? RED : AMBER;
                double vx = (one.velocity().z * sin - one.velocity().x * cos) * scale * 2;
                double vy = (one.velocity().x * sin + one.velocity().z * cos) * scale * 2;
                scopeLine(c, s, x + px, y + py, x + px + vx, y + py + vy, 0.0014, colour);
                blip(c, x + px, y + py, one.friendly() || one.coasting(), colour);
                if (locked) {
                    int lockCol = pose.flakStatus == FlakControl.Status.IN_RANGE ? GREEN : RED;
                    double r = 0.008;
                    c.line(x + px - r, y + py - r, x + px + r, y + py - r, 0.0014, lockCol);
                    c.line(x + px + r, y + py - r, x + px + r, y + py + r, 0.0014, lockCol);
                    c.line(x + px + r, y + py + r, x + px - r, y + py + r, 0.0014, lockCol);
                    c.line(x + px - r, y + py + r, x + px - r, y + py - r, 0.0014, lockCol);
                }
            }
        }
        c.text(String.valueOf((int) pose.radarRange), s.x() + s.width() / 2 - 0.008, s.y() + s.height() / 2 - 0.012, 0.010, 0.05, 1, FAINT);
        int friends = (int) picture.contacts().stream().filter(AirSensors.Contact::friendly).count();
        int others = picture.contacts().size() - friends;
        double left = s.x() - s.width() / 2 + 0.008;
        double bottom = s.y() - s.height() / 2 + 0.012;
        c.text(String.valueOf(others), left, s.y() + s.height() / 2 - 0.012, 0.010, 0.05, -1, others == 0 ? FAINT : AMBER);
        if (friends > 0) {
            c.text(friends + " FRIEND", left, bottom, 0.009, 0.07, -1, BLUE);
        }
        int modeCol = pose.flakMode == FlakControl.Mode.AUTO ? AMBER : pose.flakMode == FlakControl.Mode.TRACK ? GREEN : FAINT;
        c.text(pose.flakMode.name(), s.x() + s.width() / 2 - 0.008, bottom, 0.009, 0.06, 1, modeCol);
    }

    /** Something a radar sees: a friend is a ring, anything else a square, so that they differ in more than colour. */
    private static void blip(PanelCanvas c, double x, double y, boolean friendly, int colour) {
        if (!friendly) {
            c.rect(x - 0.0035, y - 0.0035, 0.007, 0.007, colour);
            return;
        }
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            double b = (i + 1) * Math.PI / 4;
            c.line(x + Math.sin(a) * 0.0055, y + Math.cos(a) * 0.0055, x + Math.sin(b) * 0.0055, y + Math.cos(b) * 0.0055, 0.0016, colour);
        }
    }

    private static boolean within(PanelSpec.Screen s, double x, double y) {
        return Math.abs(x - s.x()) < s.width() / 2 - 0.006 && Math.abs(y - s.y()) < s.height() / 2 - 0.006;
    }

    /** A line that stops at the edge of the glass. */
    private static void scopeLine(PanelCanvas c, PanelSpec.Screen s, double x0, double y0, double x1, double y1, double thick, int colour) {
        double from = 0;
        double to = 1;
        double[][] sides = {{x0, x1 - x0, s.x() - s.width() / 2 + 0.004, s.x() + s.width() / 2 - 0.004},
                {y0, y1 - y0, s.y() - s.height() / 2 + 0.004, s.y() + s.height() / 2 - 0.004}};
        for (double[] one : sides) {
            if (Math.abs(one[1]) < 1e-9) {
                if (one[0] < one[2] || one[0] > one[3]) {
                    return;
                }
                continue;
            }
            double a = (one[2] - one[0]) / one[1];
            double b = (one[3] - one[0]) / one[1];
            from = Math.max(from, Math.min(a, b));
            to = Math.min(to, Math.max(a, b));
        }
        if (from < to) {
            c.line(x0 + (x1 - x0) * from, y0 + (y1 - y0) * from, x0 + (x1 - x0) * to, y0 + (y1 - y0) * to, thick, colour);
        }
    }

    /** The land around with the vehicle in the middle and its nose up, and beside it how everything is. */
    private static void drawMap(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        double size = s.height() - 0.010;
        double x0 = s.x() - s.width() / 2 + 0.005;
        double y1 = s.y() + s.height() / 2 - 0.005;
        double mx = x0 + size / 2;
        double my = y1 - size / 2;
        MapView view = MapView.of(pose.x, pose.z, pose.heading, size / 2, size / (GroundPicture.SHOWN * GroundPicture.BLOCKS));
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            GroundPicture land = GroundPicture.around(level, pose.vehicle, pose.x, pose.z);
            for (int i = 0; i < land.colours().length; i++) {
                if (land.colours()[i] != 0) {
                    c.shape(mx, my, view.square((land.west() + i % GroundPicture.CELLS) * (double) GroundPicture.BLOCKS,
                            (land.north() + i / GroundPicture.CELLS) * (double) GroundPicture.BLOCKS, GroundPicture.BLOCKS), land.colours()[i]);
                }
            }
        }
        c.over();
        MapView.Spot north = view.north(0.009);
        c.rect(mx + north.right() - 0.007, my + north.up() - 0.007, 0.014, 0.014, SHADE);
        // The nose is always up, so a gun or launcher shows how far it is turned from it
        Rack rack = pose.rack;
        if (pose.armed || rack != null) {
            double turn = Math.toRadians(rack == null || pose.armed ? pose.tells.turn() : rack.turn);
            c.line(mx, my, mx - Math.sin(turn) * 0.060, my + Math.cos(turn) * 0.060, 0.0025, AMBER);
        }
        c.over();
        c.text("N", mx + north.right(), my + north.up(), 0.009, 0.02, 0, WHITE);
        for (int side = -1; side <= 1; side += 2) {
            c.line(mx, my + 0.013, mx + side * 0.008, my - 0.008, 0.004, WHITE);
        }
        double left = x0 + size + 0.012;
        double right = s.x() + s.width() / 2 - 0.006;
        double y = y1 - 0.010;
        y = share(c, left, right, y, "HULL", pose.hull);
        y = share(c, left, right, y, "ENGINE", pose.tells.engine());
        if (pose.armed) {
            y = share(c, left, right, y, "TURRET", pose.turret);
        }
        boolean rolls = pose.tells.tracks();
        y = line(c, left, right, y, pose.armed ? "TRACKS" : pose.floats ? "TUBES" : "TYRES", rolls ? "OK" : pose.armed ? "OFF" : "FLAT", FAINT, health(rolls ? 1 : 0));
        y = share(c, left, right, y, "FUEL", pose.tells.fuel());
        y = line(c, left, right, y, "CREW", pose.crew + "/" + pose.seats, FAINT, GREEN);
        if (pose.armed) {
            line(c, left, right, y, name(pose.kind), String.valueOf(pose.rounds.getOrDefault(pose.kind, 0)), WHITE, WHITE);
            drawLoading(c, left, s.y() - s.height() / 2 + 0.006, right - left, pose);
        } else {
            y = line(c, left, right, y, "KM/H", String.valueOf(Math.round(Math.abs(pose.tells.speed()) * 3.6)), FAINT, GREEN);
            line(c, left, right, y, "X", String.valueOf((int) Math.floor(pose.x)), FAINT, WHITE);
            y -= LINE;
            line(c, left, right, y, "Z", String.valueOf((int) Math.floor(pose.z)), FAINT, WHITE);
            if (pose.rack != null) {
                y = share(c, left, right, y - LINE, "RACK", pose.rack.health);
                y = line(c, left, right, y, "ROCKETS", pose.rack.rockets + "/" + pose.rack.tubes, FAINT, pose.rack.rockets > 0 ? GREEN : RED);
                line(c, left, right, y, "TARGET", pose.rack.hasTarget() ? pose.rack.range + " M" : "NONE", FAINT, pose.rack.hasTarget() ? WHITE : FAINT);
            }
        }
    }

    private static double share(PanelCanvas c, double left, double right, double y, String name, double share) {
        return line(c, left, right, y, name, percent(share) + "%", FAINT, health(share));
    }

    /** One line of a table. @return where the next one goes */
    private static double line(PanelCanvas c, double left, double right, double y, String name, String value, int dim, int bright) {
        c.text(name, left, y, 0.011, 0.08, -1, dim);
        c.text(value, right, y, 0.011, 0.07, 1, bright);
        return y - LINE;
    }

    /** The launcher from above and from the side, where it has to go, and what is in the pod. */
    private static void drawLauncher(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        Rack rack = pose.rack;
        if (rack == null || rack.health <= 0) {
            c.text("LAUNCHER BROKEN", s.x(), s.y(), 0.018, s.width() * 0.9, 0, RED);
            return;
        }
        double left = s.x() - s.width() / 2 + 0.010;
        double right = s.x() + s.width() / 2 - 0.010;
        double top = s.y() + s.height() / 2;
        double low = s.y() - s.height() / 2;
        c.text(Component.translatable("panel.modern_warfare.launcher." + rack.snag.name().toLowerCase(Locale.ROOT)).getString(),
                left, top - 0.018, 0.018, 0.27, -1, rack.snag == Snag.NONE ? GREEN : rack.snag == Snag.MOVING || rack.snag == Snag.CRANE ? AMBER : RED);
        c.rect(left, top - 0.034, right - left, 0.0015, FAINT);

        // From above, with the cab at the top. A turn to the left goes to the left here too
        double x = left + 0.062;
        double y = s.y() - 0.024;
        c.frame(x - 0.018, y - 0.028, 0.036, 0.076, 0.0015, FAINT);
        c.rect(x - 0.018, y + 0.024, 0.036, 0.0015, FAINT);
        if (rack.hasTarget()) {
            double way = Math.toRadians(rack.turn + rack.left);
            c.line(x, y, x - Math.sin(way) * 0.058, y + Math.cos(way) * 0.058, 0.002, AMBER);
        }
        c.over();
        double way = Math.toRadians(rack.turn);
        c.line(x + Math.sin(way) * 0.020, y - Math.cos(way) * 0.020, x - Math.sin(way) * 0.034, y + Math.cos(way) * 0.034, 0.014, GREEN);
        c.text(side(rack.turn, "LEFT ", "RIGHT "), x, low + 0.010, 0.010, 0.12, 0, GREEN);

        // From the side
        x = left + 0.145;
        y = low + 0.034;
        c.rect(x, y - 0.002, 0.100, 0.0015, FAINT);
        if (rack.hasTarget()) {
            double steep = Math.toRadians(rack.raise + rack.up);
            c.line(x + 0.006, y + 0.006, x + 0.006 + Math.cos(steep) * 0.098, y + 0.006 + Math.sin(steep) * 0.098, 0.002, AMBER);
        }
        c.over();
        double steep = Math.toRadians(rack.raise);
        c.line(x + 0.006, y + 0.006, x + 0.006 + Math.cos(steep) * 0.072, y + 0.006 + Math.sin(steep) * 0.072, 0.012, GREEN);
        c.text("UP " + Math.round(rack.raise), x + 0.050, low + 0.010, 0.010, 0.1, 0, GREEN);

        double column = left + 0.275;
        drawPod(c, column, top - 0.090, rack);
        c.text(rack.hasTarget() ? rack.range + " M" : "NO TARGET", column, low + 0.062, 0.014, right - column, -1, rack.hasTarget() ? WHITE : AMBER);
        if (rack.hasTarget()) {
            boolean turned = Math.abs(rack.left) < CLOSE;
            boolean raised = Math.abs(rack.up) < CLOSE;
            c.text(turned ? "TURN OK" : "TURN " + side(rack.left, "LEFT ", "RIGHT "), column, low + 0.038, 0.011, right - column, -1, turned ? GREEN : AMBER);
            c.text(raised ? "RAISE OK" : (rack.up > 0 ? "RAISE " : "LOWER ") + Math.round(Math.abs(rack.up)), column, low + 0.016, 0.011, right - column, -1, raised ? GREEN : AMBER);
        }
    }

    private static String side(double degrees, String left, String right) {
        long whole = Math.round(Math.abs(degrees));
        return whole == 0 ? "0" : (degrees > 0 ? left : right) + whole;
    }

    /** The mouths of the tubes as somebody behind the launcher counts them, and how many are left. */
    private static void drawPod(PanelCanvas c, double x, double y, Rack rack) {
        if (rack.mouths.isEmpty()) {
            c.text("NO POD", x, y + 0.024, 0.016, 0.18, -1, RED);
            return;
        }
        if (rack.pod == null) {
            drawPacks(c, x, y, rack);
            return;
        }
        for (int i = 0; i < rack.mouths.size(); i++) {
            Vec3 tube = rack.mouths.get(i);
            boolean full = rack.full.get(i).isPresent();
            double size = rack.tubes == 1 ? 0.044 : 0.020;
            double cx = x + 0.034 - tube.x() / 0.34 * 0.024;
            double cy = y + 0.024 + tube.y() / 0.2 * 0.012;
            c.frame(cx - size / 2, cy - size / 2, size, size, 0.0015, full ? GREEN : FAINT);
            if (full) {
                c.rect(cx - size / 2 + 0.004, cy - size / 2 + 0.004, size - 0.008, size - 0.008, GREEN);
            }
        }
        c.text(rack.rockets + "/" + rack.tubes, x + 0.084, y + 0.034, 0.018, 0.10, -1, rack.rockets > 0 ? GREEN : RED);
        c.text(rack.pod == PodKind.MISSILE ? "MISSILE" : rack.pod == PodKind.TUNGSTEN ? "AIRBURST" : "ROCKETS", x + 0.084, y + 0.010, 0.010, 0.10, -1, FAINT);
    }

    /** The same for a launcher with many small tubes that are loaded by hand. */
    private static void drawPacks(PanelCanvas c, double x, double y, Rack rack) {
        for (int i = 0; i < rack.mouths.size(); i++) {
            Vec3 tube = rack.mouths.get(i);
            double cx = x + 0.088 - tube.x() * TUBES;
            double cy = y + 0.026 + tube.y() * TUBES;
            boolean full = rack.full.get(i).isPresent();
            double size = full ? 0.0095 : 0.004;
            c.rect(cx - size / 2, cy - size / 2, size, size, !full ? FAINT : rack.full.get(i).filter(kind -> kind == rack.chosen).isPresent() ? GREEN : AMBER);
        }
        c.text(rack.chosen + " " + rack.rockets, x, y - 0.022, 0.012, 0.176, -1, rack.rockets > 0 ? GREEN : RED);
    }

    /** The gun from above and from the side, where it has to go, the shells, and what keeps it from firing. */
    private static void drawHowitzer(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        Mission mission = pose.mission;
        if (mission == null || !pose.hasPower()) {
            c.text("TURRET BROKEN", s.x(), s.y(), 0.018, s.width() * 0.9, 0, RED);
            return;
        }
        double left = s.x() - s.width() / 2 + 0.010;
        double right = s.x() + s.width() / 2 - 0.010;
        double top = s.y() + s.height() / 2;
        double low = s.y() - s.height() / 2;
        int colour = switch (mission.snag) {
            case NONE -> GREEN;
            case BROKEN, EMPTY, UNMANNED -> RED;
            default -> AMBER;
        };
        c.text(Component.translatable("panel.modern_warfare.howitzer." + mission.snag.name().toLowerCase(Locale.ROOT)).getString(),
                left, top - 0.018, 0.018, 0.25, -1, colour);
        int shells = pose.rounds.getOrDefault(pose.kind, 0);
        c.text(name(pose.kind) + " SHELLS " + shells, right, top - 0.018, 0.013, 0.13, 1, shells == 0 ? RED : WHITE);
        c.rect(left, top - 0.034, right - left, 0.0015, FAINT);

        double x = left + 0.052;
        double y = s.y() - 0.010;
        if (mission.hasTarget()) {
            double way = Math.toRadians(pose.tells.turn() + mission.left);
            c.line(x, y, x - Math.sin(way) * 0.058, y + Math.cos(way) * 0.058, 0.002, AMBER);
        }
        c.over();
        drawTurret(c, x, y, 0.050, pose.tells.turn());
        c.text(side(pose.tells.turn(), "LEFT ", "RIGHT "), x, low + 0.012, 0.010, 0.10, 0, GREEN);

        x = left + 0.118;
        y = low + 0.040;
        c.rect(x, y - 0.002, 0.100, 0.0015, FAINT);
        if (mission.hasTarget()) {
            double steep = Math.toRadians(pose.raise + mission.up);
            c.line(x + 0.006, y + 0.006, x + 0.006 + Math.cos(steep) * 0.098, y + 0.006 + Math.sin(steep) * 0.098, 0.002, AMBER);
        }
        c.over();
        double steep = Math.toRadians(pose.raise);
        c.line(x + 0.006, y + 0.006, x + 0.006 + Math.cos(steep) * 0.080, y + 0.006 + Math.sin(steep) * 0.080, 0.006, GREEN);
        c.text((pose.raise < -0.5 ? "DOWN " : "UP ") + Math.round(Math.abs(pose.raise)), x + 0.050, low + 0.012, 0.010, 0.1, 0, GREEN);

        double column = left + 0.240;
        double width = right - column;
        if (pose.aiming) {
            c.text(String.format(Locale.ROOT, "RANGE %03d", Math.round(pose.range)), column, low + 0.126, 0.014, width, -1, WHITE);
        } else if (mission.hasTarget()) {
            boolean turned = Math.abs(mission.left) < CLOSE;
            boolean raised = Math.abs(mission.up) < CLOSE;
            c.text(mission.range + " M", column, low + 0.126, 0.014, width, -1, WHITE);
            c.text(turned ? "TURN OK" : "TURN " + side(mission.left, "LEFT ", "RIGHT "), column, low + 0.098, 0.011, width, -1, turned ? GREEN : AMBER);
            c.text(raised ? "RAISE OK" : (mission.up > 0 ? "RAISE " : "LOWER ") + Math.round(Math.abs(mission.up)), column, low + 0.074, 0.011, width, -1, raised ? GREEN : AMBER);
        }
        drawLoading(c, column, low + 0.014, width, pose);
    }

    private static void drawLoader(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        double left = s.x() - s.width() / 2 + 0.012;
        double right = s.x() + s.width() / 2 - 0.012;
        double y = s.y() + s.height() / 2 - 0.020;
        c.text(pose.loaded >= 1 ? "IN THE GUN" : "LOAD NOW", left, y, 0.015, right - left, -1, pose.loaded >= 1 ? FAINT : AMBER);
        c.text(name(pose.kind), left, y - 0.048, 0.042, right - left, -1, WHITE);
        drawLoading(c, left, y - 0.104, right - left, pose);
        y -= 0.134;
        for (Map.Entry<ShellKind, Integer> each : pose.rounds.entrySet()) {
            c.text(name(each.getKey()), left, y, 0.014, 0.14, -1, FAINT);
            c.text(String.valueOf(each.getValue()), right, y, 0.014, 0.08, 1, each.getValue() == 0 ? RED : GREEN);
            y -= 0.024;
        }
    }
}
