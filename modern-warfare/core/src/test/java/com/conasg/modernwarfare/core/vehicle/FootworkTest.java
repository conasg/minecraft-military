package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How somebody on their feet in the cabin of a Chinook fares while it flies. */
class FootworkTest {

    private static final RampSpec RAMP = Vehicles.CHINOOK.ramp().orElseThrow();
    private static final double FLOOR = RAMP.aisle().minY();

    /** Somebody who does not take a step of their own. */
    private static final class Passenger {
        private final Footwork work = new Footwork();
        private Vec3 feet;
        private double fastest;
        private double hardest;
        private double lean;
        private boolean out;

        private Passenger(double z) {
            feet = new Vec3(0, FLOOR, z);
        }

        private void tick(VehicleState before, VehicleState now, boolean rampDown) {
            boolean onRamp = feet.z() < RAMP.aisle().minZ() - 0.35;
            Vec3 wanted = work.move(before, now, feet, onRamp ? RAMP.slope() : 0, false);
            RampSpec.Footing at = RAMP.walk(wanted.add(0, -0.004, 0), 0.3, 1.8, rampDown, !onRamp);
            if (at == null) {
                out = true;
                return;
            }
            hardest = Math.max(hardest, work.meet(wanted, at.feet(), !at.inside() || at.feet().y() < FLOOR + 1e-6));
            feet = at.feet();
            fastest = Math.max(fastest, work.slipping().length());
            lean = Math.max(lean, work.leaning().length());
            assertTrue(at.feet().y() < RAMP.aisle().maxY() - 1.8 + 1e-6 && Math.abs(feet.x()) < 1.1, "through a wall: " + feet);
        }

        @Override
        public String toString() {
            return String.format("at %s, slid %.2f, hit %.2f, leant %.3f, out %s", feet, fastest, hardest, lean, out);
        }
    }

    private static Passenger fly(VehicleBody body, Passenger who, DriverInput input, double seconds, boolean rampDown) {
        for (int i = 0; i < seconds * 20 && !who.out; i++) {
            VehicleState before = body.state();
            body.turnRotor(true);
            body.tick(input, Ground.of(java.util.List.of()));
            who.tick(before, body.state(), rampDown);
        }
        return who;
    }

    private static VehicleBody hovering() {
        VehicleBody body = new VehicleBody(Vehicles.CHINOOK, VehicleState.parked(new Vec3(0, 300, 0), VehicleState.facing(0)));
        body.setRotorSpeed(1);
        return body;
    }

    /** Parked on uneven ground they stay where they are, also after a jump. */
    @Test
    void standStillWhileParked() {
        for (double tilt : new double[] {0.1, 3, 9, 15}) {
            VehicleState parked = VehicleState.parked(new Vec3(0, 100, 0), Quat.aroundAxis(new Vec3(1, 0, 0.3).normalize(), Math.toRadians(tilt)));
            Passenger who = new Passenger(0);
            for (int i = 0; i < 400; i++) {
                who.tick(parked, parked, false);
            }
            assertTrue(who.feet.sub(new Vec3(0, FLOOR, 0)).length() < 1e-6, tilt + ": " + who);
            who.feet = who.feet.add(0, 0.3, 0);
            who.work.meet(who.feet, who.feet, false);
            for (int i = 0; i < 60; i++) {
                who.feet = new Vec3(who.feet.x(), Math.max(FLOOR, who.feet.y() - 0.04), who.feet.z()); // the game has them fall
                who.tick(parked, parked, false);
            }
            assertTrue(who.work.slipping().length() < 1e-9 && Math.abs(who.feet.z()) < 0.3, "after a jump, " + tilt + ": " + who);
        }
    }

    /** Steady flight only makes them lean. */
    @Test
    void canStandInNormalFlight() {
        VehicleBody body = hovering();
        Passenger who = new Passenger(0);
        fly(body, who, DriverInput.NONE, 4, true);
        assertEquals(0, who.lean, 0.01);
        fly(body, who, new DriverInput(0, 0, false, 1, 0), 4, true);
        fly(body, who, new DriverInput(0, 0, false, -1, 0), 4, true);
        fly(body, who, new DriverInput(1, 0, false), 12, true);
        assertTrue(!who.out && Math.abs(who.feet.z()) < 1.2 && who.hardest < 0.5, who.toString());
        assertTrue(who.lean > 0.1, "but they feel it: " + who);
    }

    /** Pulling up hard from full speed sends them down the cabin into the back of the cockpit. */
    @Test
    void hardBrakingThrowsThem() {
        VehicleBody body = hovering();
        fly(body, new Passenger(0), new DriverInput(1, 0, false), 10, false);
        Passenger who = fly(body, new Passenger(0), new DriverInput(-1, 0, false), 5, false);
        assertTrue(who.fastest > 2 && !who.out, who.toString());
    }

    /** However wildly it is thrown about, they stay between the walls, the floor and the ceiling. */
    @Test
    void neverGoThroughAWall() {
        java.util.Random random = new java.util.Random(47);
        for (int flight = 0; flight < 20; flight++) {
            VehicleBody body = hovering();
            Passenger who = new Passenger(-4 + flight * 0.4);
            for (int i = 0; i < 12; i++) {
                body.push(new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).scale(Vehicles.CHINOOK.mass() * 12),
                        body.state().toWorld(new Vec3(random.nextGaussian(), 2, random.nextGaussian() * 5)));
                fly(body, who, new DriverInput(random.nextInt(3) - 1, random.nextInt(3) - 1, false), 1, false);
            }
            assertTrue(!who.out && RAMP.isIn(who.feet, false, 0), who.toString());
        }
    }

    /** With the ramp open and the nose high there is nothing to stop them at the back. */
    @Test
    void slideOutOverTheOpenRamp() {
        VehicleState still = VehicleState.parked(new Vec3(0, 100, 0), Quat.IDENTITY);
        VehicleState nose = VehicleState.parked(new Vec3(0, 100, 0), Quat.aroundAxis(new Vec3(1, 0, 0), Math.toRadians(-32)));
        for (boolean down : new boolean[] {true, false}) {
            Passenger who = new Passenger(-3);
            who.tick(still, nose, down);
            for (int i = 0; i < 160 && !who.out; i++) {
                who.tick(nose, nose, down);
            }
            assertEquals(down, who.out, who.toString());
        }
    }

    /** A floor that drops away leaves them in the air, and the ceiling stops them. */
    @Test
    void floatWhenTheFloorDrops() {
        Passenger who = new Passenger(0);
        VehicleState s = VehicleState.parked(new Vec3(0, 200, 0), Quat.IDENTITY);
        double speed = 0;
        double highest = 0;
        for (int i = 0; i < 40; i++) {
            speed -= 18 * 0.05;
            VehicleState next = VehicleState.parked(s.position().add(0, speed * 0.05, 0), Quat.IDENTITY);
            who.tick(s, next, false);
            s = next;
            highest = Math.max(highest, who.feet.y());
        }
        assertTrue(highest > FLOOR + 0.1, "they float to " + highest);
    }
}
