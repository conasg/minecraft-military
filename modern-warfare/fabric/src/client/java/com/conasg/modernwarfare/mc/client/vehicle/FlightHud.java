package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.GroundAhead;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

/** What an aircraft's crew read in front of one eye, whichever way they look: speed, height, heading and warnings. */
public final class FlightHud {

    private static final int GREEN = 0xFF7DFF8C;
    private static final int DIM = 0xB0559C5F;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5A46;
    private static final int COLUMN = 92;
    private static final int TALL = 44;
    /** Degrees of heading shown to each side, and how wide each is. */
    private static final int SHOWN = 45;
    private static final double WIDE = 1.5;
    /** Climb rate that fills half the bar, blocks per second. */
    private static final double FULL = 10;

    private FlightHud() {
    }

    /** Blocks between its wheels and the ground. */
    static double height(VehicleEntity vehicle) {
        Level level = vehicle.level();
        return Math.max(0, vehicle.getY() - level.getHeight(Heightmap.Types.MOTION_BLOCKING, vehicle.getBlockX(), vehicle.getBlockZ()));
    }

    /** The land as far as the game has it, for {@link com.conasg.modernwarfare.core.vehicle.GroundAhead}. */
    static DoubleBinaryOperator land(VehicleEntity vehicle) {
        Level level = vehicle.level();
        return (x, z) -> {
            int bx = (int) Math.floor(x);
            int bz = (int) Math.floor(z);
            return level.hasChunk(bx >> 4, bz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) : Double.NaN;
        };
    }

    /** How far it leans, in degrees. Positive is to the left, so the horizon seems to tip the other way. */
    static double bank(VehicleState now) {
        Vec3 left = now.rotation().rotate(new Vec3(1, 0, 0));
        return -Math.toDegrees(Math.asin(Math.clamp(left.y(), -1, 1)));
    }

    public static void draw(GuiGraphicsExtractor g, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null || !(player.getVehicle() instanceof VehicleEntity vehicle)
                || !vehicle.spec().flies() || !vehicle.isCrew(vehicle.seatOf(player)) || (vehicle.damage().isWreck() && vehicle.spec().wing().isEmpty())) {
            return;
        }
        VehicleState now = vehicle.state(partialTick);
        int x = g.guiWidth() / 2;
        int y = g.guiHeight() / 2;
        drawHeading(g, mc, now, x, Math.max(18, y - 86));

        double height = height(vehicle);
        String speed = String.valueOf(Math.round((vehicle.spec().wing().isPresent() ? now.velocity().length() : now.velocity().horizontalLength()) * 3.6));
        g.text(mc.font, speed, x - COLUMN - mc.font.width(speed), y - 4, GREEN);
        g.text(mc.font, "km/h", x - COLUMN - mc.font.width("km/h"), y + 7, DIM);
        g.text(mc.font, String.valueOf(Math.round(height)), x + COLUMN, y - 4, height < 8 && vehicle.isFlying() ? AMBER : GREEN);
        g.text(mc.font, "m", x + COLUMN, y + 7, DIM);

        // How fast it climbs or sinks, beside the height
        int bar = x + COLUMN - 9;
        g.fill(bar, y - TALL, bar + 1, y + TALL, DIM);
        g.fill(bar - 2, y, bar + 3, y + 1, DIM);
        double climb = Math.clamp(now.velocity().y() / FULL, -1, 1);
        int tip = (int) Math.round(y - climb * TALL);
        g.fill(bar - 1, Math.min(y, tip), bar + 2, Math.max(y, tip) + 1, now.velocity().y() < -8 ? AMBER : GREEN);

        double rotor = vehicle.rotorSpeed();
        if (vehicle.spec().wing().isPresent()) {
            PlaneHud.draw(g, mc, vehicle, now, x, y, height, partialTick);
            return;
        }
        String turns = Math.round(rotor * 100) + "%";
        g.text(mc.font, Component.translatable("gui.modern_warfare.flight.rotor", turns), x - COLUMN - 34, y + TALL - 8, rotor < 0.8 ? AMBER : DIM);
        ArmsHud.draw(g, player, vehicle, x - COLUMN - 104, x + COLUMN + 32, y - 26, partialTick);
        int line = ThreatHud.draw(g, mc, vehicle, x, y, y + 16, partialTick); // the game's own messages come lower down
        if (vehicle.isHoldingHover()) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.flight.holds"), x, line, GREEN);
            line += 11;
        }
        for (Component warning : warnings(vehicle, rotor)) {
            g.centeredText(mc.font, warning, x, line, RED);
            line += 11;
        }
    }

    private static void drawHeading(GuiGraphicsExtractor g, Minecraft mc, VehicleState now, int x, int y) {
        double heading = now.yawDegrees() + 180;
        int first = (int) Math.ceil((heading - SHOWN) / 15) * 15;
        for (int at = first; at <= heading + SHOWN; at += 15) {
            int place = (int) Math.round(x + (at - heading) * WIDE);
            int points = Math.floorMod(at, 360);
            g.fill(place, y, place + 1, y + (points % 45 == 0 ? 5 : 3), DIM);
            if (points % 45 == 0) {
                g.centeredText(mc.font, points % 90 == 0 ? List.of("N", "E", "S", "W").get(points / 90) : String.valueOf(points), place, y - 10, DIM);
            }
        }
        g.fill(x, y + 6, x + 1, y + 11, GREEN);
    }

    private static List<Component> warnings(VehicleEntity vehicle, double rotor) {
        List<Component> out = new ArrayList<>();
        if (vehicle.damage().isLost(PartSpec.Kind.ROTOR)) {
            out.add(Component.translatable("gui.modern_warfare.flight.no_rotor"));
        } else if (vehicle.damage().isLost(PartSpec.Kind.TAIL_ROTOR)) {
            out.add(Component.translatable("gui.modern_warfare.flight.no_tail"));
        }
        if (vehicle.isFlying() && GroundAhead.helicopter(vehicle.state(), land(vehicle)) == GroundAhead.PULL_UP) {
            out.addFirst(Component.translatable("gui.modern_warfare.plane.pull_up"));
        }
        if (vehicle.driverSeat() != null && !vehicle.isRunning()) {
            out.add(Component.translatable("gui.modern_warfare.flight.no_engine"));
        } else if (rotor < 0.95 && !vehicle.isFlying() && vehicle.isRunning()) {
            out.add(Component.translatable("gui.modern_warfare.flight.starting"));
        }
        return out;
    }
}
