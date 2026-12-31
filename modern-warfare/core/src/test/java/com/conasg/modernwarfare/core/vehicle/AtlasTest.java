package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How the A400M flies: heavy and slow to turn, but at home on a short strip. */
class AtlasTest {

    private static Ground flat(VehicleState s) {
        List<Box> boxes = new ArrayList<>();
        int cx = (int) Math.floor(s.position().x());
        int cz = (int) Math.floor(s.position().z());
        for (int x = cx - 22; x <= cx + 22 && s.position().y() < 14; x++) {
            for (int z = cz - 22; z <= cz + 22; z++) {
                boxes.add(new Box(x, -1, z, x + 1, 0, z + 1));
            }
        }
        return Ground.of(boxes);
    }

    private static DriverInput fly(double throttle, double right, double up) {
        double yaw = Math.toRadians(right);
        double pitch = Math.toRadians(up);
        return DriverInput.flying(throttle, 0, false, new Vec3(-Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)));
    }

    private static void run(VehicleBody body, DriverInput input, double seconds) {
        for (int i = 0; i < seconds * 20; i++) {
            body.turnRotor(true);
            body.tick(input, flat(body.state()));
        }
    }

    private static VehicleBody flying(double speed) {
        VehicleBody body = new VehicleBody(Vehicles.A400M, new VehicleState(new Vec3(0, 150, 0), VehicleState.facing(0),
                new Vec3(0, 0, speed), Vec3.ZERO, 0, WingSpec.DRY));
        body.setRotorSpeed(1);
        body.setGear(false);
        return body;
    }

    private static String say(VehicleBody b) {
        VehicleState s = b.state();
        return String.format("at %.1f %.1f %.1f speed %.1f up %.3f yaw %.1f wheels %d nose %.1f", s.position().x(), s.position().y(), s.position().z(),
                s.velocity().length(), s.up().y(), s.yawDegrees(), b.wheelsDown(), Math.toDegrees(Math.asin(s.forward().y())));
    }

    @Test
    void takesOffFromAShortStrip() {
        VehicleBody body = new VehicleBody(Vehicles.A400M, VehicleState.parked(new Vec3(0, 0.05, 0), VehicleState.facing(0)));
        run(body, DriverInput.PARKED, 4);
        assertTrue(body.wheelsDown() == 7 && body.state().up().y() > 0.998, "stands on all its wheels: " + say(body));
        body.setRotorSpeed(0.25);
        for (int i = 0; i < 600 && body.state().position().y() < 1.5; i++) {
            run(body, fly(1, 0, 10), 0.05);
        }
        assertTrue(body.state().position().y() >= 1.5, "leaves the ground: " + say(body));
        assertTrue(body.state().position().z() > 40 && body.state().position().z() < 100, "takeoff run: " + say(body));
    }

    /** However far up the pilot looks, it climbs only as steeply as it can without getting slow. */
    @Test
    void doesNotStallWhenPulledUp() {
        for (double up : new double[]{10, 25, 60}) {
            VehicleBody body = new VehicleBody(Vehicles.A400M, VehicleState.parked(new Vec3(0, 0.05, 0), VehicleState.facing(0)));
            run(body, DriverInput.PARKED, 2);
            for (int i = 0; i < 30 * 20; i++) {
                run(body, fly(1, 0, up), 0.05);
                assertTrue(body.state().position().y() < 5 || body.state().velocity().length() > Vehicles.A400M.wing().orElseThrow().warnsAt(),
                        "slow, looking up " + up + ": " + say(body));
            }
            assertTrue(body.state().position().y() > 60, "climbs, looking up " + up + ": " + say(body));
        }
    }

    /** It comes out of a turn where the pilot looks, without swinging past and back. */
    @Test
    void doesNotWallow() {
        for (double side : new double[]{20, 60, -90}) {
            VehicleBody body = flying(36);
            double past = 0;
            for (int i = 0; i < 12 * 20; i++) {
                run(body, fly(0, side, 10), 0.05);
                Vec3 v = body.state().velocity();
                double gone = Math.toDegrees(Math.atan2(-v.x(), v.z()));
                past = Math.max(past, (gone - side) * Math.signum(side));
                assertTrue(Math.toDegrees(Math.asin(v.normalize().y())) < 13, "climbs past it: " + say(body));
            }
            assertTrue(past < 6, "swings " + past + " past " + side);
        }
    }

    @Test
    void landsOnAShortStrip() {
        VehicleBody body = flying(24);
        body.setGear(true);
        body.set(new VehicleState(new Vec3(0, 12, 0), VehicleState.facing(0), new Vec3(0, 0, 24), Vec3.ZERO, 0, 0.3));
        double touched = 0;
        for (int i = 0; i < 900 && (touched == 0 || body.state().velocity().length() > 0.5); i++) {
            run(body, fly(body.wheelsDown() > 3 ? -1 : 0, 0, body.state().position().y() > 4 ? -8 : -2), 0.05);
            if (touched == 0 && body.wheelsDown() > 3) {
                touched = body.state().position().z();
            }
        }
        assertTrue(touched > 0 && body.wheelsDown() == 7 && body.state().up().y() > 0.99, say(body));
        assertTrue(body.state().position().z() - touched < 60, "stops within " + (body.state().position().z() - touched));
    }

    /** The pilot can get up and walk about: it goes on as it was, also out of a turn. */
    @Test
    void autopilotKeepsItsWayAndHeight() {
        VehicleBody body = flying(38);
        run(body, fly(0, 60, 8), 3);
        Vec3 way = body.state().velocity().horizontalUnit();
        double height = body.state().position().y();
        Autopilot pilot = new Autopilot(way, height);
        for (int i = 0; i < 60 * 20; i++) {
            run(body, pilot.fly(body.state()), 0.05);
            assertTrue(Math.abs(body.state().position().y() - height) < 25, "strays: " + say(body));
        }
        assertEquals(height, body.state().position().y(), 3, say(body));
        assertTrue(body.state().velocity().horizontalUnit().dot(way) > 0.999 && body.state().up().y() > 0.99, say(body));
        assertTrue(body.state().velocity().length() > 28, say(body));
    }

    @Test
    void isHeavyToTurn() {
        VehicleBody body = flying(40);
        run(body, fly(0, 90, 0), 4);
        assertTrue(body.state().yawDegrees() > 25 && body.state().yawDegrees() < 80, "after 4 s: " + say(body));
        run(body, fly(0, 90, 0), 10);
        assertEquals(90, body.state().yawDegrees(), 4, say(body));
        assertEquals(150, body.state().position().y(), 12, say(body));
    }

    /** It keeps its height on two engines of four, and comes down slowly on one. */
    @Test
    void fliesOnWithEnginesOut() {
        double[] height = new double[5];
        for (int engines = 1; engines <= 4; engines++) {
            VehicleBody body = flying(38);
            body.handle(engines / 4.0, 0);
            for (int i = 0; i < 30 * 20; i++) {
                body.turnRotor(true);
                body.tick(fly(1, 0, 0), flat(body.state()));
            }
            height[engines] = body.state().position().y();
            assertTrue(body.state().up().y() > 0.95, engines + " engines: " + say(body));
        }
        assertEquals(150, height[4], 10);
        assertEquals(150, height[2], 15);
        assertTrue(height[1] < height[2] && height[1] > 40, "on one engine: " + height[1]);
    }

    private static void stop(VehicleDamage damage, int engine) {
        damage.hit(Vehicles.A400M.parts().get(engine).box().middle().add(0, 0, 8), new Vec3(0, 0, -1), 80);
    }

    /** Dead engines on the right pull it round that way: a nuisance, but it still goes where its pilot wants. */
    @Test
    void pullsTowardItsDeadEngines() {
        double[] strays = new double[3];
        for (int dead = 0; dead <= 2; dead++) {
            VehicleDamage damage = new VehicleDamage(Vehicles.A400M);
            for (int i = 0; i < dead; i++) {
                stop(damage, 3 - i);
                assertTrue(damage.isBroken(3 - i), "engine " + (3 - i));
            }
            VehicleBody body = flying(38);
            body.handle(damage.power(), 0);
            body.pullUnevenly(damage.lopsided());
            run(body, fly(1, 0, 0), 5);
            strays[dead] = body.state().yawDegrees();
            for (double side : new double[]{-80, 80}) {
                VehicleBody turns = flying(38);
                turns.handle(damage.power(), 0);
                turns.pullUnevenly(damage.lopsided());
                run(turns, fly(1, side, 0), 9);
                assertEquals(side, turns.state().yawDegrees(), 25, dead + " dead, turned " + side + ": " + say(turns));
                assertTrue(turns.state().position().y() > 125, dead + " dead, turned " + side + ": " + say(turns));
            }
        }
        assertEquals(0, strays[0], 0.2);
        assertTrue(strays[1] > 1.5 && strays[2] > strays[1] + 1 && strays[2] < 9, strays[1] + " and " + strays[2]);
    }

    @Test
    void enginesOutOnBothSidesPullStraight() {
        VehicleDamage damage = new VehicleDamage(Vehicles.A400M);
        stop(damage, 0);
        stop(damage, 3);
        assertEquals(0, damage.lopsided(), 0.05);
        assertEquals(0, new VehicleDamage(Vehicles.GRIPEN).lopsided(), 1e-9);
    }

    @Test
    void fitsTheLargestZone() {
        assertTrue(BuildZone.between(0, 0, 0, 35, 0, 37).fits(Vehicles.A400M, 0));
        assertTrue(!BuildZone.between(0, 0, 0, 31, 0, 31).fits(Vehicles.A400M, 0));
    }

    /** With the longest load aboard there is still a way out, up front. */
    @Test
    void crewDoorIsClearOfAnyLoad() {
        RampSpec ramp = Vehicles.A400M.ramp().orElseThrow();
        RampSpec.CrewDoor door = ramp.crewDoor().orElseThrow();
        for (VehicleSpec load : List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY)) {
            if (Hold.fits(Vehicles.A400M, load)) {
                double length = load.bounds().maxZ() - load.bounds().minZ();
                assertTrue(ramp.aisle().minZ() + length < door.left().middle().z() - 0.3, load.id() + " stands in front of it");
            }
        }
        Vec3 eyes = new Vec3(0, 2.77, 8.7);
        assertTrue(door.struck(eyes, new Vec3(1, -0.3, 0).normalize(), 1) < 2, "the left one");
        assertTrue(door.struck(eyes, new Vec3(-1, -0.3, 0).normalize(), -1) < 2, "the right one");
        assertEquals(Double.POSITIVE_INFINITY, door.struck(eyes, new Vec3(0, 0, -1), 1), "looking back down the hold");
    }

    /** From the hold up the steps to the pilots and back down, feet on the floor all the way. */
    @Test
    void cockpitIsReachedOnFoot() {
        RampSpec ramp = Vehicles.A400M.ramp().orElseThrow();
        Vec3 feet = new Vec3(0.2, 1.15, 5);
        for (int i = 0; i < 60; i++) {
            feet = step(ramp, feet, 0.216);
        }
        assertEquals(2.45, feet.y(), 1e-6, "on the floor of the cockpit");
        assertTrue(feet.z() > 12.4 && feet.z() < 13, "behind the seats, not at " + feet);
        assertTrue(ramp.isIn(feet, false, 0), "still aboard");
        assertEquals(feet.y(), ramp.besideSeat(Vehicles.A400M.seats().getFirst(), 0.3).y(), 0.02, "pilots get up in there too");
        for (int i = 0; i < 60; i++) {
            feet = step(ramp, feet, -0.216);
        }
        assertEquals(1.15, feet.y(), 1e-6, "back in the hold");
    }

    private static Vec3 step(RampSpec ramp, Vec3 feet, double ahead) {
        RampSpec.Footing next = ramp.walk(feet.add(0, 0, ahead), 0.3, 1.8, false, true);
        assertTrue(next != null && next.inside(), "lost at " + feet);
        assertEquals(ramp.floorAt(next.feet()), next.feet().y(), 1e-6, "off the floor at " + next.feet());
        return next.feet();
    }

    /** Beside the way through there is a wall, however hard somebody is thrown at it. */
    @Test
    void wallBesideTheStepsHolds() {
        RampSpec ramp = Vehicles.A400M.ramp().orElseThrow();
        for (double far = 0.05; far < 0.9; far += 0.1) {
            Vec3 at = ramp.walk(new Vec3(1.4, 1.15, 8.9 + far), 0.3, 1.8, false, true).feet();
            assertTrue(at.z() < 8.91 || Math.abs(at.x()) < 0.46, "in the wall at " + at);
        }
        Vec3 up = ramp.walk(new Vec3(2.4, 2.45, 14), 0.3, 1.8, false, true).feet();
        assertTrue(up.x() < 1.21 && up.z() < 12.56, "through the cockpit's wall at " + up);
    }
}
