package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.GroundAhead;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WingSpec;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the pilot of a plane reads besides what {@link FlightHud} shows everybody who flies: the horizon, where the plane
 * really goes, where its nose points, the throttle and the wheels. The lines lie over the world outside.
 */
final class PlaneHud {

    private static final int GREEN = 0xFF7DFF8C;
    private static final int DIM = 0xB0559C5F;
    private static final int FAINT = 0x70559C5F;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5A46;
    private static final int COLUMN = 92;
    /** Below this much above its slowest speed the pilot is warned. */
    private static final double SLOW = 1.2;
    /** Coming down below this height and speed it looks as if the pilot wants to land. */
    private static final double LANDING_HEIGHT = 30;
    private static final double LANDING_SPEED = 36;

    private PlaneHud() {
    }

    /** A place on the screen. */
    private record Spot(float x, float y) {
    }

    /** Lays directions in the world over the screen. */
    private record View(Camera camera, int x, int y, double scale) {

        /** Null if it is behind, or too far to one side to be of use. */
        @Nullable
        Spot of(Vec3 way) {
            var f = camera.forwardVector();
            var u = camera.upVector();
            var l = camera.leftVector();
            double deep = way.x() * f.x() + way.y() * f.y() + way.z() * f.z();
            if (deep < 0.2) {
                return null;
            }
            double up = way.x() * u.x() + way.y() * u.y() + way.z() * u.z();
            double left = way.x() * l.x() + way.y() * l.y() + way.z() * l.z();
            return new Spot((float) (x - left / deep * scale), (float) (y - up / deep * scale));
        }
    }

    static void draw(GuiGraphicsExtractor g, Minecraft mc, VehicleEntity plane, VehicleState now, int x, int y, double height, float partialTick) {
        if (plane.damage().isWreck()) {
            if (plane.isFlying() && plane.spec().ejects()) {
                g.centeredText(mc.font, eject(), x, y + 16, RED);
            }
            return;
        }
        Camera camera = mc.gameRenderer.mainCamera();
        View view = new View(camera, x, y, y / Math.tan(Math.toRadians(camera.getFov()) / 2));
        boolean flying = plane.isFlying();
        if (flying) {
            drawLadder(g, mc, view, now);
            Spot goes = view.of(now.velocity().normalize());
            if (goes != null && now.velocity().length() > 5) {
                drawPath(g, goes);
            }
        }
        Spot nose = view.of(now.forward());
        if (nose != null) {
            int nx = Math.round(nose.x);
            int ny = Math.round(nose.y);
            g.fill(nx - 5, ny, nx - 1, ny + 1, DIM);
            g.fill(nx + 2, ny, nx + 6, ny + 1, DIM);
            g.fill(nx, ny - 3, nx + 1, ny, DIM);
        }

        double lever = now.throttle();
        boolean burning = lever > WingSpec.DRY + 0.01;
        Component thrust = lever < 0 ? Component.translatable("gui.modern_warfare.plane.brakes")
                : burning ? Component.translatable("gui.modern_warfare.plane.burner")
                : Component.translatable("gui.modern_warfare.plane.throttle", Math.round(lever / WingSpec.DRY * 100));
        g.text(mc.font, thrust, x - COLUMN - mc.font.width(thrust), y + 24, lever < 0 || burning ? AMBER : GREEN);
        Component pull = Component.translatable("gui.modern_warfare.plane.load", String.format(Locale.ROOT, "%.1f", plane.load()));
        g.text(mc.font, pull, x - COLUMN - mc.font.width(pull), y + 35, plane.load() > 3.5 ? AMBER : DIM);
        double gear = plane.gear(partialTick);
        if (gear > 0) {
            g.text(mc.font, Component.translatable(gear < 1 ? "gui.modern_warfare.plane.wheels_moving" : "gui.modern_warfare.plane.wheels_down"), x + COLUMN, y + 24, gear < 1 ? AMBER : GREEN);
        }
        if (PilotLook.isLookingAround()) {
            g.centeredText(mc.font, Component.translatable(PilotLook.isAutopilot() ? "gui.modern_warfare.plane.autopilot" : "gui.modern_warfare.plane.looking"), x, y + 58, DIM);
        }
        if (mc.player != null) {
            ArmsHud.draw(g, mc.player, plane, x - COLUMN - 104, x + COLUMN + 32, y - 48, partialTick);
            SensorHud.draw(g, mc, plane, x, y, x + COLUMN + 32, y - 10, partialTick);
        }
        int line = ThreatHud.draw(g, mc, plane, x, y, y + 16, partialTick);
        List<Component> warnings = warnings(plane, now, height, flying);
        if (plane.isHoldingHover()) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.plane.autopilot"), x, line, GREEN);
            line += 11;
        }
        if (flying && plane.spec().ejects() && (!plane.isRunning() || plane.damage().isWingLost(true) || plane.damage().isWingLost(false))) {
            warnings.add(eject());
        }
        for (Component warning : warnings) {
            g.centeredText(mc.font, warning, x, line, RED);
            line += 11;
        }
    }

    private static Component eject() {
        return Component.translatable("gui.modern_warfare.plane.eject", VehicleKeys.eject());
    }

    /** The horizon, and a rung for every ten degrees above and below it, in front of the nose. */
    private static void drawLadder(GuiGraphicsExtractor g, Minecraft mc, View view, VehicleState now) {
        double ahead = Math.atan2(now.forward().x(), now.forward().z());
        double raised = Math.toDegrees(Math.asin(Math.clamp(now.forward().y(), -1, 1)));
        for (int up = -80; up <= 80; up += 10) {
            if (up != 0 && Math.abs(up - raised) > 25) {
                continue;
            }
            for (int side = -1; side <= 1; side += 2) {
                double tall = Math.max(0.2, Math.cos(Math.toRadians(up)));
                Spot a = view.of(way(ahead + side * Math.toRadians(4.5) / tall, up));
                Spot b = view.of(way(ahead + side * Math.toRadians(up == 0 ? 20 : 8) / tall, up));
                if (a != null && b != null) {
                    line(g, a, b, up == 0 ? DIM : FAINT);
                    if (up != 0) {
                        String number = String.valueOf(Math.abs(up));
                        g.text(mc.font, number, Math.round(b.x) + (b.x > a.x ? 3 : -3 - mc.font.width(number)), Math.round(b.y) - 4, FAINT);
                    }
                }
            }
        }
    }

    private static Vec3 way(double heading, double up) {
        double raise = Math.toRadians(up);
        return new Vec3(Math.sin(heading) * Math.cos(raise), Math.sin(raise), Math.cos(heading) * Math.cos(raise));
    }

    /** A ring with two wings and a fin: the plane, going there. */
    private static void drawPath(GuiGraphicsExtractor g, Spot at) {
        int x = Math.round(at.x);
        int y = Math.round(at.y);
        g.fill(x - 1, y - 3, x + 2, y - 2, GREEN);
        g.fill(x - 1, y + 3, x + 2, y + 4, GREEN);
        g.fill(x - 3, y - 1, x - 2, y + 2, GREEN);
        g.fill(x + 3, y - 1, x + 4, y + 2, GREEN);
        for (int i = -1; i <= 1; i += 2) {
            g.fill(x + (i < 0 ? -2 : 2), y - 2, x + (i < 0 ? -1 : 3), y - 1, GREEN);
            g.fill(x + (i < 0 ? -2 : 2), y + 2, x + (i < 0 ? -1 : 3), y + 3, GREEN);
        }
        g.fill(x - 8, y, x - 3, y + 1, GREEN);
        g.fill(x + 4, y, x + 9, y + 1, GREEN);
        g.fill(x, y - 6, x + 1, y - 3, GREEN);
    }

    private static void line(GuiGraphicsExtractor g, Spot a, Spot b, int colour) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(a.x, a.y);
        pose.rotate((float) Math.atan2(b.y - a.y, b.x - a.x));
        g.fill(0, 0, (int) Math.min(2000, Math.round(Math.hypot(b.x - a.x, b.y - a.y))), 1, colour);
        pose.popMatrix();
    }

    private static List<Component> warnings(VehicleEntity plane, VehicleState now, double height, boolean flying) {
        List<Component> out = new ArrayList<>();
        if (plane.damage().isWingLost(true) || plane.damage().isWingLost(false)) {
            out.add(Component.translatable("gui.modern_warfare.plane.no_wing"));
        }
        if (!plane.isRunning()) {
            out.add(Component.translatable("gui.modern_warfare.plane.no_engine"));
        } else if (!flying && plane.rotorSpeed() < 0.22) {
            out.add(Component.translatable("gui.modern_warfare.plane.starting"));
        }
        if (!flying) {
            return out;
        }
        if (forgotWheels(plane, now, height)) {
            out.add(Component.translatable("gui.modern_warfare.plane.no_wheels", VehicleKeys.name(VehicleKeys.GEAR)));
        }
        if (isSlow(plane, now, height)) {
            out.add(Component.translatable("gui.modern_warfare.plane.too_slow"));
        }
        GroundAhead ground = ground(plane, now, height);
        if (ground == GroundAhead.PULL_UP || ground == GroundAhead.TERRAIN) {
            out.addFirst(Component.translatable(ground == GroundAhead.PULL_UP ? "gui.modern_warfare.plane.pull_up" : "gui.modern_warfare.plane.terrain"));
        }
        return out;
    }

    private static boolean isLanding(VehicleState now, double height) {
        return height < LANDING_HEIGHT && now.velocity().length() < LANDING_SPEED && now.velocity().y() < 0;
    }

    static boolean forgotWheels(VehicleEntity plane, VehicleState now, double height) {
        return isLanding(now, height) && !plane.wantsWheels();
    }

    static boolean isSlow(VehicleEntity plane, VehicleState now, double height) {
        return now.velocity().length() < plane.spec().wing().orElseThrow().slowest() * SLOW && height > 5;
    }

    static GroundAhead ground(VehicleEntity plane, VehicleState now, double height) {
        return GroundAhead.plane(now, FlightHud.land(plane), isLanding(now, height) && plane.gear(1) >= 1);
    }
}
