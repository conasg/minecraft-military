package com.conasg.modernwarfare.core.survey;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.FanSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;

/**
 * Flies a surveillance drone when nobody else does, and helps whoever does. It takes off, follows its route, comes back
 * when it is done or while the fuel still allows it, and lands where it started.
 */
public final class SurveyPilot {

    public enum Phase { STANDING, RISING, ROUTE, CIRCLING, STEERED, HOMING, LANDING }

    /** The land's height at a place, or not a number where nobody knows. */
    public interface Land {
        double height(double x, double z);
    }

    /** What somebody at the controls asks for: a turn to the left, a climb, and whether to hang still. */
    public record Hands(double turn, double climb, boolean hover) {
    }

    /** It goes this far straight up before it tips over. */
    private static final double CLEARS = 24;
    private static final double RISES = 6;
    private static final double SINKS = 4;
    private static final double SETTLES = 0.9;
    private static final double LOOKS_AHEAD = 26;
    /** So far ahead it watches the land. */
    private static final double SEES_HILLS = 110;
    private static final double CLIMBS = 9;
    private static final double LOWEST = 14;
    /** After somebody lets go it waits this long, in ticks, in case they come back. */
    public static final int WAITS = 400;
    private static final double CIRCLE = 60;
    /** From here it slows down to land. */
    private static final double SLOWS = 55;
    /** This high above the land round its pad it starts to land, give or take. */
    private static final double PATTERN = 50;
    private static final double NEARLY = 14;
    /** Sinking faster than this, or going this much faster than it cruises, it cannot start to land. */
    private static final double STILL_SINKING = 3;
    private static final double STILL_FAST = 1.12;
    /** Above its place to within this it lets itself down, and only blown off this far does it go back up. */
    private static final double ON_THE_SPOT = 0.7;
    private static final double OFF_THE_SPOT = 2.5;

    private final VehicleSpec drone;
    private final FanSpec fan;
    private Phase phase = Phase.STANDING;
    private Route route;
    private RoutePlan plan;
    private Vec3 home = Vec3.ZERO;
    private double along;
    private int waited;
    private boolean finished;
    private Vec3 circling = Vec3.ZERO;
    private double steersUp = Double.NaN;
    /** Whether it has stopped above its place and is on its way straight down. */
    private boolean lowering;

    public SurveyPilot(VehicleSpec drone) {
        this.drone = drone;
        this.fan = drone.fan().orElseThrow();
    }

    public Phase phase() {
        return phase;
    }

    public boolean isAway() {
        return phase != Phase.STANDING;
    }

    public Vec3 home() {
        return home;
    }

    public Route route() {
        return route;
    }

    public RoutePlan plan() {
        return plan;
    }

    /** How far along its line it is, in blocks. */
    public double along() {
        return along;
    }

    /** Whether it has done all of its route and is only coming home. */
    public boolean isFinished() {
        return finished;
    }

    /** Sends it off, or gives it something new to do in the air. */
    public boolean send(Route next, VehicleState now, double litres) {
        Vec3 from = phase == Phase.STANDING ? now.position() : home;
        RoutePlan planned = RoutePlan.of(next, from, drone);
        double needs = phase == Phase.STANDING ? planned.litres() : planned.left(now.position(), drone);
        if (!next.isFinished() || RoutePlan.judge(needs, litres, drone.fuel().litres()) == RoutePlan.Fuel.TOO_FAR) {
            return false;
        }
        route = next;
        plan = planned;
        finished = false;
        if (phase == Phase.STANDING) {
            home = now.position();
            phase = Phase.RISING;
            along = 0;
        } else if (phase != Phase.RISING) {
            along = planned.follow(now.position(), 0, planned.end());
            phase = Phase.ROUTE;
        }
        return true;
    }

    /** Told to come back, whatever it was doing. */
    public void recall() {
        if (phase != Phase.STANDING && phase != Phase.LANDING) {
            phase = Phase.HOMING;
            finished = true;
        }
    }

    /** Where to land, if that is not quite where it stands. */
    public void setHome(Vec3 at) {
        home = at;
    }

    /** Picks up a flight that was saved. */
    public void restore(Phase was, Route next, Vec3 base, double soFar, boolean done) {
        home = base;
        route = next;
        plan = next == null ? null : RoutePlan.of(next, base, drone);
        along = soFar;
        finished = done;
        phase = was == Phase.STEERED ? Phase.CIRCLING : plan == null && was != Phase.STANDING ? Phase.HOMING : was;
        waited = 0;
        circling = base;
    }

    /** Litres it needs to get home from here. */
    public double homeward(VehicleState now) {
        double away = now.position().horizontalDistance(home) * 1.1;
        return RoutePlan.litres(drone, Math.max(away, RoutePlan.circling(now.position().y() - home.y())));
    }

    /**
     * One tick.
     *
     * @param hands  what whoever has the controls asks for, or null with nobody there
     * @param litres in the tank
     */
    public DriverInput fly(VehicleState now, Land land, Hands hands, double litres) {
        if (phase == Phase.STANDING) {
            return DriverInput.PARKED;
        }
        boolean airborne = phase != Phase.RISING && phase != Phase.LANDING;
        if (airborne && phase != Phase.HOMING && litres < homeward(now) + drone.fuel().litres() * RoutePlan.RESERVE / 2) {
            phase = Phase.HOMING;
            finished = true;
        }
        if (airborne && phase != Phase.HOMING) {
            if (hands != null) {
                if (phase != Phase.STEERED) {
                    phase = Phase.STEERED;
                    steersUp = Double.NaN;
                }
            } else if (phase == Phase.STEERED) {
                phase = Phase.CIRCLING;
                circling = now.position().add(now.velocity().horizontalLength() < 1 ? Vec3.ZERO : side(now.velocity()).scale(CIRCLE));
                waited = 0;
            }
        }
        return switch (phase) {
            case STANDING -> DriverInput.PARKED;
            case RISING -> rise(now);
            case ROUTE -> follow(now, land);
            case STEERED -> steer(now, land, hands);
            case CIRCLING -> {
                if (++waited > WAITS) {
                    phase = plan == null || finished ? Phase.HOMING : Phase.ROUTE;
                    if (plan != null) {
                        along = plan.follow(now.position(), along, 400);
                    }
                }
                yield level(now, land, round(now, circling, CIRCLE), high());
            }
            case HOMING -> comeHome(now, land);
            case LANDING -> land(now, land);
        };
    }

    private double high() {
        return route == null ? 60 : route.height().above();
    }

    private static Vec3 side(Vec3 v) {
        Vec3 h = v.horizontalUnit();
        return new Vec3(h.z(), 0, -h.x());
    }

    private static DriverInput go(Vec3 velocity) {
        return new DriverInput(0, 0, false, 0, 0, velocity);
    }

    private DriverInput rise(VehicleState now) {
        if (now.position().y() > home.y() + CLEARS) {
            phase = finished ? Phase.HOMING : Phase.ROUTE;
        }
        Vec3 back = home.sub(now.position()).withY(0).scale(0.8);
        return go(limit(back, 3).withY(RISES));
    }

    private DriverInput follow(VehicleState now, Land land) {
        along = plan.follow(now.position(), along, 90);
        if (along >= plan.end() - 1) {
            finished = true;
            phase = Phase.HOMING;
        }
        Vec3 toward = plan.at(along + LOOKS_AHEAD).sub(now.position()).withY(0);
        return level(now, land, toward, high());
    }

    /** Whoever steers says where to turn and whether to climb. It still keeps clear of the ground. */
    private DriverInput steer(VehicleState now, Land land, Hands hands) {
        double floor = floor(now, land, now.velocity().horizontalLength() < 2 ? now.forward() : now.velocity());
        if (Double.isNaN(steersUp)) {
            steersUp = now.position().y();
        }
        steersUp = Math.max(floor + LOWEST, Math.min(floor + 220, steersUp + hands.climb() * CLIMBS * 0.05));
        double lifts = Vec3.clamp((steersUp - now.position().y()) * 0.8, -CLIMBS * 0.7, CLIMBS);
        if (hands.hover()) {
            // Its belly is where the camera is, so turning has to move it a little
            Vec3 faces = now.forward().horizontalUnit().rotateAroundAxis(Vec3.UP, hands.turn() * 0.6);
            return go((hands.turn() == 0 ? Vec3.ZERO : faces.scale(1.6)).withY(lifts));
        }
        Vec3 way = now.velocity().horizontalLength() < 2 ? now.forward().horizontalUnit() : now.velocity().horizontalUnit();
        return go(way.rotateAroundAxis(Vec3.UP, hands.turn() * 0.6).horizontalUnit().scale(fan.cruise()).withY(lifts));
    }

    private DriverInput comeHome(VehicleState now, Land land) {
        Vec3 back = home.sub(now.position()).withY(0);
        if (back.length() >= CIRCLE * 1.5) {
            return level(now, land, back, Math.min(high(), PATTERN));
        }
        // Near its pad the height to come in at must not depend on which way it happens to fly
        double wanted = around(land) + Math.min(high(), PATTERN);
        // Letting itself down on its fan from high up would take most of its fuel, and still diving it could not stop
        boolean ready = now.position().y() < wanted + NEARLY && now.velocity().y() > -STILL_SINKING && now.velocity().length() < fan.cruise() * STILL_FAST;
        if (ready && back.length() < SLOWS) {
            phase = Phase.LANDING;
            lowering = false;
        }
        Vec3 toward = ready ? back : round(now, home, CIRCLE);
        return at(now, toward, Math.max(wanted, floor(now, land, toward) + LOWEST));
    }

    /** Stops above its place, and lets itself down onto it. */
    private DriverInput land(VehicleState now, Land land) {
        Vec3 off = home.sub(now.position());
        double above = -off.y();
        double beside = off.horizontalLength();
        if (above < 0.15 && beside < 3 && now.velocity().length() < 1.2) {
            phase = Phase.STANDING;
            return DriverInput.PARKED;
        }
        lowering = beside < (lowering ? OFF_THE_SPOT : ON_THE_SPOT);
        double wanted;
        if (lowering) {
            wanted = -Vec3.clamp(above * 0.5, SETTLES, SINKS);
        } else {
            // Not over it yet: stay above whatever is on the way, however low it has got
            double clear = Math.max(home.y() + 16, floor(now, land, off) + 10);
            wanted = Vec3.clamp((clear - now.position().y()) * 0.6, -SINKS, RISES);
            if (now.position().y() < clear - 6) {
                return go(new Vec3(0, wanted, 0));
            }
        }
        return go(limit(off.withY(0).scale(0.45), 7).withY(wanted));
    }

    /** The highest land in the circle it flies above its pad. */
    private double around(Land land) {
        double top = home.y();
        for (int i = 0; i < 24; i++) {
            double angle = i * Math.PI / 6;
            double far = i < 12 ? CIRCLE : CIRCLE / 2;
            double h = land.height(home.x() + Math.cos(angle) * far, home.z() + Math.sin(angle) * far);
            top = Double.isNaN(h) ? top : Math.max(top, h);
        }
        return top;
    }

    private static Vec3 round(VehicleState now, Vec3 middle, double radius) {
        Vec3 out = now.position().sub(middle).withY(0);
        out = out.length() < 1 ? new Vec3(1, 0, 0) : out;
        double off = Vec3.clamp((out.length() - radius) / radius, -1, 1);
        Vec3 unit = out.normalize();
        return new Vec3(-unit.z(), 0, unit.x()).sub(unit.scale(off));
    }

    /** At its cruising speed toward somewhere, so high above the land that is there and that is coming. */
    private DriverInput level(VehicleState now, Land land, Vec3 toward, double above) {
        Vec3 way = toward.horizontalLength() < 0.1 ? now.forward().horizontalUnit() : toward.horizontalUnit();
        return at(now, way, floor(now, land, way) + above);
    }

    private DriverInput at(VehicleState now, Vec3 toward, double wanted) {
        Vec3 way = toward.horizontalLength() < 0.1 ? now.forward().horizontalUnit() : toward.horizontalUnit();
        double lifts = Vec3.clamp((wanted - now.position().y()) * 0.5, -CLIMBS * 0.6, CLIMBS);
        return go(way.scale(fan.cruise()).withY(lifts));
    }

    /** The highest land below it and on its way. */
    private double floor(VehicleState now, Land land, Vec3 way) {
        Vec3 unit = way.horizontalLength() < 0.1 ? Vec3.ZERO : way.horizontalUnit();
        double top = Double.NEGATIVE_INFINITY;
        for (int i = 0; i * 8 <= SEES_HILLS; i++) {
            double far = i * 8.0;
            double h = land.height(now.position().x() + unit.x() * far, now.position().z() + unit.z() * far);
            top = Double.isNaN(h) ? top : Math.max(top, h);
        }
        return top == Double.NEGATIVE_INFINITY ? home.y() : top;
    }

    private static Vec3 limit(Vec3 v, double most) {
        double much = v.length();
        return much > most ? v.scale(most / much) : v;
    }
}
