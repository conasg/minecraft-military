package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How the Gripen flies. The numbers hold the size of a runway, a turn and a landing. */
class WingTest {

    private static final double HIGH = 120;

    private static Ground flat(VehicleState s) {
        List<Box> boxes = new ArrayList<>();
        int cx = (int) Math.floor(s.position().x());
        int cz = (int) Math.floor(s.position().z());
        for (int x = cx - 12; x <= cx + 12 && s.position().y() < 12; x++) {
            for (int z = cz - 12; z <= cz + 12; z++) {
                boxes.add(new Box(x, -1, z, x + 1, 0, z + 1));
            }
        }
        return Ground.of(boxes);
    }

    /** Which way somebody looks, in degrees: right of ahead, and up. */
    private static Vec3 look(double right, double up) {
        double yaw = Math.toRadians(right);
        double pitch = Math.toRadians(up);
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    private static DriverInput fly(double throttle, double right, double up) {
        return DriverInput.flying(throttle, 0, false, look(right, up));
    }

    private static VehicleBody flying(double speed) {
        VehicleBody body = new VehicleBody(Vehicles.GRIPEN, new VehicleState(new Vec3(0, HIGH, 0), VehicleState.facing(0),
                new Vec3(0, 0, speed), Vec3.ZERO, 0, WingSpec.DRY));
        body.setRotorSpeed(1);
        body.setGear(false);
        return body;
    }

    private static VehicleBody parked() {
        VehicleBody body = new VehicleBody(Vehicles.GRIPEN, VehicleState.parked(new Vec3(0, 0.05, 0), VehicleState.facing(0)));
        run(body, DriverInput.PARKED, 2, false);
        return body;
    }

    private static void run(VehicleBody body, DriverInput input, double seconds, boolean running) {
        for (int i = 0; i < seconds * 20; i++) {
            body.turnRotor(running);
            body.tick(input, flat(body.state()));
        }
    }

    private static double lean(VehicleBody body) {
        return Math.toDegrees(Math.asin(Vec3.clamp(body.state().rotation().rotate(new Vec3(1, 0, 0)).y(), -1, 1)));
    }

    @Test
    void standsLevelOnItsWheels() {
        VehicleBody body = parked();
        run(body, DriverInput.PARKED, 3, false);
        assertEquals(3, body.wheelsDown());
        assertTrue(body.state().up().y() > 0.998, "leans: " + body.state().up());
        assertTrue(body.state().velocity().length() < 0.05);
    }

    /** From standing still with the engine ticking over, it is off the ground within a strip that players can build. */
    private static double strip(boolean afterburner) {
        VehicleBody body = parked();
        body.setRotorSpeed(0.25);
        for (int i = 0; i < 400; i++) {
            double lever = body.state().throttle();
            run(body, fly(afterburner || lever < WingSpec.DRY - 0.05 ? 1 : 0, 0, 12), 0.05, true);
            if (body.state().position().y() > 1.5) {
                break;
            }
        }
        assertTrue(body.state().position().y() > 1.5 && Math.abs(lean(body)) < 3, "never left the ground: " + body.state());
        assertTrue(Math.abs(body.state().position().x()) < 1.5, "wandered off " + body.state().position().x());
        return body.state().position().z();
    }

    @Test
    void takesOffFromAShortStrip() {
        double wet = strip(true);
        double dry = strip(false);
        assertTrue(wet > 40 && wet < 80, "with the afterburner " + wet);
        assertTrue(dry > wet && dry < 110, "without it " + dry);
    }

    @Test
    void needsItsEngineRunningFirst() {
        VehicleBody body = parked();
        run(body, fly(1, 0, 12), 3, true);
        assertTrue(body.state().position().z() < 0.5, "moved " + body.state().position().z());
    }

    @Test
    void fliesStraightAndLevelWhereThePilotLooks() {
        VehicleBody body = flying(50);
        run(body, fly(0, 0, 0), 15, true);
        assertEquals(HIGH, body.state().position().y(), 4);
        assertEquals(0, lean(body), 1);
        assertEquals(55, body.state().velocity().length(), 5);
        run(body, fly(1, 0, 0), 40, true);
        assertEquals(75, body.state().velocity().length(), 6);
    }

    @Test
    void banksIntoATurnAndComesOutLevel() {
        VehicleBody body = flying(50);
        double most = 0;
        for (int i = 0; i < 80; i++) {
            run(body, fly(0, 90, 0), 0.05, true);
            most = Math.max(most, Math.abs(lean(body)));
        }
        assertTrue(most > 55, "banked " + most);
        assertEquals(90, body.state().yawDegrees(), 4);
        assertEquals(0, lean(body), 6);
        assertEquals(HIGH, body.state().position().y(), 12);
        assertTrue(body.state().position().z() < 110, "went wide by " + body.state().position().z());
    }

    /** It can turn right round, whichever way that is quicker, without ending up on its back. */
    @Test
    void turnsRightRound() {
        VehicleBody body = flying(50);
        run(body, fly(0, 175, 5), 10, true);
        assertEquals(175, body.state().yawDegrees(), 6);
        assertTrue(body.state().up().y() > 0.95, "leans: " + body.state().up());
    }

    @Test
    void divesWithoutRollingOver() {
        VehicleBody body = flying(50);
        double least = 1;
        for (int i = 0; i < 40; i++) {
            run(body, fly(0, 0, -50), 0.05, true);
            least = Math.min(least, body.state().up().y());
        }
        assertTrue(least > 0.5, "rolled over: " + least);
        assertTrue(body.state().velocity().y() < -25);
    }

    @Test
    void climbsOnlyAsLongAsItHasSpeed() {
        VehicleBody body = flying(50);
        double top = 0;
        double slowest = 99;
        for (int i = 0; i < 300; i++) {
            run(body, fly(0, 0, 85), 0.05, true);
            top = Math.max(top, body.state().position().y());
            slowest = Math.min(slowest, body.state().velocity().length());
        }
        assertTrue(top > HIGH + 40 && top < HIGH + 110, "went up to " + top);
        assertTrue(slowest < 8, "it should run out of speed, not only slow to " + slowest);
        body.set(new VehicleState(new Vec3(0, 400, 0), body.state().rotation(), body.state().velocity(), body.state().spin(), 0, WingSpec.DRY));
        run(body, fly(0, 0, 0), 9, true);
        assertTrue(body.state().up().y() > 0.95 && body.state().velocity().y() > -4, "and then fly on: " + body.state());
    }

    @Test
    void comesBackUprightFromAnyAttitude() {
        for (int i = 0; i < 24; i++) {
            Quat tipped = Quat.aroundAxis(new Vec3(Math.cos(i), 0, Math.sin(i)), i * 0.27);
            VehicleBody body = flying(35);
            body.set(new VehicleState(new Vec3(0, 400, 0), tipped, new Vec3(3, -5, 30), Vec3.ZERO, 0, WingSpec.DRY));
            run(body, fly(0, 0, 0), 9, true);
            assertTrue(body.state().up().y() > 0.95, "still at " + body.state().up() + " after starting at " + i * 0.27);
        }
    }

    /** Too slow it sinks, but it never drops out of the pilot's hands: the nose stays where the wings still hold. */
    @Test
    void sinksWhenTooSlow() {
        VehicleBody body = flying(30);
        run(body, fly(-1, 0, 0), 12, true);
        assertTrue(body.state().velocity().length() < 24, "still at " + body.state().velocity().length());
        assertTrue(body.state().velocity().y() < -4, "sinks at " + body.state().velocity().y());
        assertTrue(Math.abs(lean(body)) < 3);
        assertTrue(Math.toDegrees(body.noseAbovePath()) < 25);
    }

    @Test
    void rollsAllTheWayRound() {
        VehicleBody body = flying(55);
        boolean over = false;
        for (int i = 0; i < 38; i++) {
            run(body, DriverInput.flying(0, 1, false, look(0, 0)), 0.05, true);
            over |= body.state().up().y() < -0.9;
        }
        assertTrue(over, "it should have been upside down");
        assertEquals(HIGH, body.state().position().y(), 14);
        run(body, fly(0, 0, 0), 3, true);
        assertTrue(body.state().up().y() > 0.98);
    }

    /** The pilot looks at the near end of the strip, then along it, closes the throttle and brakes. */
    @Test
    void landsOnAShortStrip() {
        VehicleBody body = flying(27);
        body.set(new VehicleState(new Vec3(0, 24, -200), VehicleState.facing(0), new Vec3(0, 0, 27), Vec3.ZERO, 0, 0.45));
        body.setGear(true);
        double touched = Double.NaN;
        double sank = 0;
        for (int i = 0; i < 900 && !(body.wheelsDown() == 3 && body.state().velocity().length() < 0.6); i++) {
            VehicleState s = body.state();
            boolean near = s.position().y() < 4.5;
            Vec3 at = near ? look(0, -1.5) : new Vec3(0, 1, 0).sub(s.position()).normalize();
            double throttle = near ? -1 : Math.signum(Math.rint((26 - s.velocity().length()) * 0.6));
            double before = s.velocity().y();
            run(body, DriverInput.flying(throttle, 0, false, at), 0.05, true);
            if (Double.isNaN(touched) && body.wheelsDown() > 0) {
                touched = body.state().position().z();
                sank = -before;
            }
        }
        assertTrue(body.state().velocity().length() < 0.7, "never stopped: " + body.state());
        assertTrue(sank < 6, "came down at " + sank);
        double stopped = body.state().position().z();
        assertTrue(touched > -30 && stopped < 90, "touched down at " + touched + " and stopped at " + stopped);
        assertTrue(body.state().up().y() > 0.995 && Math.abs(body.state().position().x()) < 1);
    }

    @Test
    void glidesWithoutItsEngine() {
        VehicleBody body = flying(50);
        run(body, fly(0, 0, -14), 8, false);
        assertTrue(body.state().velocity().length() > 24, "slowed to " + body.state().velocity().length());
        assertTrue(body.state().up().y() > 0.9);
        assertTrue(body.state().position().z() > 3 * (HIGH - body.state().position().y()), "came down too steeply: " + body.state().position());
    }

    /** Left alone, as when the pilot has got out, it stays upright and comes down. */
    @Test
    void fliesOnByItselfWhenThePilotIsGone() {
        VehicleBody body = flying(50);
        run(body, DriverInput.PARKED, 5, false);
        assertTrue(body.state().up().y() > 0.9 && body.state().position().z() > 150, body.state().toString());
    }

    @Test
    void cannotBeHeldWithOneWing() {
        for (boolean left : new boolean[] {true, false}) {
            VehicleBody body = flying(50);
            body.loseWings(left, !left);
            double over = 1;
            for (int i = 0; i < 60; i++) {
                run(body, fly(0, 0, 0), 0.05, true);
                over = Math.min(over, body.state().up().y());
            }
            assertTrue(over < 0, "it should roll over, not only to " + over);
            assertTrue(body.state().velocity().y() < -10);
        }
    }

    @Test
    void wreckKeepsItsWayAndFalls() {
        VehicleBody body = flying(50);
        body.loseWings(true, true);
        run(body, DriverInput.PARKED, 2.5, false);
        assertTrue(body.state().position().z() > 80, "went on " + body.state().position().z());
        assertTrue(body.state().position().y() < HIGH - 35);
    }

    @Test
    void wheelsFoldAwayAndTheThrottleStopsBeforeTheAfterburner() {
        VehicleBody body = flying(50);
        body.setGear(true);
        body.wantWheels(false);
        run(body, fly(0, 0, 0), 1, true);
        assertTrue(body.gear() > 0.1 && body.gear() < 0.9);
        run(body, fly(0, 0, 0), 2, true);
        assertEquals(0, body.gear());
        run(body, fly(-1, 0, 0), 0.3, true);
        run(body, fly(1, 0, 0), 0.6, true);
        assertEquals(WingSpec.DRY, body.state().throttle(), 1e-9);
        run(body, fly(0, 0, 0), 1, true);
        run(body, fly(1, 0, 0), 1, true);
        assertEquals(1, body.state().throttle(), 1e-9);
    }

    @Test
    void groundCrewPushesItBack() {
        VehicleBody body = parked();
        run(body, DriverInput.flying(-1, 0, false, look(0, 0)), 4, true);
        assertTrue(body.state().position().z() < -3, "at " + body.state().position().z());
        assertTrue(body.state().forwardSpeed() > -2.6);
        assertFalse(body.state().throttle() > 0);
    }

    @Test
    void burnsFarMoreWithTheAfterburner() {
        FuelTank tank = new FuelTank(Vehicles.GRIPEN);
        tank.set(900);
        for (int i = 0; i < 1200; i++) {
            tank.burn(50, WingSpec.DRY);
        }
        double dry = 900 - tank.litres();
        tank.set(900);
        for (int i = 0; i < 1200; i++) {
            tank.burn(70, 1);
        }
        double wet = 900 - tank.litres();
        assertTrue(wet > 2.5 * dry, dry + " and " + wet);
        assertTrue(900 / dry > 10 && 900 / wet > 3.5, "minutes: " + 900 / dry + " and " + 900 / wet);
    }

    @Test
    void fitsAZoneOfItsOwnSize() {
        assertFalse(BuildZone.between(0, 0, 0, 8, 0, 12).fits(Vehicles.GRIPEN, 0));
        assertTrue(BuildZone.between(0, 0, 0, 9, 0, 15).fits(Vehicles.GRIPEN, 0));
    }

    private static double afterSwitchingOff(VehicleSpec spec, int seconds) {
        VehicleBody body = new VehicleBody(spec, VehicleState.parked(Vec3.ZERO, VehicleState.facing(0)));
        body.setRotorSpeed(0.25);
        for (int i = 0; i < 20 * seconds; i++) {
            body.turnRotor(false);
        }
        return body.rotorSpeed();
    }

    /** Switched off after landing, turbines whine on for a while and come to rest in the end. */
    @Test
    void turbinesCoastDown() {
        for (VehicleSpec spec : java.util.List.of(Vehicles.GRIPEN, Vehicles.A400M)) {
            assertTrue(afterSwitchingOff(spec, 8) > 0.05, spec.id() + " after 8 s");
            assertTrue(afterSwitchingOff(spec, 22) <= 0, spec.id() + " after 22 s");
        }
        assertTrue(afterSwitchingOff(Vehicles.TB2, 3) <= 0, "a piston engine stops at once");
    }
}
