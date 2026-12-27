package com.conasg.modernwarfare.mc.client.survey;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.WallDisplayCache;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.survey.RoutePlan;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.survey.DroneTerminalBlockEntity;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * What a Recon Drone Monitor has on the wall for everybody in the room: the map with the drone's route, or, over the
 * picture from its camera, its readings and a small map.
 */
public final class DroneWallPicture {

    public static final WallDisplayCache<DroneTerminalBlockEntity, DroneWallPicture> CACHE =
            new WallDisplayCache<>("modern_warfare", "recon", 100L, 10_000L, 160, 240, 640, 480, DroneWallPicture::new, s -> false, (c, terminal, s, clock) -> s.draw(c, terminal, clock));

    private static final int HEADER = 14;
    private static final int SIDE = 132;
    private static final int STRIP = 47;
    private static final int WIDE = 380;
    private static final int LIVE = 0xFFE8EEE8;
    private static final int BEHIND_TEXT = 0xFF0A0D0B;

    private RouteMap map = new RouteMap();
    @Nullable
    private Route planned;
    private Vec3 plannedFrom = Vec3.ZERO;
    @Nullable
    private RoutePlan plan;

    private void draw(CrtCanvas c, DroneTerminalBlockEntity terminal, double clock) {
        int w = c.width();
        int h = c.height();
        SurveyPayloads.Shows shows = terminal.heard();
        Level level = terminal.getLevel();
        if (terminal.isDisrupted()) {
            c.drawEmpBlackout("NO SIGNAL");
        } else if (!terminal.isPowered()) {
            c.drawPowerBlackout();
        } else if (shows == null || level == null) {
            c.beginFrame(BG_DARK);
        } else {
            SurveyPayloads.Pad pad = pad(shows);
            SurveyPayloads.Drone drone = pad == null ? null : pad.drone().orElse(null);
            plan(shows, pad, drone);
            if (shows.picture() && drone != null) {
                c.beginFrame(0);
                drawOverPicture(c, w, h, level, pad, drone, clock);
            } else {
                c.beginFrame(BG_DARK);
                drawBoard(c, w, h, level, shows, pad, drone, clock);
                c.applyScanlines();
            }
        }
    }

    @Nullable
    static SurveyPayloads.Pad pad(SurveyPayloads.Shows shows) {
        return shows.pads().stream().filter(p -> shows.shown().filter(p.at()::equals).isPresent()).findFirst()
                .orElse(shows.pads().isEmpty() ? null : shows.pads().getFirst());
    }

    /** The route it is flying, or else the last one that was flown from here. */
    private void plan(SurveyPayloads.Shows shows, @Nullable SurveyPayloads.Pad pad, @Nullable SurveyPayloads.Drone drone) {
        Route route = drone != null && drone.isAway() ? drone.route().orElse(null) : shows.last().orElse(null);
        Vec3 home = Conv.core(drone != null ? drone.home() : net.minecraft.world.phys.Vec3.atCenterOf(pad != null ? pad.at() : shows.terminal()));
        if (route == null) {
            plan = null;
        } else if (plan == null || !route.equals(planned) || home.distance(plannedFrom) > 1) {
            plan = RoutePlan.of(route, home, Vehicles.VBAT);
        }
        planned = route;
        plannedFrom = home;
    }

    private void drawMap(CrtCanvas c, int x, int y, int w, int h, Level level, @Nullable SurveyPayloads.Drone drone, boolean followsDrone, double clock) {
        boolean away = drone != null && drone.isAway();
        RoutePlan line = plan;
        if (map.w != w || map.h != h) {
            map = new RouteMap();
        }
        map.x = x;
        map.y = y;
        map.w = w;
        map.h = h;
        if (followsDrone && away) {
            map.centre(Conv.core(drone.at()));
        } else {
            map.centre(plannedFrom);
            List<Vec3> all = new ArrayList<>(line == null ? List.of() : line.line());
            if (away) {
                all.add(plannedFrom);
                all.add(Conv.core(drone.at()));
            }
            if (!all.isEmpty()) {
                map.fit(all);
            }
        }
        c.setClip(x, y, w, h);
        map.land(c, ClientTeamState.teamId(), level.dimension().identifier().toString(), level.getGameTime(), clock, null, false);
        if (line != null) {
            map.line(c, line, away ? GREEN : GREEN_DIM, !away ? 0 : drone.finished() ? Double.MAX_VALUE : drone.along(), clock);
        }
        map.home(c, plannedFrom.x(), plannedFrom.z());
        if (away) {
            map.drone(c, drone);
        }
        c.clearClip();
        c.drawRect(x, y, w, h, BORDER_DIM);
    }

    private void drawBoard(CrtCanvas c, int w, int h, Level level, SurveyPayloads.Shows shows, @Nullable SurveyPayloads.Pad pad, @Nullable SurveyPayloads.Drone drone, double clock) {
        c.fillRect(0, 0, w, HEADER, BG_HEADER);
        c.drawText(6, 4, "RECON DRONES", GREEN, 1);
        if (pad == null) {
            c.drawCenteredText(w / 2, h / 2 - 8, "NO PAD", AMBER, 1);
            c.drawCenteredText(w / 2, h / 2 + 5, "CABLE A LANDING PAD TO THIS SCREEN", MUTED, 1);
            return;
        }
        c.drawRightText(w - 6, 4, pad.name(), CYAN, 1);
        boolean wide = w >= WIDE;
        int mapW = wide ? w - SIDE - 11 : w - 8;
        int mapH = wide ? h - HEADER - 7 : h - HEADER - STRIP - 9;
        drawMap(c, 4, HEADER + 3, mapW, mapH, level, drone, false, clock);
        int x = wide ? mapW + 7 : 4;
        int y = wide ? HEADER + 3 : HEADER + mapH + 6;
        int bw = wide ? SIDE : w - 8;
        int bh = wide ? mapH : STRIP;
        c.fillRect(x, y, bw, bh, BG_PANEL);
        c.drawRect(x, y, bw, bh, BORDER_DIM);
        int bottom = y + bh;
        int px = x + 6;
        int pw = bw - 12;
        int py = drawDrone(c, pad, drone, px, pw, y + 6);
        if (wide && plan != null && drone != null) {
            int seconds = (int) plan.seconds(Vehicles.VBAT.fan().orElseThrow());
            py = DroneTerminalScreen.row(c, px, pw, py + 6, drone.isAway() ? "ROUTE" : "LAST ROUTE", String.format(Locale.ROOT, "%.1f km", plan.length() / 1000), WHITE);
            py = DroneTerminalScreen.row(c, px, pw, py, "TAKES", String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60), WHITE);
        }
        if (wide && shows.pads().size() > 1) {
            py += 8;
            for (SurveyPayloads.Pad other : shows.pads()) {
                if (other != pad && py + 20 < bottom) {
                    SurveyPayloads.Drone its = other.drone().orElse(null);
                    c.drawText(px, py, other.name(), CYAN, 1);
                    c.drawText(px, py + 10, DroneTerminalScreen.status(other, its), DroneTerminalScreen.statusColour(other, its), 1);
                    py += 24;
                }
            }
        }
    }

    private static int drawDrone(CrtCanvas c, SurveyPayloads.Pad pad, @Nullable SurveyPayloads.Drone drone, int px, int pw, int top) {
        c.drawText(px, top, DroneTerminalScreen.status(pad, drone), DroneTerminalScreen.statusColour(pad, drone), 1);
        int py = top + 13;
        if (drone == null) {
            c.drawText(px, py, pad.bereaved() ? "IT DID NOT COME BACK" : "PUT A DRONE ON THE PAD", MUTED, 1);
            return py + 11;
        }
        double full = Vehicles.VBAT.fuel().litres();
        py = DroneTerminalScreen.row(c, px, pw, py, "FUEL", String.format(Locale.ROOT, "%.1f / %.0f L", drone.litres(), full), drone.litres() < full * RoutePlan.RESERVE * 1.5 ? RED : WHITE);
        if (drone.isAway()) {
            py = DroneTerminalScreen.row(c, px, pw, py, "SIGNAL", drone.signal() > 0 ? drone.signal() + "%" : "LOST " + drone.ago() + " s", drone.signal() > 0 ? WHITE : AMBER);
            return DroneTerminalScreen.row(c, px, pw, py, "FOUND", Integer.toString(drone.found()), WHITE);
        }
        return DroneTerminalScreen.row(c, px, pw, py, "PAD TANK", Math.round(pad.diesel()) + " L", pad.diesel() < 1 ? AMBER : WHITE);
    }

    private void drawOverPicture(CrtCanvas c, int w, int h, Level level, SurveyPayloads.Pad pad, SurveyPayloads.Drone drone, double clock) {
        int cx = w / 2;
        int cy = h / 2;
        for (int side = -1; side <= 1; side += 2) {
            c.drawHLine(cx + side * 12 - 5, cy, 11, LIVE);
            c.drawVLine(cx, cy + side * 12 - 5, 11, LIVE);
        }
        label(c, 6, 6, DroneTerminalScreen.status(pad, drone), LIVE, false);
        label(c, 6, 19, "HEIGHT " + Math.round(drone.at().y), LIVE, false);
        String fuel = String.format(Locale.ROOT, "FUEL %.1f L", drone.litres());
        label(c, w - 6, 6, fuel, drone.litres() < Vehicles.VBAT.fuel().litres() * 0.2 ? RED : LIVE, true);
        label(c, w - 6, 19, "SIGNAL " + drone.signal() + "%", drone.signal() < 25 ? AMBER : LIVE, true);
        int mw = Math.clamp(w / 4, 78, 200);
        int mh = Math.min(mw * 3 / 4, h / 3);
        drawMap(c, w - mw - 6, h - mh - 6, mw, mh, level, drone, true, clock);
        drone.watched().ifPresent(at -> label(c, 6, h - 14, String.format(Locale.ROOT, "%d, %d, %d", Math.round(at.x), Math.round(at.y), Math.round(at.z)), LIVE, false));
    }

    private static void label(CrtCanvas c, int x, int y, String text, int colour, boolean fromRight) {
        int left = fromRight ? x - text.length() * 6 : x;
        c.fillRect(left - 2, y - 2, text.length() * 6 + 3, 11, BEHIND_TEXT);
        c.drawText(left, y, text, colour, 1);
    }
}
