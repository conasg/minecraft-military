package com.conasg.modernwarfare.core.survey;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.FanSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The line a drone will really fly for a {@link Route}: from home, along smooth bends that it can follow, and home again,
 * with what that takes. The map shows exactly this.
 *
 * @param line   close together, on the map only
 * @param length in blocks
 * @param start  how far along it the route itself starts, after the way there
 * @param end    and where it is done and the way home begins
 * @param down   blocks it flies in circles over its pad to come down from high up, which are not part of the line
 * @param litres of fuel for all of it, with taking off and landing
 */
public record RoutePlan(List<Vec3> line, double length, double start, double end, double down, double litres) {

    /** How far apart the points of the line are. */
    private static final double STEP = 6;
    /** A little wider than the drone can turn, so that wind and hills leave it something to spare. */
    private static final double EASY = 1.35;
    /** The cosine of the angle beyond which a corner becomes a half circle. */
    private static final double SHARP = -0.7;
    /** Litres kept for the unexpected, as a share of a full tank. */
    public static final double RESERVE = 0.12;
    /** Rising, tipping over, standing up again and landing take about as much as this many seconds on the fan. */
    private static final double HANGS_FOR = 27;
    /** From higher than this it has to circle its pad to come down, at about so many blocks along for each one down. */
    private static final double COMES_DOWN_FROM = 90;
    private static final double GLIDES = 5;
    /** Litres for each block it climbs, on top of what flying takes. */
    private static final double CLIMBING = 0.003;

    public RoutePlan {
        line = List.copyOf(line);
    }

    public static RoutePlan of(Route route, Vec3 home, VehicleSpec drone) {
        FanSpec fan = drone.fan().orElseThrow();
        Vec3 base = home.withY(0);
        if (!route.isFinished()) {
            return new RoutePlan(List.of(base), 0, 0, 0, 0, 0);
        }
        double radius = fan.tightest() * EASY;
        List<Vec3> body = new ArrayList<>();
        for (Vec3 p : route.points()) {
            body.add(p.withY(0));
        }
        switch (route.shape()) {
            case PATH -> {
            }
            case LOOP -> {
                List<Vec3> round = List.copyOf(body);
                for (int i = 1; i < route.laps(); i++) {
                    body.addAll(round);
                }
                body.add(round.getFirst());
            }
            case AREA -> body = Route.lanes(body, route.height().sees() * 1.8, base);
            case WATCH -> {
                Vec3 middle = body.getLast();
                body.removeLast();
                double circles = route.height().circles();
                double around = 2 * Math.PI * circles;
                int rounds = Math.max(1, (int) Math.round(route.laps() * 60 * fan.cruise() / around));
                Vec3 from = body.isEmpty() ? base : body.getLast();
                double first = Math.atan2(from.z() - middle.z(), from.x() - middle.x());
                for (int i = 0; i <= rounds * 8; i++) {
                    double angle = first + i * Math.PI / 4;
                    body.add(middle.add(Math.cos(angle) * circles, 0, Math.sin(angle) * circles));
                }
            }
        }
        List<Vec3> corners = new ArrayList<>();
        corners.add(base);
        for (Vec3 p : body) {
            if (p.horizontalDistance(corners.getLast()) > 1) {
                corners.add(p);
            }
        }
        if (corners.size() == 1) {
            return new RoutePlan(List.of(base), 0, 0, 0, 0, 0);
        }
        corners.add(base);
        RoutePlan flat = smooth(turnAbout(corners, radius), radius, drone);
        double down = Math.max(0, circling(route.height().above()) - (flat.length - flat.end));
        return new RoutePlan(flat.line, flat.length, flat.start, flat.end, down,
                litres(drone, flat.length + down) + route.height().above() * CLIMBING);
    }

    /** How many blocks it flies while it comes down from so high above its pad. */
    static double circling(double above) {
        return Math.max(0, above - COMES_DOWN_FROM) * GLIDES;
    }

    /** Where the route all but doubles back on itself, it needs room to turn round. */
    private static List<Vec3> turnAbout(List<Vec3> corners, double radius) {
        List<Vec3> all = new ArrayList<>();
        all.add(corners.getFirst());
        for (int i = 1; i < corners.size() - 1; i++) {
            Vec3 at = corners.get(i);
            Vec3 in = at.sub(corners.get(i - 1));
            Vec3 out = corners.get(i + 1).sub(at);
            Vec3 a = in.normalize();
            Vec3 b = out.normalize();
            if (a.dot(b) > SHARP || Math.min(in.length(), out.length()) < radius * 1.5) {
                all.add(at);
                continue;
            }
            Vec3 across = a.add(b).length() < 0.02 ? new Vec3(a.z(), 0, -a.x()) : a.add(b).normalize();
            all.add(at.sub(across.scale(radius)));
            all.add(at.add(across.scale(radius)));
        }
        all.add(corners.getLast());
        return all;
    }

    /** Rounds off every corner with a bend, and measures the result. */
    private static RoutePlan smooth(List<Vec3> corners, double radius, VehicleSpec drone) {
        List<Vec3> line = new ArrayList<>();
        line.add(corners.getFirst());
        double length = 0;
        double start = 0;
        double end = 0;
        for (int i = 1; i < corners.size() - 1; i++) {
            Vec3 at = corners.get(i);
            Vec3 in = at.sub(corners.get(i - 1));
            Vec3 out = corners.get(i + 1).sub(at);
            Vec3 a = in.normalize();
            Vec3 b = out.normalize();
            double turn = Math.acos(Vec3.clamp(a.dot(b), -1, 1));
            // Never more than half of a side, as the corner at its other end needs room too
            double room = Math.min(in.length(), out.length()) / 2;
            double cut = Math.min(room, radius * Math.tan(Math.min(turn, Math.toRadians(150)) / 2));
            Vec3 from = at.sub(a.scale(cut));
            Vec3 to = at.add(b.scale(cut));
            length += straight(line, from);
            if (i == 1) {
                start = length;
            }
            int pieces = Math.max(1, (int) Math.ceil(cut * 2 / STEP));
            for (int k = 1; k <= pieces && cut > 0.5; k++) {
                double t = (double) k / pieces;
                Vec3 p = from.lerp(at, t).lerp(at.lerp(to, t), t);
                length += p.distance(line.getLast());
                line.add(p);
            }
            if (i == corners.size() - 2) {
                end = length;
            }
        }
        length += straight(line, corners.getLast());
        return new RoutePlan(line, length, start, end, 0, litres(drone, length));
    }

    private static double straight(List<Vec3> line, Vec3 to) {
        Vec3 from = line.getLast();
        double far = from.distance(to);
        int pieces = (int) Math.ceil(far / STEP);
        for (int i = 1; i <= pieces; i++) {
            line.add(from.lerp(to, (double) i / pieces));
        }
        return far;
    }

    /** What it takes to fly so far on the wings, take off and land. */
    public static double litres(VehicleSpec drone, double length) {
        FanSpec fan = drone.fan().orElseThrow();
        return length / fan.cruise() * perSecond(drone, throttle(fan)) + HANGS_FOR * perSecond(drone, 1 / fan.lift());
    }

    /** With a tenth more than level flight needs, for hills and bends. */
    private static double throttle(FanSpec fan) {
        return 1.1 * fan.drag() * fan.cruise() * fan.cruise() / VehicleBody.GRAVITY / fan.lift();
    }

    private static double perSecond(VehicleSpec drone, double throttle) {
        VehicleSpec.Fuel f = drone.fuel();
        return f.idle() + (f.flatOut() - f.idle()) * throttle;
    }

    /** Seconds from taking off to landing. */
    public double seconds(FanSpec fan) {
        return (length + down) / fan.cruise() + HANGS_FOR;
    }

    /** Litres still to be burnt by somebody already in the air at this place, who joins the line there. */
    public double left(Vec3 where, VehicleSpec drone) {
        double joins = follow(where, 0, end);
        return litres(drone, length + down - joins + at(joins).horizontalDistance(where));
    }

    public enum Fuel { ENOUGH, INTO_RESERVE, TOO_FAR }

    /** How far the fuel in its tank goes. */
    public Fuel fuel(double litresLeft, double tank) {
        return judge(litres, litresLeft, tank);
    }

    public static Fuel judge(double litres, double litresLeft, double tank) {
        return litres > litresLeft ? Fuel.TOO_FAR : litres > litresLeft - tank * RESERVE ? Fuel.INTO_RESERVE : Fuel.ENOUGH;
    }

    /** As much of a route as the fuel allows: fewer laps first, and then fewer points. */
    public static Route trimmed(Route route, Vec3 home, VehicleSpec drone, double litresLeft) {
        Route shorter = route;
        double tank = drone.fuel().litres();
        while (shorter.isFinished() && of(shorter, home, drone).fuel(litresLeft, tank) != Fuel.ENOUGH) {
            if (shorter.laps() > 1 && shorter.shape() != Route.Shape.PATH && shorter.shape() != Route.Shape.AREA) {
                shorter = new Route(shorter.points(), shorter.shape(), shorter.laps() - 1, shorter.height());
            } else if (shorter.shape() == Route.Shape.AREA) {
                // Pull the corners in toward the nearest one, so that it keeps its shape
                Vec3 near = shorter.points().stream().min(Comparator.comparingDouble(home::horizontalDistance)).orElseThrow();
                if (shorter.points().stream().allMatch(p -> p.horizontalDistance(near) < 40)) {
                    return new Route(List.of(), route.shape(), route.laps(), route.height());
                }
                List<Vec3> pulled = shorter.points().stream().map(p -> near.lerp(p, 0.93)).toList();
                shorter = new Route(pulled, shorter.shape(), shorter.laps(), shorter.height());
            } else {
                shorter = new Route(shorter.points().subList(0, shorter.points().size() - 1), shorter.shape(), shorter.laps(), shorter.height());
            }
        }
        return shorter;
    }

    /** The place this far along the line. */
    public Vec3 at(double along) {
        double left = along;
        for (int i = 1; i < line.size(); i++) {
            double piece = line.get(i).distance(line.get(i - 1));
            if (left <= piece && piece > 0) {
                return line.get(i - 1).lerp(line.get(i), Math.max(0, left / piece));
            }
            left -= piece;
        }
        return line.getLast();
    }

    /** How far along the line somebody is who was at {@code before}. It never jumps to a later lap that passes the same spot. */
    public double follow(Vec3 where, double before, double furthest) {
        double best = before;
        double nearest = Double.POSITIVE_INFINITY;
        for (double s = before; s <= Math.min(length, before + furthest); s += 2) {
            double off = at(s).horizontalDistance(where);
            if (off < nearest) {
                nearest = off;
                best = s;
            }
        }
        return best;
    }
}
