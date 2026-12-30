package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the ground does to a plane that comes down on it too hard. */
class HardLandingTest {

    private static Ground flat(VehicleState s) {
        List<Box> boxes = new ArrayList<>();
        int cx = (int) Math.floor(s.position().x());
        int cz = (int) Math.floor(s.position().z());
        for (int x = cx - 22; x <= cx + 22 && s.position().y() < 30; x++) {
            for (int z = cz - 22; z <= cz + 22; z++) {
                boxes.add(new Box(x, -1, z, x + 1, 0, z + 1));
            }
        }
        return Ground.of(boxes);
    }

    /** Flies it into the ground, and says how hard that was for it. */
    private static double dive(VehicleSpec spec, double degrees, double speed, boolean wheels) {
        double a = Math.toRadians(degrees);
        Vec3 way = new Vec3(0, -Math.sin(a), Math.cos(a));
        VehicleBody body = new VehicleBody(spec, new VehicleState(new Vec3(0, 22, 0), Quat.aroundAxis(new Vec3(1, 0, 0), wheels ? 0 : a),
                way.scale(speed), Vec3.ZERO, 0, WingSpec.DRY));
        body.setRotorSpeed(1);
        body.setGear(wheels);
        double hardest = 0;
        for (int i = 0; i < 100; i++) {
            VehicleState was = body.state();
            body.turnRotor(true);
            body.tick(DriverInput.flying(0, 0, false, way), flat(was));
            VehicleState now = body.state();
            Vec3 felt = Impact.felt(spec, was.velocity(), now.velocity().sub(was.velocity()));
            hardest = Math.max(hardest, new VehicleDamage(spec).jolt(now.rotation().inverse().rotate(felt)));
        }
        return hardest;
    }

    @Test
    void divingIntoTheGroundIsTheEnd() {
        for (VehicleSpec spec : List.of(Vehicles.A400M, Vehicles.GRIPEN, Vehicles.TB2)) {
            for (double degrees : new double[]{25, 30, 45, 70, 88}) {
                for (double speed : new double[]{40, 50, 60}) {
                    double hard = dive(spec, degrees, speed, false);
                    assertTrue(Impact.smashes(spec, hard, false), spec.id() + " at " + degrees + " degrees and " + speed + ": " + hard);
                }
            }
        }
    }

    @Test
    void landingBadlyIsNot() {
        for (VehicleSpec spec : List.of(Vehicles.A400M, Vehicles.GRIPEN, Vehicles.TB2)) {
            assertEquals(0, dive(spec, 8, 26, true), spec.id() + " on its wheels");
            assertFalse(Impact.smashes(spec, dive(spec, 10, 30, false), false), spec.id() + " on its belly");
        }
    }

    /** Turning and pulling as hard as it can must never look like a blow. */
    @Test
    void hardTurnsAreNoBlow() {
        VehicleBody body = new VehicleBody(Vehicles.GRIPEN, new VehicleState(new Vec3(0, 400, 0), VehicleState.facing(0), new Vec3(0, 0, 80), Vec3.ZERO, 0, 1));
        body.setRotorSpeed(1);
        body.setGear(false);
        for (int i = 0; i < 600; i++) {
            Vec3 aim = i / 40 % 2 == 0 ? new Vec3(1, -0.9, 0) : new Vec3(-1, 0.9, 0.3);
            Vec3 was = body.state().velocity();
            body.turnRotor(true);
            body.tick(DriverInput.flying(1, 0, false, aim.normalize()), Ground.of(List.of()));
            Vec3 change = body.state().velocity().sub(was);
            assertEquals(change.length(), Impact.felt(Vehicles.GRIPEN, was, change).length(), 1e-9, "at tick " + i);
        }
    }
}
