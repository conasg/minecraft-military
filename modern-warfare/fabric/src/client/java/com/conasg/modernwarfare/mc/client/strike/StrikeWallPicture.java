package com.conasg.modernwarfare.mc.client.strike;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.WallDisplayCache;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.survey.DroneTerminalScreen;
import com.conasg.modernwarfare.mc.client.survey.RouteMap;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.strike.StrikeMonitorBlockEntity;
import com.conasg.modernwarfare.mc.strike.StrikePayloads;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.AMBER;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.BG_DARK;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.BG_HEADER;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.BG_PANEL;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.BORDER_DIM;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.CYAN;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.GREEN;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.MUTED;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.RED;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.WHITE;

/** What a Combat Drone Monitor has on the wall: a map with its drones, or the readings over the picture from one. */
final class StrikeWallPicture {

    static final WallDisplayCache<StrikeMonitorBlockEntity, StrikeWallPicture> CACHE =
            new WallDisplayCache<>("modern_warfare", "combat_drones", 100L, 10_000L, 160, 240, 640, 480, StrikeWallPicture::new, s -> false, (c, monitor, s, clock) -> s.draw(c, monitor, clock));

    private static final int HEADER = 14;
    private static final int SIDE = 132;
    private static final int STRIP = 47;
    private static final int WIDE = 380;
    private static final int BEHIND_TEXT = 0xFF0A0D0B;

    private final RouteMap map = new RouteMap();

    private void draw(CrtCanvas c, StrikeMonitorBlockEntity monitor, double clock) {
        StrikePayloads.Shows shows = monitor.heard();
        Level level = monitor.getLevel();
        if (monitor.isDisrupted()) {
            c.drawEmpBlackout("NO SIGNAL");
        } else if (!monitor.isPowered()) {
            c.drawPowerBlackout();
        } else if (shows == null || level == null) {
            c.beginFrame(BG_DARK);
        } else {
            StrikePayloads.Drone drone = shown(shows);
            if (drone != null && shows.view() != StrikePayloads.View.MAP) {
                c.beginFrame(0);
                drawOverPicture(c, c.width(), c.height(), shows, drone);
            } else {
                c.beginFrame(BG_DARK);
                drawBoard(c, c.width(), c.height(), level, shows, clock);
                c.applyScanlines();
            }
        }
    }

    static StrikePayloads.@Nullable Drone shown(StrikePayloads.Shows shows) {
        return shows.drones().stream().filter(one -> one.id() == shows.shown()).findFirst().orElse(null);
    }

    /** The land with every drone on it. */
    static void drawMap(CrtCanvas c, RouteMap map, StrikePayloads.Shows shows, Level level, double clock) {
        c.setClip(map.x, map.y, map.w, map.h);
        map.land(c, ClientTeamState.teamId(), level.dimension().identifier().toString(), level.getGameTime(), clock, null, false);
        for (StrikePayloads.Drone one : shows.drones()) {
            if (one.isAway()) {
                map.home(c, one.home().x, one.home().z);
            }
            map.drone(c, one.at(), one.heading(), one.signal() > 0, one.watched());
        }
        c.clearClip();
        c.drawRect(map.x, map.y, map.w, map.h, BORDER_DIM);
    }

    static void fit(RouteMap map, StrikePayloads.Shows shows) {
        List<Vec3> all = new ArrayList<>();
        for (StrikePayloads.Drone one : shows.drones()) {
            all.add(Conv.core(one.at()));
            all.add(Conv.core(one.home()));
        }
        if (all.isEmpty()) {
            map.centre(Conv.core(net.minecraft.world.phys.Vec3.atCenterOf(shows.monitor())));
        } else {
            map.fit(all);
        }
    }

    private void drawBoard(CrtCanvas c, int w, int h, Level level, StrikePayloads.Shows shows, double clock) {
        c.fillRect(0, 0, w, HEADER, BG_HEADER);
        c.drawText(6, 4, "COMBAT DRONES", GREEN, 1);
        if (shows.drones().isEmpty()) {
            c.drawCenteredText(w / 2, h / 2 - 8, "NO DRONE", AMBER, 1);
            c.drawCenteredText(w / 2, h / 2 + 5, "PARK A COMBAT DRONE NEARBY", MUTED, 1);
            return;
        }
        boolean wide = w >= WIDE;
        map.x = 4;
        map.y = HEADER + 3;
        map.w = wide ? w - SIDE - 11 : w - 8;
        map.h = wide ? h - HEADER - 7 : h - HEADER - STRIP - 9;
        fit(map, shows);
        drawMap(c, map, shows, level, clock);
        int x = wide ? map.w + 7 : 4;
        int y = wide ? HEADER + 3 : HEADER + map.h + 6;
        int bw = wide ? SIDE : w - 8;
        int bh = wide ? map.h : STRIP;
        c.fillRect(x, y, bw, bh, BG_PANEL);
        c.drawRect(x, y, bw, bh, BORDER_DIM);
        int py = y + 6;
        for (int i = 0; i < shows.drones().size() && py + 36 < y + bh; i++) {
            StrikePayloads.Drone one = shows.drones().get(i);
            c.drawText(x + 6, py, "DRONE " + (i + 1), CYAN, 1);
            c.drawRightText(x + bw - 6, py, DroneText.status(one), DroneText.colour(one), 1);
            py = DroneTerminalScreen.row(c, x + 6, bw - 12, py + 12, "FUEL", DroneText.fuel(one), one.low() && one.isAway() ? RED : WHITE);
            py = DroneTerminalScreen.row(c, x + 6, bw - 12, py, "BOMBS", Integer.toString(one.bombs()), WHITE) + 8;
        }
    }

    private static void drawOverPicture(CrtCanvas c, int w, int h, StrikePayloads.Shows shows, StrikePayloads.Drone drone) {
        int cx = w / 2;
        int cy = h / 2;
        if (shows.view() == StrikePayloads.View.CAMERA) {
            for (int side = -1; side <= 1; side += 2) {
                c.drawHLine(cx + side * 12 - 5, cy, 11, DroneText.LIVE);
                c.drawVLine(cx, cy + side * 12 - 5, 11, DroneText.LIVE);
            }
            drone.follows().ifPresent(name -> label(c, cx - name.length() * 3, cy + 22, name, DroneText.LIVE, false));
        }
        label(c, 6, 6, DroneText.status(drone), DroneText.LIVE, false);
        label(c, 6, 19, "HEIGHT " + DroneText.height(drone), DroneText.LIVE, false);
        label(c, w - 6, 6, "FUEL " + Math.round(drone.litres()) + " L", drone.low() ? RED : DroneText.LIVE, true);
        label(c, w - 6, 19, "BOMBS " + drone.bombs(), DroneText.LIVE, true);
        label(c, w - 6, 32, "SIGNAL " + drone.signal() + "%", drone.signal() < 25 ? AMBER : DroneText.LIVE, true);
    }

    private static void label(CrtCanvas c, int x, int y, String text, int colour, boolean fromRight) {
        int left = fromRight ? x - text.length() * 6 : x;
        c.fillRect(left - 2, y - 2, text.length() * 6 + 3, 11, BEHIND_TEXT);
        c.drawText(left, y, text, colour, 1);
    }
}
