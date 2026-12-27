package com.conasg.modernwarfare.mc.client.survey;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.map.MapTurn;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.survey.RoutePlan;
import com.conasg.modernwarfare.mc.client.map.TacticalMapRenderer;
import com.conasg.modernwarfare.mc.survey.SurveyPayloads;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/** The map that routes are drawn on: which part of the world it shows, and what is drawn over the land. */
public final class RouteMap {

    private static final double CLOSEST = 60;
    private static final double WIDEST = 4000;
    private static final int FLOWN = 0xFF3C6B54;
    private static final int NEAR_POINT = 6;
    private static final int MOST_LIGHTS = 14;

    public int x;
    public int y;
    public int w = 1;
    public int h = 1;
    double centreX;
    double centreZ;
    private double halfSpan = 450;

    double scale() {
        return Math.min(w, h) * 0.5 / halfSpan;
    }

    public boolean has(double cx, double cy) {
        return cx >= x && cx < x + w && cy >= y && cy < y + h;
    }

    Vec3 world(double cx, double cy) {
        return new Vec3(centreX + (cx - x - w * 0.5) / scale(), 0, centreZ + (cy - y - h * 0.5) / scale());
    }

    private int sx(double wx) {
        return (int) Math.round(x + w * 0.5 + (wx - centreX) * scale());
    }

    private int sy(double wz) {
        return (int) Math.round(y + h * 0.5 + (wz - centreZ) * scale());
    }

    public void centre(Vec3 at) {
        centreX = at.x();
        centreZ = at.z();
    }

    /** Shows all of a line. */
    public void fit(List<Vec3> line) {
        double x0 = line.stream().mapToDouble(Vec3::x).min().orElse(centreX);
        double x1 = line.stream().mapToDouble(Vec3::x).max().orElse(centreX);
        double z0 = line.stream().mapToDouble(Vec3::z).min().orElse(centreZ);
        double z1 = line.stream().mapToDouble(Vec3::z).max().orElse(centreZ);
        centreX = (x0 + x1) / 2;
        centreZ = (z0 + z1) / 2;
        double shape = Math.min(w, h);
        halfSpan = Math.clamp(Math.max((x1 - x0) * shape / w, (z1 - z0) * shape / h) * 0.6, 220, WIDEST);
    }

    public void zoom(double by, double cx, double cy) {
        Vec3 under = world(cx, cy);
        halfSpan = Math.clamp(halfSpan * by, CLOSEST, WIDEST);
        Vec3 now = world(cx, cy);
        centreX += under.x() - now.x();
        centreZ += under.z() - now.z();
    }

    public void pan(double dx, double dy) {
        centreX -= dx / scale();
        centreZ -= dy / scale();
    }

    /** Which of a route's points is under the pointer, or -1. */
    int pointAt(List<Vec3> points, double cx, double cy) {
        for (int i = points.size() - 1; i >= 0; i--) {
            if (Math.hypot(sx(points.get(i).x()) - cx, sy(points.get(i).z()) - cy) <= NEAR_POINT) {
                return i;
            }
        }
        return -1;
    }

    /** Between which two points the pointer lies on the route's sides, as the place to put a new one, or -1. */
    int sideAt(Route route, double cx, double cy) {
        List<Vec3> points = route.points();
        Vec3 at = world(cx, cy);
        boolean closed = route.shape() == Route.Shape.LOOP || route.shape() == Route.Shape.AREA;
        for (int i = 0; i + 1 < points.size() + (closed && points.size() > 2 ? 1 : 0); i++) {
            if (Route.fromSegment(at, points.get(i), points.get((i + 1) % points.size())) * scale() <= NEAR_POINT - 1) {
                return i + 1;
            }
        }
        return -1;
    }

    /** The land and everything the team knows about it. */
    public void land(CrtCanvas c, String team, String dimension, long now, double clock, @Nullable UUID chosen, boolean marksCanBeClicked) {
        c.fillRect(x, y, w, h, 0xFF040A07);
        TacticalMapRenderer.renderBaseAndOverlays(c, new TacticalMapRenderer.ViewParams(x, y, w, h, centreX, centreZ, scale(), MapTurn.up(0), team, dimension, now,
                halfSpan < 500, false, true, true, chosen, marksCanBeClicked, false), clock);
    }

    /** The line it will fly, with what it has flown already drawn fainter. */
    void line(CrtCanvas c, RoutePlan plan, int colour, double flown, double clock) {
        List<Vec3> line = plan.line();
        double along = 0;
        for (int i = 1; i < line.size(); i++) {
            Vec3 a = line.get(i - 1);
            Vec3 b = line.get(i);
            along += a.distance(b);
            boolean way = along < plan.start() || along > plan.end();
            int shade = along < flown ? FLOWN : colour;
            if (way && along >= flown) {
                if (i % 3 != 0) {
                    c.drawLine(sx(a.x()), sy(a.z()), sx(b.x()), sy(b.z()), shade);
                }
            } else {
                c.drawThickLine(sx(a.x()), sy(a.z()), sx(b.x()), sy(b.z()), shade);
            }
        }
        // Lights run along it, to show which way round it goes
        double apart = Math.max(Math.max(120, 70 / scale()), plan.length() / MOST_LIGHTS);
        for (double s = flown + clock * 2.2 / scale() % apart; s < plan.length(); s += apart) {
            Vec3 at = plan.at(s);
            c.fillRect(sx(at.x()) - 1, sy(at.z()) - 1, 3, 3, WHITE);
        }
    }

    /** What the operator has put down: the points, and faintly how they belong together. */
    void points(CrtCanvas c, Route route, int hovered) {
        List<Vec3> points = route.points();
        if (route.shape() == Route.Shape.AREA && points.size() > 1) {
            for (int i = 0; i < points.size(); i++) {
                Vec3 a = points.get(i);
                Vec3 b = points.get((i + 1) % points.size());
                c.drawDashedLine(sx(a.x()), sy(a.z()), sx(b.x()), sy(b.z()), 3, CYAN);
            }
        }
        for (int i = 0; i < points.size(); i++) {
            int px = sx(points.get(i).x());
            int py = sy(points.get(i).z());
            boolean spot = route.shape() == Route.Shape.WATCH && i == points.size() - 1;
            c.fillRect(px - 2, py - 2, 5, 5, i == hovered ? WHITE : 0xFF0A2430);
            c.drawRect(px - 3, py - 3, 7, 7, spot ? AMBER : CYAN);
            if (spot) {
                c.drawCross(px, py, 6, AMBER);
            }
        }
    }

    void drawn(CrtCanvas c, List<Vec3> trail) {
        for (int i = 1; i < trail.size(); i++) {
            c.drawLine(sx(trail.get(i - 1).x()), sy(trail.get(i - 1).z()), sx(trail.get(i).x()), sy(trail.get(i).z()), CYAN);
        }
    }

    public void home(CrtCanvas c, double wx, double wz) {
        int px = sx(wx);
        int py = sy(wz);
        c.fillRect(px - 4, py - 4, 9, 9, 0xFF0A2430);
        c.drawRect(px - 4, py - 4, 9, 9, GREEN);
        c.drawVLine(px - 1, py - 2, 5, WHITE);
        c.drawVLine(px + 2, py - 2, 5, WHITE);
        c.drawHLine(px - 1, py, 4, WHITE);
    }

    /** The drone, as an arrow the way it flies. Where nobody hears it now this is only where it was last. */
    void drone(CrtCanvas c, SurveyPayloads.Drone drone) {
        drone(c, drone.at(), drone.heading(), drone.signal() > 0, drone.watched());
    }

    public void drone(CrtCanvas c, net.minecraft.world.phys.Vec3 where, double heading, boolean linked, Optional<net.minecraft.world.phys.Vec3> watched) {
        int px = sx(where.x);
        int py = sy(where.z);
        double way = Math.toRadians(heading);
        double fx = -Math.sin(way);
        double fz = Math.cos(way);
        int colour = linked ? WHITE : AMBER;
        c.fillCircle(px, py, 5, 0xC0040A07);
        c.drawThickLine((int) Math.round(px - fx * 5), (int) Math.round(py - fz * 5), (int) Math.round(px + fx * 6), (int) Math.round(py + fz * 6), colour);
        c.drawThickLine((int) Math.round(px + fz * 6), (int) Math.round(py - fx * 6), (int) Math.round(px - fz * 6), (int) Math.round(py + fx * 6), colour);
        watched.ifPresent(at -> {
            c.drawDashedLine(px, py, sx(at.x), sy(at.z), 3, 0xFF5E7E8C);
            c.drawCross(sx(at.x), sy(at.z), 3, CYAN);
        });
        if (!linked) {
            c.drawText(px + 8, py - 3, "LAST HEARD", AMBER, 1);
        }
    }
}
