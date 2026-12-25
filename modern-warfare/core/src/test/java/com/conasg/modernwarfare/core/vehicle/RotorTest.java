package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RotorTest {

    private static final DriverInput UP = new DriverInput(0, 0, false, 1, 0);
    private static final DriverInput DOWN = new DriverInput(0, 0, false, -1, 0);
    private static final DriverInput AHEAD = new DriverInput(1, 0, false);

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

    private static VehicleBody at(double height) {
        VehicleBody body = new VehicleBody(Vehicles.APACHE, VehicleState.parked(new Vec3(0, height, 0), VehicleState.facing(0)));
        body.setRotorSpeed(height > 1 ? 1 : 0);
        return body;
    }

    private static void run(VehicleBody body, DriverInput input, double seconds, boolean running) {
        for (int i = 0; i < seconds * 20; i++) {
            body.turnRotor(running);
            body.tick(input, flat(body.state()));
        }
    }

    @Test
    void standsLevelOnItsWheels() {
        VehicleBody body = at(0.1);
        run(body, DriverInput.PARKED, 5, false);
        assertEquals(3, body.wheelsDown());
        assertTrue(body.state().up().y() > 0.998, "leans: " + body.state().up());
        assertTrue(body.state().velocity().length() < 0.05);
    }

    @Test
    void waitsForItsRotorAndThenClimbs() {
        VehicleBody body = at(0.1);
        run(body, UP, 3, true);
        assertTrue(body.state().position().y() < 0.5, "left the ground too soon");
        run(body, UP, 10, true);
        assertTrue(body.state().position().y() > 20, "height " + body.state().position().y());
        assertTrue(body.state().up().y() > 0.99);
    }

    @Test
    void hoversWhenLeftAlone() {
        VehicleBody body = at(60);
        run(body, AHEAD, 8, true);
        run(body, DriverInput.NONE, 12, true);
        double height = body.state().position().y();
        assertTrue(body.state().velocity().length() < 0.5, "drifts at " + body.state().velocity().length());
        assertEquals(60, height, 6);
    }

    @Test
    void reachesItsTopSpeedNoseDown() {
        VehicleBody body = at(60);
        run(body, AHEAD, 2, true);
        assertTrue(body.state().forward().y() < -0.2, "nose " + body.state().forward().y());
        run(body, AHEAD, 18, true);
        assertEquals(45, body.state().forwardSpeed(), 4);
        assertEquals(60, body.state().position().y(), 6);
    }

    @Test
    void leansIntoATurnWithoutSliding() {
        VehicleBody body = at(60);
        run(body, AHEAD, 12, true);
        run(body, new DriverInput(1, 1, false), 3, true);
        VehicleState s = body.state();
        Vec3 left = Vec3.UP.cross(s.forward().horizontalUnit());
        assertTrue(s.up().dot(left) > 0.3, "bank " + s.up().dot(left));
        assertTrue(s.spin().y() > 0.2, "turns " + s.spin().y());
        assertTrue(Math.abs(s.velocity().dot(left)) < 6, "slides " + s.velocity().dot(left));
        assertEquals(60, s.position().y(), 8);
    }

    @Test
    void slidesSidewaysWithoutTurning() {
        VehicleBody body = at(60);
        run(body, new DriverInput(0, 0, false, 0, 1), 5, true);
        assertTrue(body.state().position().x() > 25, "went " + body.state().position().x());
        assertEquals(0, body.state().yawDegrees(), 5);
    }

    @Test
    void landsGently() {
        VehicleBody body = at(25);
        run(body, DOWN, 6, true);
        assertTrue(body.wheelsDown() == 3 && body.state().up().y() > 0.99);
        assertTrue(new VehicleDamage(Vehicles.APACHE).jolt(new Vec3(0, 9, 0)) == 0, "a landing should do no harm");
    }

    /** With a dead engine it comes down at a speed a good pilot can walk away from. */
    @Test
    void glidesDownWithoutAnEngine() {
        VehicleBody body = at(80);
        body.handle(0, 0);
        double fastest = 0;
        while (body.state().position().y() > 12) {
            run(body, DriverInput.NONE, 0.05, false);
            fastest = Math.max(fastest, -body.state().velocity().y());
        }
        assertTrue(fastest > 5 && fastest < 10, "falls at " + fastest);
        assertTrue(body.rotorSpeed() > 0.75, "rotor " + body.rotorSpeed());
        double hardest = 0;
        for (int i = 0; i < 80 && body.wheelsDown() == 0; i++) {
            run(body, UP, 0.05, false);
            hardest = -body.state().velocity().y();
        }
        assertTrue(hardest < 4.5, "lands at " + hardest);
    }

    @Test
    void cannotHangInTheAirWithoutAnEngine() {
        VehicleBody body = at(200);
        body.handle(0, 0);
        run(body, UP, 14, false);
        assertTrue(body.rotorSpeed() < 0.82 && body.state().velocity().y() < -4.5,
                "rotor " + body.rotorSpeed() + ", falls at " + -body.state().velocity().y());
    }

    @Test
    void spinsWithoutItsTailRotor() {
        VehicleBody body = at(100);
        body.loseRotors(false, true);
        run(body, DriverInput.NONE, 4, true);
        assertTrue(Math.abs(body.state().spin().y()) > 2.5, "spins " + body.state().spin().y());
    }

    @Test
    void fallsWithoutItsMainRotor() {
        VehicleBody body = at(100);
        body.loseRotors(true, false);
        run(body, UP, 2, true);
        assertTrue(body.state().velocity().y() < -20);
    }

    @Test
    void fliesOnWithOneEngine() {
        VehicleDamage damage = new VehicleDamage(Vehicles.APACHE);
        damage.hit(new Vec3(5, 2.3, -1), new Vec3(-1, 0, 0), 60);
        assertEquals(0.5, damage.power(), 0.01);
        VehicleBody body = at(60);
        body.handle(damage.power(), 0);
        run(body, DriverInput.NONE, 5, true);
        assertEquals(60, body.state().position().y(), 2);
    }

    /** Too weak to hover, it settles slowly, but keeps its height while it flies on. */
    @Test
    void limpsHomeOnWeakEngines() {
        VehicleBody hover = at(100);
        hover.handle(0.35, 0);
        run(hover, DriverInput.NONE, 10, true);
        assertTrue(hover.state().velocity().y() < -0.8 && hover.state().velocity().y() > -4, "sinks at " + hover.state().velocity().y());
        VehicleBody going = at(100);
        run(going, AHEAD, 8, true);
        going.handle(0.35, 0);
        double height = going.state().position().y();
        run(going, AHEAD, 10, true);
        assertEquals(height, going.state().position().y(), 5);
    }

    /** One missile rarely destroys it at once, seldom leaves it fit to fight, and never does quite the same twice. */
    @Test
    void aMissileBringsItDownInDifferentWays() {
        int spins = 0;
        int glides = 0;
        int falls = 0;
        int flies = 0;
        for (int seed = 0; seed < 400; seed++) {
            VehicleDamage damage = new VehicleDamage(Vehicles.APACHE);
            damage.blast(new Vec3(3, -3, seed % 8 - 4), d -> 90 * Math.pow(5.5 / Math.max(1, d), 1.5));
            damage.shrapnel(new Vec3(3, -3, seed % 8 - 4), 26, 27, new java.util.Random(seed));
            if (damage.isLost(PartSpec.Kind.ROTOR) || damage.isWreck()) {
                falls++;
            } else if (damage.isLost(PartSpec.Kind.TAIL_ROTOR)) {
                spins++;
            } else if (damage.power() <= 0) {
                glides++;
            } else {
                flies++;
            }
        }
        String all = "falls " + falls + ", spins " + spins + ", glides " + glides + ", flies on " + flies;
        assertTrue(falls > 8 && spins > 20 && glides > 40 && flies > 40 && flies < 320, all);
        System.out.println(all);
    }

    @Test
    void aWreckKeepsGoingTheWayItWas() {
        VehicleBody body = at(60);
        run(body, AHEAD, 10, true);
        body.loseRotors(true, true);
        double from = body.state().position().z();
        while (body.wheelsDown() == 0 && body.state().position().y() > 1) {
            run(body, DriverInput.PARKED, 0.05, false);
        }
        assertTrue(body.state().position().z() - from > 60, "carried " + (body.state().position().z() - from));
    }

    /** The bay must leave room for the blades, not only the hull. */
    @Test
    void isBuiltWhereItsBladesCanTurn() {
        assertFalse(BuildZone.between(0, 0, 0, 11, 0, 23).fits(Vehicles.APACHE, 0));
        assertTrue(BuildZone.between(0, 0, 0, 15, 0, 23).fits(Vehicles.APACHE, 0));
    }
}
