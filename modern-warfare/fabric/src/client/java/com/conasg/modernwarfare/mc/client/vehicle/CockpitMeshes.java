package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Cockpit;
import com.conasg.modernwarfare.core.vehicle.Instruments;
import com.conasg.modernwarfare.core.vehicle.PanelSpec;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Job;
import com.conasg.modernwarfare.core.vehicle.PanelSpec.Shape;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.SightControl;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WindowSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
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
    private static final float CRANK_TURNS = 3 * 360.0f;
    /** The last number on the speedometer, in blocks per second. */
    private static final double FASTEST = 80 / 3.6;
    private static final float DIAL_SWEEP = 240.0f;
    private static final float FLICKED = 25.0f;
    private static final double PRESSED = 0.006;
    /** From one line on a screen to the next. */
    private static final double LINE = 0.0205;

    private static final int GREEN = 0xFF66F07A;
    private static final int FAINT = 0xFF2E7A3C;
    private static final int AMBER = 0xFFFFB43C;
    private static final int RED = 0xFFFF4A34;
    private static final int BLUE = 0xFF6FB4FF;
    private static final int WHITE = 0xFFE8F4E8;

    /** What one frame needs to know. */
    static final class Pose {
        /** Whether the walls are drawn, and whether what is on them is too. */
        boolean lined;
        boolean shown;
        Instruments tells = new Instruments(0, 1, 0, 1, false, 0, 1, true, 0, false, 0, false, true);
        int vehicle;
        double x;
        double z;
        double heading;
        double throttle;
        double braking;
        double turning;
        double raising;
        boolean[] windowOpen = new boolean[0];
        float[] cranked = new float[0];
        boolean armed;
        double hull;
        double turret;
        int crew;
        int seats;
        double raise;
        double loaded;
        double range;
        boolean aiming;
        ShellKind kind = ShellKind.HEAT;
        List<ShellKind> choices = List.of();
        final Map<ShellKind, Integer> rounds = new EnumMap<>(ShellKind.class);

        void take(VehicleEntity vehicle, VehicleState now, float partialTick) {
            VehicleSpec spec = vehicle.spec();
            VehicleTurret gun = vehicle.turret();
            var engine = VehicleSound.engine(vehicle);
            this.vehicle = vehicle.getId();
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
            for (int i = 0; i < spec.fittings().windows().size(); i++) {
                WindowSpec window = spec.fittings().windows().get(i);
                windowOpen[window.seats().getFirst()] |= vehicle.isWindowOpen(i);
                cranked[window.seats().getFirst()] = (float) vehicle.window(i, partialTick);
            }
            rounds.clear();
            if (gun != null) {
                raise = gun.raise(partialTick);
                turning = (gun.turn(1) - gun.turn(0)) * 20 / gun.spec().turning();
                raising = (gun.raise(1) - gun.raise(0)) * 20 / gun.spec().raising();
                loaded = gun.loaded(partialTick);
                kind = gun.gun().chosen();
                choices = gun.spec().choices();
                range = gun.range();
                aiming = gun.hands() != SightControl.Hands.NOBODY;
                for (ShellKind each : ShellKind.values()) {
                    if (gun.spec().room(each) > 0) {
                        rounds.put(each, gun.gun().rounds(each));
                    }
                }
            }
            tells = new Instruments(now.forwardSpeed(), FASTEST, engine.revs(), engine.gear(), vehicle.isRunning(), vehicle.fuel().share(),
                    whole(vehicle, PartSpec.Kind.ENGINE), vehicle.damage().flatWheels() == 0, gun == null ? 0 : gun.turn(partialTick),
                    gun != null && loaded >= 1, vehicle.smokeGrenades(), vehicle.isLit(), isParked(vehicle));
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
            for (Entity occupant : vehicle.getPassengers()) {
                int seat = vehicle.seatOf(occupant);
                if (seat >= 0 && vehicle.spec().seats().get(seat).drives()) {
                    Minecraft mc = Minecraft.getInstance();
                    return occupant == mc.player && mc.gui.screen() == null && mc.options.keyJump.isDown();
                }
            }
            return true;
        }

        private boolean hasPower() {
            return turret > 0;
        }
    }

    private final Cockpit cockpit;
    private final RenderType lining;
    private final RenderType fittings;
    private final ObjEntityMesh below;
    @Nullable
    private final ObjEntityMesh above;
    private final Map<String, ObjEntityMesh> moving;

    CockpitMeshes(ResourceManager resources, VehicleSpec spec, Cockpit cockpit) {
        this.cockpit = cockpit;
        lining = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + spec.id() + "_inside.png"));
        fittings = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/cockpit.png"));
        below = VehicleMeshes.load(resources, spec.id() + "_inside");
        above = spec.turret().isPresent() ? VehicleMeshes.load(resources, spec.id() + "_turret_inside") : null;
        moving = new java.util.HashMap<>();
        for (String name : List.of("toggle", "knob", "button_smoke", "button_stow", "needle", "gear", "pedal", "grips", "breech", "button_horn", "crank", "parking")) {
            moving.put(name, VehicleMeshes.load(resources, "cockpit_" + name));
        }
    }

    /** Only the walls, up to {@code height}, for a vehicle that is being built. */
    void submitUnfinished(PoseStack poseStack, SubmitNodeCollector collector, int light, float height, @Nullable Vec3 ring) {
        below.submitBelow(poseStack, collector, lining, light, height);
        if (above != null && ring != null) {
            poseStack.pushPose();
            poseStack.translate(ring.x(), ring.y(), ring.z());
            above.submitBelow(poseStack, collector, lining, light, (float) (height - ring.y()));
            poseStack.popPose();
        }
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, @Nullable TurretGunMeshes turret,
                TurretGunMeshes.Pose gun) {
        if (!pose.lined) {
            return;
        }
        below.submit(poseStack, collector, lining, light);
        if (above != null && turret != null) {
            poseStack.pushPose();
            turret.toRing(poseStack, gun);
            above.submit(poseStack, collector, lining, light);
            poseStack.popPose();
        }
        if (!pose.shown) {
            return;
        }
        for (PanelSpec panel : cockpit.panels()) {
            poseStack.pushPose();
            if (panel.onTurret() && turret != null) {
                turret.swing(poseStack, gun);
            }
            poseStack.translate(panel.at().x(), panel.at().y(), panel.at().z());
            poseStack.rotate(Axis.YP.rotationDegrees((float) (180 + panel.yaw())));
            poseStack.rotate(Axis.XP.rotationDegrees((float) -panel.tilt()));
            submitPanel(poseStack, collector, light, pose, panel);
            poseStack.popPose();
        }
        for (Cockpit.Lever lever : cockpit.levers()) {
            poseStack.pushPose();
            if (turret != null && lever.mount() == Cockpit.Mount.TURRET) {
                turret.swing(poseStack, gun);
            } else if (turret != null && lever.mount() == Cockpit.Mount.GUN) {
                turret.toBarrel(poseStack, gun);
            }
            poseStack.translate(lever.at().x(), lever.at().y(), lever.at().z());
            submitLever(poseStack, collector, light, pose, lever.what(), turret == null ? 0 : TurretGunMeshes.breechOpen(gun));
            poseStack.popPose();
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
                    case FUEL, TURRET -> AMBER;
                    case LOADED, SMOKE -> GREEN;
                };
                canvas.rect(lamp.x() - 0.0065, lamp.y() - 0.0065, 0.013, 0.013, colour);
            }
        }
        for (PanelSpec.Screen screen : panel.screens()) {
            switch (screen.view()) {
                case DRIVER -> drawDriver(canvas, screen, pose);
                case GUNNER -> drawGunner(canvas, screen, pose);
                case COMMANDER -> drawCommander(canvas, screen, pose);
                case LOADER -> drawLoader(canvas, screen, pose);
                case MAP -> drawMap(canvas, screen, pose);
            }
        }
        canvas.submit(poseStack, collector);
    }

    private void submitSwitch(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, PanelSpec panel, PanelSpec.Switch each) {
        String mesh = each.shape().name().toLowerCase(Locale.ROOT);
        if (each.shape() == Shape.TOGGLE) {
            boolean on = each.job() == Job.HEADLIGHTS ? pose.tells.headlights() : pose.windowOpen[panel.seats().getFirst()];
            poseStack.rotate(Axis.XP.rotationDegrees(on ? -FLICKED : FLICKED));
        } else if (each.shape() == Shape.KNOB) {
            int all = pose.choices.size();
            poseStack.rotate(Axis.ZP.rotationDegrees(all < 2 ? 0 : 45.0f - 90.0f * pose.choices.indexOf(pose.kind) / (all - 1)));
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
            case ARMOUR_PIERCING -> "AP";
            case EXPLOSIVE, HOWITZER -> "HE";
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

    /** The land around with the vehicle in the middle, and beside it how everything is. */
    private static void drawMap(PanelCanvas c, PanelSpec.Screen s, Pose pose) {
        double size = s.height() - 0.010;
        double x0 = s.x() - s.width() / 2 + 0.005;
        double y1 = s.y() + s.height() / 2 - 0.005;
        double cell = size / GroundPicture.CELLS;
        int[] land = GroundPicture.around(pose.vehicle, pose.x, pose.z);
        for (int i = 0; i < land.length; i++) {
            if (land[i] != 0) {
                c.rect(x0 + i % GroundPicture.CELLS * cell, y1 - (i / GroundPicture.CELLS + 1) * cell, cell, cell, land[i]);
            }
        }
        c.over();
        // East is to the right and south is down
        double mx = x0 + size / 2;
        double my = y1 - size / 2;
        if (pose.armed) {
            double gun = pose.heading + Math.toRadians(pose.tells.turn());
            c.line(mx, my, mx + Math.sin(gun) * 0.060, my - Math.cos(gun) * 0.060, 0.0025, AMBER);
        }
        c.over();
        double fx = Math.sin(pose.heading);
        double fy = -Math.cos(pose.heading);
        for (int side = -1; side <= 1; side += 2) {
            c.line(mx + fx * 0.013, my + fy * 0.013, mx - fx * 0.008 + side * fy * 0.008, my - fy * 0.008 - side * fx * 0.008, 0.004, WHITE);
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
        y = line(c, left, right, y, pose.armed ? "TRACKS" : "TYRES", rolls ? "OK" : pose.armed ? "OFF" : "FLAT", FAINT, health(rolls ? 1 : 0));
        y = share(c, left, right, y, "FUEL", pose.tells.fuel());
        y = line(c, left, right, y, "CREW", pose.crew + "/" + pose.seats, FAINT, GREEN);
        if (pose.armed) {
            line(c, left, right, y, name(pose.kind), String.valueOf(pose.rounds.getOrDefault(pose.kind, 0)), WHITE, WHITE);
            drawLoading(c, left, s.y() - s.height() / 2 + 0.006, right - left, pose);
        } else {
            y = line(c, left, right, y, "KM/H", String.valueOf(Math.round(Math.abs(pose.tells.speed()) * 3.6)), FAINT, GREEN);
            line(c, left, right, y, "X", String.valueOf((int) Math.floor(pose.x)), FAINT, WHITE);
            line(c, left, right, y - LINE, "Z", String.valueOf((int) Math.floor(pose.z)), FAINT, WHITE);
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
