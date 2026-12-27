package com.conasg.modernwarfare.core.strike;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.SurveyPilot;
import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WingSpec;

/**
 * Between somebody at a screen and a strike drone. They say which way to turn, whether to climb, and whether to go fast
 * or slow; this works the throttle and keeps the drone level, out of a stall, and gentle on the ground. With nobody
 * there it circles, and once the fuel runs low it goes home and circles there. It never lands by itself.
 */
public final class StrikePilot {

    public enum Phase { PARKED, FLOWN, HOLDING, RETURNING }

    /**
     * What somebody at the controls asks for.
     *
     * @param turn  1 to the left, -1 to the right
     * @param climb 1 up, -1 down
     * @param fast  full power and cruising speed, or else the brakes on the ground and its landing speed in the air
     */
    public record Hands(double turn, double climb, boolean fast) {
    }

    /** Below this share of its slowest speed and a bit it may not climb. */
    private static final double STALLS = 1.12;
    private static final double LANDS = 1.3;
    private static final double LIFTS_OFF = 1.12;
    private static final double CRUISE = 26;
    private static final double UP = Math.toRadians(7);
    private static final double DOWN = Math.toRadians(9);
    private static final double ROTATES = Math.toRadians(9);
    /** How far to the side it is told to go for a full turn, radians. More than this and it could not bank harder. */
    private static final double TURNS = 0.42;
    /** This low, wing tips would touch the ground in a turn. */
    private static final double LOW = 5;
    /** The gentlest and fastest it may sink just above the ground, and what is added for each block of height. */
    private static final double TOUCHES = 0.7;
    private static final double SOFTENS = 0.42;
    private static final double SEES_HILLS = 180;
    private static final double CLEARS = 60;
    public static final double CIRCLE = 90;
    /** What it keeps for looking for the runway, as a share of the tank. */
    public static final double RESERVE = 0.12;

    private final VehicleSpec drone;
    private final WingSpec wing;
    private Phase phase = Phase.PARKED;
    private Vec3 home = Vec3.ZERO;
    private Vec3 middle = Vec3.ZERO;
    private double keeps = Double.NaN;
    private boolean rolled;

    public StrikePilot(VehicleSpec drone) {
        this.drone = drone;
        this.wing = drone.wing().orElseThrow();
    }

    public Phase phase() {
        return phase;
    }

    public boolean isAway() {
        return phase != Phase.PARKED;
    }

    /** Where it left the ground last. */
    public Vec3 home() {
        return home;
    }

    public void restore(Phase was, Vec3 base) {
        phase = was == Phase.FLOWN ? Phase.HOLDING : was;
        home = base;
        middle = null;
        keeps = Double.NaN;
        rolled = was != Phase.PARKED;
    }

    /** Flies back to where it took off and circles there, as soon as nobody steers it. */
    public void sendHome() {
        if (phase != Phase.PARKED) {
            phase = Phase.RETURNING;
            middle = home;
        }
    }

    /** Litres to get home from here. */
    public double homeward(VehicleState now) {
        double seconds = now.position().horizontalDistance(home) * 1.15 / CRUISE;
        return seconds * perSecond();
    }

    /** What it burns while it cruises. */
    public double perSecond() {
        return drone.fuel().idle() + (drone.fuel().flatOut() - drone.fuel().idle()) * 0.2;
    }

    public boolean isLow(VehicleState now, double litres) {
        return litres < homeward(now) + drone.fuel().litres() * RESERVE;
    }

    /**
     * One tick.
     *
     * @param hands    null with nobody at the controls, or nobody it can hear
     * @param grounded whether its wheels are on the ground
     */
    public DriverInput fly(VehicleState now, SurveyPilot.Land land, Hands hands, double litres, boolean grounded) {
        if (hands == null && phase == Phase.PARKED) {
            return DriverInput.PARKED;
        }
        if (grounded) {
            return roll(now, hands);
        }
        rolled = true;
        if (hands != null) {
            if (phase != Phase.FLOWN) {
                phase = Phase.FLOWN;
                keeps = now.position().y();
            }
            return steer(now, land, hands);
        }
        if (phase == Phase.FLOWN || middle == null) {
            phase = phase == Phase.RETURNING ? phase : Phase.HOLDING;
            Vec3 way = now.velocity().horizontalLength() < 1 ? now.forward() : now.velocity();
            Vec3 h = way.horizontalUnit();
            middle = now.position().add(new Vec3(h.z(), 0, -h.x()).scale(CIRCLE));
            keeps = now.position().y();
        }
        if (phase == Phase.HOLDING && isLow(now, litres)) {
            phase = Phase.RETURNING;
            middle = home;
        }
        return circle(now, land);
    }

    /** On its wheels: the brakes, or full power and off as soon as it is fast enough. */
    private DriverInput roll(VehicleState now, Hands hands) {
        double speed = now.velocity().length();
        if (hands == null) {
            if (speed < 0.3) {
                phase = Phase.PARKED;
                rolled = false;
            }
            return DriverInput.flying(now.throttle() > 0.01 ? -1 : 0, 0, true, Vec3.ZERO);
        }
        if (phase == Phase.PARKED || rolled) {
            home = now.position();
            rolled = false;
        }
        phase = Phase.FLOWN;
        keeps = now.position().y() + 12;
        boolean off = hands.fast() && speed > wing.slowest() * LIFTS_OFF;
        Vec3 ahead = now.forward().horizontalUnit();
        Vec3 aim = off ? ahead.scale(Math.cos(ROTATES)).withY(Math.sin(ROTATES)) : Vec3.ZERO;
        return DriverInput.flying(hands.fast() ? lever(now, 1) : now.throttle() > 0.01 ? -1 : 0, hands.turn(), !hands.fast(), aim);
    }

    private DriverInput steer(VehicleState now, SurveyPilot.Land land, Hands hands) {
        double speed = now.velocity().length();
        double above = now.position().y() - land.height(now.position().x(), now.position().z());
        double path;
        if (hands.climb() == 0) {
            keeps = Double.isNaN(keeps) ? now.position().y() : keeps;
            path = holding(now);
        } else {
            path = hands.climb() > 0 ? UP * hands.climb() : DOWN * hands.climb();
            keeps = now.position().y() + now.velocity().y() * 0.8;
        }
        double turn = hands.turn() * TURNS * (above < LOW ? 0.25 : 1);
        return go(now, turn, path, above, hands.fast() ? CRUISE : wing.slowest() * LANDS, speed);
    }

    /** Back to the height it should keep, gently. */
    private double holding(VehicleState now) {
        return Vec3.clamp((keeps - now.position().y()) * 0.03, -DOWN * 0.6, UP);
    }

    private DriverInput circle(VehicleState now, SurveyPilot.Land land) {
        Vec3 out = now.position().sub(middle).withY(0);
        Vec3 unit = out.length() < 1 ? new Vec3(1, 0, 0) : out.normalize();
        double off = Vec3.clamp((out.length() - CIRCLE) / CIRCLE * 2, -1, 1);
        // Far off this is straight there, and on the circle straight along it, to the left
        Vec3 round = off >= 1 ? unit.scale(-1) : new Vec3(unit.z(), 0, -unit.x()).sub(unit.scale(off)).normalize();
        Vec3 way = now.velocity().horizontalLength() < 1 ? now.forward().horizontalUnit() : now.velocity().horizontalUnit();
        double turn = Math.atan2(way.cross(round).y(), way.dot(round));
        keeps = Math.max(keeps, floor(now, land, way) + CLEARS);
        double above = now.position().y() - land.height(now.position().x(), now.position().z());
        return go(now, Vec3.clamp(turn, -TURNS, TURNS), holding(now), above, CRUISE * 0.9, now.velocity().length());
    }

    private DriverInput go(VehicleState now, double turn, double path, double above, double fast, double speed) {
        Vec3 way = now.velocity().horizontalLength() < 1 ? now.forward().horizontalUnit() : now.velocity().horizontalUnit();
        double slowest = wing.slowest();
        double up = path;
        if (speed < slowest * STALLS) {
            up = Math.min(up, (speed / (slowest * STALLS) - 1) * 1.2);
        }
        if (above < 40) {
            // Nobody can judge the last few blocks from a picture on a screen
            up = Math.max(up, -Math.asin(Vec3.clamp((TOUCHES + Math.max(0, above - 0.6) * SOFTENS) / Math.max(speed, slowest), 0, 1)));
        }
        Vec3 aim = way.rotateAroundAxis(Vec3.UP, turn).horizontalUnit().scale(Math.cos(up)).withY(Math.sin(up));
        // Climbing and turning take more than keeping level
        double lever = 0.45 + (fast - speed) * 0.12 + Math.max(0, up) * 3 - Math.max(0, -up) * 2;
        return DriverInput.flying(lever(now, lever), 0, false, aim);
    }

    /** The throttle only moves one way or the other. */
    private static double lever(VehicleState now, double wanted) {
        double off = Vec3.clamp(wanted, 0, WingSpec.DRY) - Math.max(0, now.throttle());
        return Math.abs(off) < 0.03 ? 0 : Math.signum(off);
    }

    /** The highest land below it and ahead. */
    private static double floor(VehicleState now, SurveyPilot.Land land, Vec3 way) {
        double top = Double.NEGATIVE_INFINITY;
        for (int i = 0; i * 9 <= SEES_HILLS; i++) {
            double far = i * 9.0;
            double h = land.height(now.position().x() + way.x() * far, now.position().z() + way.z() * far);
            top = Double.isNaN(h) ? top : Math.max(top, h);
        }
        return top;
    }
}
