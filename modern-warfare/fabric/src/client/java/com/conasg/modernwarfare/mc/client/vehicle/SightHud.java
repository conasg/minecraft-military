package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.FlakAim;
import com.conasg.modernwarfare.core.vehicle.FlakControl;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.TowFlight;
import com.conasg.modernwarfare.core.vehicle.TowLauncher;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.SightMarks;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** What the gunner and commander read in the sight: the cross, where the gun really points, the range and the shells left. */
public final class SightHud {

    private static final Identifier MASK = ModernWarfare.id("textures/gui/gunner_sight.png");
    private static final int GREEN = 0xFF7DFF8C;
    private static final int DIM = 0xB0559C5F;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5A46;
    private static final int BLACK = 0xFF000000;
    private static final int MASK_SIZE = 512;
    /** The round opening is a little taller than the screen, so only the corners go dark. */
    private static final double MASK_SHARE = 1.36;
    /** From its middle to its edge, as a share of the screen's height. */
    private static final double OPENING = 0.65;
    private static final int COLUMN = 56;
    private static final int GIVEN_TICKS = 50;
    private static final int LOW = 15;
    private static final int LOW_BELT = 100;
    /** How near the gun must be to the cross to count as on it, in degrees. */
    private static final double ON = 0.25;

    /** Things the radar sees out of view are dots on a ring this wide, as a share of the screen's height. */
    private static final double CONTACTS = 0.34;
    /** How near the guns must point to where a target will be: half as wide as that is, in blocks, but at least this angle. */
    private static final double HALF_AS_WIDE = 1.5;
    private static final double CLOSE = Math.toRadians(0.4);

    /** Half as wide as the bar that shows how far the next round is in. */
    private static final int BAR = 30;

    private SightHud() {
    }

    /** Returns true if it took over the screen this frame. */
    public static boolean extractIfActive(GuiGraphicsExtractor g, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        VehicleTurret turret = GunnerSight.turret();
        VehicleEntity vehicle = GunnerSight.vehicle();
        LocalPlayer player = mc.player;
        if (turret == null || vehicle == null || player == null) {
            return false;
        }
        int w = g.guiWidth();
        int h = g.guiHeight();
        drawMask(g, w, h);
        drawCross(g, w / 2, h / 2);
        // The missile goes to the cross by itself, wherever the gun points
        double off = GunnerSight.kind() == ShellKind.MISSILE ? 0 : drawGun(g, mc, turret, player, w, h, partialTick);
        if (turret.spec().radar().isPresent()) {
            drawAircraft(g, mc, turret, vehicle, w, h, partialTick);
        }
        drawText(g, mc, turret, vehicle, w, h, off, partialTick);
        drawHeading(g, turret, w / 2, h - 34, partialTick);
        VehicleKeys.draw(g);
        return true;
    }

    private static void drawMask(GuiGraphicsExtractor g, int w, int h) {
        int size = (int) Math.round(Math.max(h * MASK_SHARE, 1));
        int x = (w - size) / 2;
        int y = (h - size) / 2;
        g.blit(RenderPipelines.GUI_TEXTURED, MASK, x, y, 0f, 0f, size, size, MASK_SIZE, MASK_SIZE, MASK_SIZE, MASK_SIZE);
        if (x > 0) {
            g.fill(0, 0, x, h, BLACK);
            g.fill(x + size, 0, w, h, BLACK);
        }
    }

    private static void drawCross(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 60, y, x - 9, y + 1, GREEN);
        g.fill(x + 10, y, x + 61, y + 1, GREEN);
        g.fill(x, y + 10, x + 1, y + 46, GREEN);
        g.fill(x, y - 24, x + 1, y - 9, GREEN);
        for (int i = 1; i <= 3; i++) {
            g.fill(x - 10 - i * 12, y - 2, x - 9 - i * 12, y + 3, GREEN);
            g.fill(x + 10 + i * 12, y - 2, x + 11 + i * 12, y + 3, GREEN);
            g.fill(x - 2, y + 8 + i * 9, x + 3, y + 9 + i * 9, GREEN);
        }
        g.fill(x, y, x + 1, y + 1, GREEN);
    }

    /**
     * Marks where a shell fired now would go.
     *
     * @return how far that is from the cross, in degrees
     */
    private static double drawGun(GuiGraphicsExtractor g, Minecraft mc, VehicleTurret turret, LocalPlayer player,
                                  int w, int h, float partialTick) {
        Vec3 way = turret.landing(partialTick).sub(turret.sight(partialTick));
        Vec3 look = GunnerSight.look(player);
        Vec3 right = look.cross(Vec3.UP).normalize();
        Vec3 up = right.cross(look);
        double ahead = way.dot(look);
        double off = Math.toDegrees(Math.acos(Math.clamp(ahead / way.length(), -1.0, 1.0)));
        if (ahead <= 0) {
            return off;
        }
        double scale = h / 2.0 / Math.tan(Math.toRadians(mc.gameRenderer.mainCamera().getFov()) / 2);
        double edge = h * 0.42;
        double dx = way.dot(right) / ahead * scale;
        double dy = -way.dot(up) / ahead * scale;
        double out = Math.hypot(dx, dy);
        if (out > edge) {
            dx *= edge / out;
            dy *= edge / out;
        }
        int x = w / 2 + (int) Math.round(dx);
        int y = h / 2 + (int) Math.round(dy);
        int colour = off < ON ? GREEN : AMBER;
        for (int side = -1; side <= 1; side += 2) {
            g.fill(x + side * 6, y - 3, x + side * 6 + 1, y + 4, colour);
            g.fill(x + side * 6 - (side > 0 ? 2 : 0), y - 3, x + side * 6 + (side > 0 ? 1 : 3), y - 2, colour);
            g.fill(x + side * 6 - (side > 0 ? 2 : 0), y + 3, x + side * 6 + (side > 0 ? 1 : 3), y + 4, colour);
        }
        return off;
    }

    /** What the radar sees, and for the one the gunner is after a ring that far ahead of it as the guns must point. */
    private static void drawAircraft(GuiGraphicsExtractor g, Minecraft mc, VehicleTurret turret, VehicleEntity vehicle, int w, int h, float partialTick) {
        SensorHud.drawInSight(g, mc, vehicle, w / 2, h / 2, (int) (h * CONTACTS), partialTick);
        LocalPlayer player = mc.player;
        Vec3 eye = turret.sight(partialTick);
        if (player == null || turret.gun().rounds(GunnerSight.kind()) == 0) {
            return;
        }
        boolean hold = FlakAim.endangers(GunnerSight.kind(), eye, turret.direction(partialTick), SensorHud.targets(vehicle, true, partialTick));
        if (hold && !GunnerSight.isWatching()) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.friend"), w / 2, h / 2 - 42, RED);
        }
        FlakControl flak = turret.flak();
        var hostiles = SensorHud.targets(vehicle, false, partialTick);
        FlakAim.Target target = null;
        if (flak != null && flak.targetId() != FlakControl.NO_TARGET) {
            for (FlakAim.Target one : hostiles) {
                if (one.id() == flak.targetId()) {
                    target = one;
                    break;
                }
            }
        }
        if (target == null) {
            target = FlakAim.wanted(GunnerSight.kind(), eye, GunnerSight.look(player), hostiles).orElse(null);
        }
        if (target == null) {
            if (flak != null && flak.mode() != FlakControl.Mode.MANUAL && !GunnerSight.isWatching()) {
                drawFlakStatus(g, mc, flak, w / 2, h / 2 - 42);
            }
            return;
        }
        Vec3 lead = FlakAim.lead(GunnerSight.kind(), eye, target).way();
        double wide = Math.max(CLOSE, Math.atan(HALF_AS_WIDE / target.at().sub(eye).length()));
        boolean there = lead.dot(turret.direction(partialTick)) > Math.cos(wide);
        int colour = there && !hold ? GREEN : AMBER;
        SightMarks.Spot ring = SightMarks.spot(g, eye.add(lead.scale(1000)));
        SightMarks.Spot at = SightMarks.spot(g, target.at());
        if (flak != null && target.id() == flak.targetId() && at != null) {
            int lockCol = flak.status() == FlakControl.Status.IN_RANGE ? GREEN : RED;
            g.outline(at.x() - 9, at.y() - 9, 19, 19, lockCol);
        }
        if (ring != null) {
            for (int i = 0; i < 24; i++) {
                int px = ring.x() + (int) Math.round(8 * Math.sin(i * Math.PI / 12));
                int py = ring.y() + (int) Math.round(8 * Math.cos(i * Math.PI / 12));
                g.fill(px, py, px + 1, py + 1, colour);
            }
            if (at != null) {
                ArmsHud.dots(g, at, ring, colour);
            }
        }
        if (!hold && !GunnerSight.isWatching()) {
            if (flak != null && flak.mode() != FlakControl.Mode.MANUAL) {
                drawFlakStatus(g, mc, flak, w / 2, h / 2 - 42);
            } else {
                g.centeredText(mc.font, Component.translatable(there ? "gui.modern_warfare.arms.on_lead" : "gui.modern_warfare.sight.lead"), w / 2, h / 2 - 42, colour);
            }
        }
    }

    private static void drawFlakStatus(GuiGraphicsExtractor g, Minecraft mc, FlakControl flak, int x, int y) {
        FlakControl.Status status = flak.status();
        int colour = switch (status) {
            case IN_RANGE -> GREEN;
            case HOLD_FIRE, NO_FLAK -> RED;
            case SLEWING, LOCKING, OUT_OF_RANGE, BLOCKED -> AMBER;
            default -> DIM;
        };
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.flak.status." + status.name().toLowerCase(java.util.Locale.ROOT)), x, y, colour);
    }

    private static void drawText(GuiGraphicsExtractor g, Minecraft mc, VehicleTurret turret, VehicleEntity vehicle,
                                 int w, int h, double off, float partialTick) {
        // Beside the opening if the screen is wide enough, else just inside it
        int beside = w / 2 - (int) (h * OPENING) - COLUMN;
        int left = beside >= 0 ? beside : Math.max(6, w / 2 - (int) (h * OPENING) + 8);
        int right = w - left;
        boolean measured = turret.range() < VehicleTurret.FURTHEST;
        Component range = measured
                ? Component.translatable("gui.modern_warfare.sight.range", String.format("%03d", Math.round(turret.range())))
                : Component.translatable("gui.modern_warfare.sight.no_range");
        g.centeredText(mc.font, range, w / 2, h / 2 + 54, GREEN);

        int y = h / 2 - 14;
        for (ShellKind kind : turret.spec().choices()) {
            boolean chosen = kind == GunnerSight.kind();
            int rounds = turret.gun().rounds(kind);
            Component line = Component.translatable("gui.modern_warfare.sight."
                    + kind.name().toLowerCase(java.util.Locale.ROOT), rounds);
            int colour = rounds == 0 ? RED : !chosen ? DIM : rounds <= low(turret, kind) ? AMBER : GREEN;
            if (chosen) {
                g.fill(left, y + 1, left + 2, y + 7, colour);
            }
            g.text(mc.font, line, left + 6, y, colour, true);
            y += 12;
        }
        if (turret.spec().room(ShellKind.BULLET) > 0) {
            int bullets = turret.gun().rounds(ShellKind.BULLET);
            g.text(mc.font, Component.translatable("gui.modern_warfare.sight.bullet", bullets), left + 6, y,
                    bullets == 0 ? RED : bullets <= LOW_BELT ? AMBER : GREEN, true);
        }

        Component zoom = Component.translatable("gui.modern_warfare.sight.zoom", (int) GunnerSight.magnification());
        g.text(mc.font, zoom, right - mc.font.width(zoom), h / 2 - 14, GREEN, true);
        Component view = Component.translatable(GunnerSight.isThermal()
                ? "gui.modern_warfare.sight.thermal" : "gui.modern_warfare.sight.day");
        g.text(mc.font, view, right - mc.font.width(view), h / 2 - 2, GREEN, true);
        double health = vehicle.damage().health();
        Component hull = Component.translatable("gui.modern_warfare.sight.hull", (int) Math.ceil(health * 100));
        g.text(mc.font, hull, right - mc.font.width(hull), h / 2 + 10,
                vehicle.damage().condition() == VehicleDamage.Condition.WORKING ? GREEN : health > 0.3 ? AMBER : RED, true);

        if (turret.spec().radar().isPresent()) {
            boolean on = vehicle.isRadarOn();
            Component radar = Component.translatable(!on ? "gui.modern_warfare.air.radar_off" : turret.mast().isUp() ? "gui.modern_warfare.air.radar_on" : "gui.modern_warfare.sight.radar_rising");
            g.text(mc.font, radar, right - mc.font.width(radar), h / 2 + 22, on ? AMBER : DIM, true);
            FlakControl flak = turret.flak();
            if (flak != null) {
                Component mode = Component.translatable("gui.modern_warfare.flak.mode", flak.mode().name());
                int modeCol = flak.mode() == FlakControl.Mode.AUTO ? AMBER : flak.mode() == FlakControl.Mode.TRACK ? GREEN : DIM;
                g.text(mc.font, mode, right - mc.font.width(mode), h / 2 + 34, modeCol, true);
                if (flak.mode() == FlakControl.Mode.TRACK) {
                    Component burst = Component.translatable("gui.modern_warfare.flak.burst", flak.burst().name());
                    g.text(mc.font, burst, right - mc.font.width(burst), h / 2 + 46, GREEN, true);
                }
            }
        }

        if (GunnerSight.kind() == ShellKind.MISSILE) {
            drawMissile(g, mc, turret, w / 2, h / 2 - 42);
        } else if (turret.gun().rounds(GunnerSight.kind()) == 0) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.empty"), w / 2, h / 2 - 42, RED);
        } else if (turret.spec().loader().isPresent() && (off <= 1 || turret.loaded(1.0f) < 1)) {
            drawLoading(g, mc, turret, w / 2, h / 2 - 46, partialTick);
        } else if (off > 1 && turret.effort() < 0.05) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.stop"), w / 2, h / 2 - 42, AMBER);
        }
        boolean commands = mc.player != null && vehicle.seatOf(mc.player) == turret.spec().commander();
        if (GunnerSight.isWatching()) {
            g.centeredText(mc.font, Component.translatable(commands
                    ? "gui.modern_warfare.sight.gunner_has_it" : "gui.modern_warfare.sight.commander_has_it"), w / 2, h / 2 - 56, AMBER);
            if (commands) {
                g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.take_hint",
                        mc.options.keyAttack.getTranslatedKeyMessage()), w / 2, h / 6, GREEN);
            }
        } else if (GunnerSight.sinceGiven() < GIVEN_TICKS) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.you_have_it"), w / 2, h / 2 - 56, GREEN);
        }
    }

    /** How few are left before the number turns amber. */
    private static int low(VehicleTurret turret, ShellKind kind) {
        return Math.clamp(turret.spec().room(kind) / 5, 1, LOW);
    }

    /** How far the next round is in, for a gun that is loaded by hand. */
    static void drawLoading(GuiGraphicsExtractor g, Minecraft mc, VehicleTurret turret, int x, int y, float partialTick) {
        double loaded = turret.loaded(partialTick);
        boolean ready = loaded >= 1;
        String kind = "gui.modern_warfare.sight.round_" + turret.gun().chosen().name().toLowerCase(java.util.Locale.ROOT);
        g.centeredText(mc.font, Component.translatable(ready ? "gui.modern_warfare.sight.loaded" : "gui.modern_warfare.sight.loading",
                Component.translatable(kind)), x, y, ready ? GREEN : AMBER);
        if (!ready) {
            g.outline(x - BAR - 1, y + 11, 2 * BAR + 2, 5, DIM);
            g.fill(x - BAR, y + 12, x - BAR + (int) Math.round(2 * BAR * loaded), y + 15, AMBER);
        }
    }

    /** What the missile launcher is doing, and what the gunner should. */
    private static void drawMissile(GuiGraphicsExtractor g, Minecraft mc, VehicleTurret turret, int x, int y) {
        TowLauncher.Snag snag = turret.towSnag();
        String line;
        int colour = AMBER;
        if (turret.wire() == VehicleTurret.Wire.CUT) {
            line = "cut";
            colour = RED;
        } else {
            switch (snag) {
                case FLYING -> line = "flying";
                case EMPTY -> {
                    line = "empty";
                    colour = RED;
                }
                case MOVING -> line = "moving";
                case SWINGING -> line = "swinging";
                default -> {
                    boolean near = turret.range() < TowFlight.ARMS_AFTER;
                    line = near ? "near" : "ready";
                    colour = near ? AMBER : GREEN;
                }
            }
        }
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.tow_" + line), x, y, colour);
    }

    /** The vehicle from above, nose up, with the gun as a line. */
    private static void drawHeading(GuiGraphicsExtractor g, VehicleTurret turret, int x, int y, float partialTick) {
        g.outline(x - 6, y - 11, 13, 22, DIM);
        g.fill(x - 3, y - 10, x + 4, y - 9, GREEN);
        double turn = Math.toRadians(turret.turn(partialTick));
        for (int i = 0; i < 17; i++) {
            int px = x - (int) Math.round(Math.sin(turn) * i);
            int py = y - (int) Math.round(Math.cos(turn) * i);
            g.fill(px, py, px + 1, py + 1, GREEN);
        }
        g.fill(x - 2, y - 2, x + 3, y + 3, GREEN);
    }
}
