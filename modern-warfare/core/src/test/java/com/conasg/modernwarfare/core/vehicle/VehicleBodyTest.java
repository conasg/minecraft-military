package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VehicleBodyTest {

    private static final DriverInput GO = new DriverInput(1, 0, false);

    /** Columns of blocks around the truck whose tops are at the given heights. */
    private static Ground around(VehicleState s, IntBinaryOperator height) {
        List<Box> boxes = new ArrayList<>();
        int cx = (int) Math.floor(s.position().x());
        int cy = (int) Math.floor(s.position().y());
        int cz = (int) Math.floor(s.position().z());
        for (int x = cx - 7; x <= cx + 7; x++) {
            for (int z = cz - 7; z <= cz + 7; z++) {
                int top = height.applyAsInt(x, z);
                for (int y = Math.min(top, cy) - 4; y < top; y++) {
                    boxes.add(new Box(x, y, z, x + 1, y + 1, z + 1));
                }
            }
        }
        return Ground.of(boxes);
    }

    private static VehicleBody truck(double x, double y, double z, double yaw) {
        return new VehicleBody(Vehicles.UTILITY_TRUCK,
                VehicleState.parked(new Vec3(x, y, z), VehicleState.facing(yaw)));
    }

    private static void run(VehicleBody body, DriverInput input, int ticks, IntBinaryOperator height) {
        for (int i = 0; i < ticks; i++) {
            body.tick(input, around(body.state(), height));
        }
    }

    /** Two vehicles moved by different computers: each hears where the other is {@code late} ticks afterwards. */
    private static final class Pair {
        private final VehicleBody a;
        private final VehicleBody b;
        private final int late;
        private final Encounters ofA = new Encounters();
        private final Encounters ofB = new Encounters();
        private final List<VehicleState> pathA = new ArrayList<>();
        private final List<VehicleState> pathB = new ArrayList<>();

        Pair(VehicleBody a, VehicleBody b, int late) {
            this.a = a;
            this.b = b;
            this.late = late;
        }

        void run(DriverInput input, int ticks) {
            for (int i = 0; i < ticks; i++) {
                pathA.add(a.state());
                pathB.add(b.state());
                ofA.tick(a, input, around(a.state(), (x, z) -> 0), List.of(heard(b, pathB)));
                ofB.tick(b, DriverInput.PARKED, around(b.state(), (x, z) -> 0), List.of(heard(a, pathA)));
            }
        }

        private Encounters.Other heard(VehicleBody body, List<VehicleState> path) {
            int at = Math.max(0, path.size() - 1 - late);
            return new Encounters.Other(1, body.spec(), path.get(at), path.get(Math.max(0, at - 1)).velocity());
        }
    }

    /** How deep the corners of one hull are inside the other. */
    private static double overlap(VehicleBody a, VehicleBody b) {
        double deepest = 0;
        for (Box box : a.spec().hull()) {
            for (double x : new double[] {box.minX(), 0, box.maxX()}) {
                for (double y : new double[] {box.minY(), box.maxY()}) {
                    for (double z = box.minZ(); z <= box.maxZ(); z += (box.maxZ() - box.minZ()) / 8) {
                        Vec3 p = b.state().toLocal(a.state().toWorld(new Vec3(x, y, z)));
                        for (Box o : b.spec().hull()) {
                            if (o.contains(p)) {
                                deepest = Math.max(deepest, Math.min(Math.min(p.x() - o.minX(), o.maxX() - p.x()),
                                        Math.min(p.z() - o.minZ(), o.maxZ() - p.z())));
                            }
                        }
                    }
                }
            }
        }
        return deepest;
    }

    @Test
    void vehiclesDoNotDriveThroughEachOther() {
        for (double yaw : new double[] {0, 90, 37, 180, 1, 91}) {
            int late = (int) yaw % 2 * 3; // as if over a slow connection
            VehicleBody parked = truck(0.5, 0, 12, yaw);
            VehicleBody rammer = new VehicleBody(Vehicles.UTILITY_TRUCK, new VehicleState(new Vec3(0.9, 0, 0.5),
                    VehicleState.facing(0), new Vec3(0, 0, 15), Vec3.ZERO, 0, 1));
            Pair pair = new Pair(rammer, parked, late);
            double worst = 0;
            double hardest = 0;
            for (int i = 0; i < 100; i++) {
                double speed = parked.state().velocity().length();
                pair.run(i < 20 ? GO : DriverInput.PARKED, 1);
                worst = Math.max(worst, Math.max(overlap(rammer, parked), overlap(parked, rammer)));
                hardest = Math.max(hardest, parked.state().velocity().length() - speed);
            }
            assertTrue(hardest > 3 && hardest < 15, "yaw " + yaw + ": struck at " + hardest);
            // Over a slow connection the news of the crash itself comes late
            assertTrue(worst < (late == 0 ? 0.6 : 1.4), "yaw " + yaw + ": " + worst + " inside each other");
            assertTrue(overlap(rammer, parked) < 0.1 && overlap(parked, rammer) < 0.1, "yaw " + yaw + ": still inside");
            assertTrue(parked.state().position().z() > 12.5, "yaw " + yaw + ": it was shoved along");
            assertTrue(parked.state().position().y() < 1 && rammer.state().position().y() < 2.0, "yaw " + yaw);
        }
    }

    @Test
    void theHeavierVehicleGivesLess() {
        VehicleBody lorry = new VehicleBody(Vehicles.LARS, VehicleState.parked(new Vec3(0.5, 0, 12), VehicleState.facing(90)));
        VehicleBody light = truck(0.5, 0, 12, 90);
        for (VehicleBody hit : List.of(lorry, light)) {
            VehicleBody rammer = new VehicleBody(Vehicles.UTILITY_TRUCK, new VehicleState(new Vec3(0.5, 0, 0.5),
                    VehicleState.facing(0), new Vec3(0, 0, 14), Vec3.ZERO, 0, 1));
            Pair pair = new Pair(rammer, hit, 0);
            pair.run(GO, 18);
            pair.run(DriverInput.PARKED, 60);
        }
        assertTrue(lorry.state().position().z() < light.state().position().z() - 0.2,
                lorry.state().position() + " and " + light.state().position());
    }

    /** While somebody drives, the server only hears where a vehicle is. Then they get out, and it takes over. */
    @Test
    void staysPutWhenTheServerTakesOver() {
        for (VehicleSpec spec : List.of(Vehicles.UTILITY_TRUCK, Vehicles.HIMARS, Vehicles.BRADLEY)) {
            VehicleBody driven = new VehicleBody(spec, VehicleState.parked(new Vec3(0.5, 2, 0.5), VehicleState.facing(0)));
            run(driven, DriverInput.PARKED, 60, (x, z) -> 2);
            VehicleBody server = new VehicleBody(spec, VehicleState.parked(new Vec3(0.5, 0, 0.5), VehicleState.facing(0)));
            run(server, DriverInput.PARKED, 20, (x, z) -> 0);
            server.set(driven.state());
            for (int i = 0; i < 30; i++) {
                run(server, DriverInput.PARKED, 1, (x, z) -> 2);
                assertEquals(driven.state().position().y(), server.state().position().y(), 0.02, spec.id() + " after " + i);
            }
        }
    }

    @Test
    void vehiclesParkedSideBySideStayPut() {
        VehicleBody a = truck(0.5, 0, 0.5, 0);
        VehicleBody b = truck(3.05, 0, 0.5, 0);
        new Pair(a, b, 0).run(DriverInput.PARKED, 100);
        assertTrue(a.state().velocity().length() < 0.03 && b.state().velocity().length() < 0.03);
        assertEquals(2.55, b.state().position().x() - a.state().position().x(), 0.1);
    }

    @Test
    void sitsStillOnItsSprings() {
        VehicleBody body = truck(0.5, 0.5, 0.5, 30);
        run(body, DriverInput.PARKED, 80, (x, z) -> 0);
        assertEquals(4, body.wheelsDown());
        assertTrue(body.state().velocity().length() < 0.02, "still moving " + body.state().velocity());
        assertEquals(0, body.state().position().y(), 0.08);
        assertTrue(body.state().up().y() > 0.9995);
        for (int i = 0; i < 4; i++) {
            assertTrue(body.compression(i) > 0.05 && body.compression(i) < 0.35, "wheel " + body.compression(i));
        }
    }

    @Test
    void picksUpSpeedStopsAndReverses() {
        VehicleBody body = truck(0.5, 0, 0.5, 0);
        run(body, GO, 60, (x, z) -> 0);
        double three = body.state().forwardSpeed();
        assertTrue(three > 9 && three < 16, "after 3 s: " + three);
        run(body, GO, 400, (x, z) -> 0);
        assertTrue(body.state().forwardSpeed() > 18, "top speed " + body.state().forwardSpeed());
        double from = body.state().position().z();
        run(body, new DriverInput(-1, 0, false), 45, (x, z) -> 0);
        double stopped = body.state().position().z() - from;
        assertTrue(stopped > 8 && stopped < 28, "stopped in " + stopped);
        run(body, new DriverInput(-1, 0, false), 80, (x, z) -> 0);
        assertTrue(body.state().forwardSpeed() < -3 && body.state().forwardSpeed() > -7);
    }

    @Test
    void turnsLeftWithoutTippingOver() {
        VehicleBody body = truck(0.5, 0, 0.5, 0);
        run(body, GO, 60, (x, z) -> 0);
        double yaw = body.state().yawDegrees();
        double lean = 1;
        for (int i = 0; i < 30; i++) {
            run(body, new DriverInput(1, 1, false), 1, (x, z) -> 0);
            lean = Math.min(lean, body.state().up().y());
        }
        double turned = yaw - body.state().yawDegrees();
        assertTrue(turned > 30 && turned < 170, "turned " + turned);
        assertTrue(lean > 0.95 && lean < 0.9999, "leaned to " + lean);
    }

    @Test
    void ridesOverOneBlockLedges() {
        for (double yaw : new double[] {0, 20, 45}) {
            VehicleBody body = truck(0.5, 0, 0.5, yaw);
            IntBinaryOperator ledge = (x, z) -> z >= 8 ? 1 : 0;
            double hardest = 0;
            double jolt = 0;
            Vec3 last = body.state().velocity();
            for (int i = 0; i < 120; i++) {
                run(body, new DriverInput(0.5, 0, false), 1, ledge);
                hardest = Math.max(hardest, body.knock());
                jolt = Math.max(jolt, body.state().velocity().sub(last).length() * 20);
                last = body.state().velocity();
            }
            assertTrue(body.state().position().z() > 12, yaw + " got to " + body.state().position());
            assertEquals(1, body.state().position().y(), 0.1);
            assertTrue(hardest < 2, "hull hit at " + hardest);
            assertTrue(jolt < 60, "jolt " + jolt);
        }
    }

    @Test
    void climbsAHillOfBlockSteps() {
        VehicleBody body = truck(0.5, 0, 0.5, 0);
        run(body, GO, 240, (x, z) -> Math.clamp(Math.floorDiv(z - 6, 2), 0, 20));
        assertTrue(body.state().position().y() > 15, "climbed to " + body.state().position());
        assertTrue(body.state().up().y() > 0.6);
    }

    @Test
    void doesNotClimbACliffAndFallOverBackwards() {
        for (int steps = 0; steps <= 4; steps++) {
            int foot = steps;
            VehicleBody body = truck(0.5, 0, 0.5, 8);
            double lean = 1;
            for (int i = 0; i < 160; i++) {
                run(body, GO, 1, (x, z) -> z < 10 ? 0 : z >= 10 + foot ? 12 : z - 9);
                lean = Math.min(lean, body.state().up().y());
            }
            assertTrue(lean > 0.5, steps + " steps: leaned to " + lean);
            assertTrue(body.state().position().y() < 6, steps + " steps: got to " + body.state().position());
        }
    }

    @Test
    void staysCalmOverHills() {
        double lean = driveAcross((x, z) -> (int) Math.round(1.6 * Math.sin(x * 0.2) + 1.6 * Math.cos(z * 0.15)));
        assertTrue(lean > 0.6, "leaned to " + lean);
    }

    @Test
    void doesNotRollOverOnRoughGround() {
        double lean = driveAcross((x, z) -> (int) Math.round(1.6 * Math.sin(x * 0.35) + 1.6 * Math.cos(z * 0.27)));
        assertTrue(lean > 0.5, "leaned to " + lean);
    }

    private static double driveAcross(IntBinaryOperator rough) {
        VehicleBody body = truck(0.5, 2, 0.5, 15);
        double worst = 1;
        double highest = 0;
        for (int i = 0; i < 400; i++) {
            run(body, new DriverInput(1, Math.sin(i * 0.03) * 0.5, false), 1, rough);
            worst = Math.min(worst, body.state().up().y());
            double above = body.state().position().y()
                    - rough.applyAsInt((int) Math.floor(body.state().position().x()), (int) Math.floor(body.state().position().z()));
            highest = Math.max(highest, above);
        }
        assertTrue(highest < 3.5, "flew to " + highest);
        assertTrue(body.state().position().horizontalLength() > 60, "drove " + body.state().position());
        return worst;
    }

    @Test
    void wallStopsIt() {
        VehicleBody body = truck(0.5, 0, 0.5, 0);
        double hardest = 0;
        for (int i = 0; i < 120; i++) {
            run(body, GO, 1, (x, z) -> z >= 14 ? 4 : 0);
            hardest = Math.max(hardest, body.knock());
        }
        assertTrue(hardest > 5, "hit at " + hardest);
        assertTrue(body.state().position().z() < 11.7, "went in to " + body.state().position());
        assertTrue(body.state().up().y() > 0.85, "ended at " + body.state().up());
    }

    @Test
    void doesNotClimbALedgeItOnlyPassesBeside() {
        VehicleBody body = truck(0.5, 0, 0.5, 0);
        run(body, GO, 60, (x, z) -> x >= 2 ? 1 : 0);
        assertTrue(body.state().up().y() > 0.999, "tilted " + body.state().up());
        assertEquals(0, body.state().position().y(), 0.1);
    }

    @Test
    void headingStaysSteadyOnItsNose() {
        Quat noseDown = VehicleState.facing(40).times(Quat.aroundAxis(new Vec3(1, 0, 0), Math.PI / 2));
        for (double wobble : new double[] {-0.02, 0.02}) {
            VehicleState s = VehicleState.parked(Vec3.ZERO, Quat.aroundAxis(new Vec3(0.6, 0, 0.8), wobble).times(noseDown));
            assertEquals(40, s.yawDegrees(), 3);
        }
        assertEquals(-170, VehicleState.parked(Vec3.ZERO, VehicleState.facing(190)).yawDegrees(), 1e-6);
    }

    @Test
    void peopleAreKeptOutOfTheBodywork() {
        VehicleState s = VehicleState.parked(new Vec3(10, 0, 0), VehicleState.facing(90));
        VehicleSpec spec = Vehicles.UTILITY_TRUCK;
        assertEquals(Vec3.ZERO, HullShape.clear(spec, s, new Vec3(10, 0, 2), 0.3, 1.8));
        Vec3 out = HullShape.clear(spec, s, new Vec3(10, 0, 1.4), 0.3, 1.8);
        assertTrue(out.z() > 0.05 && Math.abs(out.x()) < 1e-6, "pushed " + out);
        assertTrue(HullShape.clear(spec, s, new Vec3(12, 1.3, 0), 0.3, 1.8).y() > 0.1, "stands in the bed");
    }

    @Test
    void engineChangesGear() {
        VehicleSpec.Engine engine = Vehicles.UTILITY_TRUCK.engine();
        int changes = 0;
        double last = 0;
        for (double v = 0; v <= engine.topSpeed(); v += 0.1) {
            double revs = EngineNote.revs(engine, v, 1);
            assertTrue(revs > 0.1 && revs <= 1);
            changes += revs < last - 0.2 ? 1 : 0;
            last = revs;
        }
        assertEquals(engine.gears() - 1, changes);
    }

    @Test
    void landsAfterADrop() {
        VehicleBody body = truck(0.5, 4, 0.5, 0);
        run(body, DriverInput.PARKED, 120, (x, z) -> 0);
        assertEquals(0, body.state().position().y(), 0.1);
        assertTrue(body.state().velocity().length() < 0.05);
    }

    @Test
    void canBeTurnedBackOntoItsWheels() {
        VehicleBody body = new VehicleBody(Vehicles.UTILITY_TRUCK, VehicleState.parked(new Vec3(0.5, 2.6, 0.5),
                Quat.aroundAxis(new Vec3(0, 0, 1), Math.PI)));
        run(body, DriverInput.PARKED, 80, (x, z) -> 0);
        assertTrue(body.isOnItsSide());
        assertTrue(body.state().position().y() > 2, "sank to " + body.state().position());
        body.turnUpright();
        run(body, DriverInput.PARKED, 120, (x, z) -> 0);
        assertTrue(body.state().up().y() > 0.99, "ended " + body.state().up());
        assertEquals(0, body.state().position().y(), 0.1);
    }

    @Test
    void aPushOnOneSideRocksIt() {
        VehicleBody body = truck(0.5, 0, 0.5, 0);
        run(body, DriverInput.PARKED, 60, (x, z) -> 0);
        body.push(new Vec3(-4200 * 3, 0, 0), body.state().toWorld(new Vec3(1.2, 2, 0)));
        double lean = 1;
        for (int i = 0; i < 60; i++) {
            run(body, DriverInput.PARKED, 1, (x, z) -> 0);
            lean = Math.min(lean, body.state().up().y());
        }
        assertTrue(lean < 0.998 && lean > 0.8, "leaned to " + lean);
        assertTrue(body.state().up().y() > 0.999);
    }

    /** The hardest change of speed in one tick, which is what damage goes by. */
    private static double hardestJolt(VehicleBody body, DriverInput input, int ticks, IntBinaryOperator height) {
        double jolt = 0;
        for (int i = 0; i < ticks; i++) {
            Vec3 before = body.state().velocity();
            run(body, input, 1, height);
            jolt = Math.max(jolt, body.state().velocity().sub(before).length());
        }
        return jolt;
    }

    @Test
    void ordinaryDrivingDoesNotHurtIt() {
        double[] jolts = {
            hardestJolt(truck(0.5, 0, 0.5, 0), GO, 160, (x, z) -> z >= 8 ? 1 : 0),
            hardestJolt(truck(0.5, 0, 0.5, 0), GO, 200, (x, z) -> Math.clamp(Math.floorDiv(z - 6, 2), 0, 20)),
            hardestJolt(truck(0.5, 0, 0.5, 0), GO, 240, (x, z) -> (int) Math.round(1.4 * Math.sin(z * 0.35) + Math.sin(x * 0.5))),
            hardestJolt(truck(0.5, 3, 0.5, 0), DriverInput.PARKED, 60, (x, z) -> 0)};
        for (double jolt : jolts) {
            assertTrue(new VehicleDamage(Vehicles.UTILITY_TRUCK).jolt(new Vec3(0, jolt, 0)) < 0.5,
                    "jolts " + java.util.Arrays.toString(jolts));
        }
        double fall = hardestJolt(truck(0.5, 60, 0.5, 0), DriverInput.PARKED, 100, (x, z) -> 0);
        VehicleDamage after = new VehicleDamage(Vehicles.UTILITY_TRUCK);
        after.jolt(new Vec3(0, fall, 0));
        assertTrue(after.isWreck() || after.isBurning(), "a fall of 60 blocks gave " + fall);
    }

    @Test
    void aFlatTyreMakesItLeanAndPull() {
        VehicleBody body = truck(0.5, 0, 0.5, 0);
        body.handle(1, 1);
        run(body, DriverInput.PARKED, 60, (x, z) -> 0);
        assertTrue(body.state().up().y() < 0.9995 && body.state().up().y() > 0.98, "up " + body.state().up());
        run(body, GO, 100, (x, z) -> 0);
        assertTrue(Math.abs(body.state().yawDegrees()) > 1.5, "heading " + body.state().yawDegrees());
        assertTrue(body.state().forwardSpeed() > 5);
        VehicleBody dead = truck(0.5, 0, 0.5, 0);
        dead.handle(0, 0);
        run(dead, GO, 60, (x, z) -> 0);
        assertTrue(Math.abs(dead.state().forwardSpeed()) < 0.3);
    }

    // --- A long, heavy, six-wheeled one ---------------------------------------------------------

    private static VehicleBody lars(double yaw) {
        return new VehicleBody(Vehicles.LARS, VehicleState.parked(new Vec3(0.5, 0, 0.5), VehicleState.facing(yaw)));
    }

    @Test
    void theRocketLorrySitsLevelOnSixWheels() {
        VehicleBody body = lars(30);
        run(body, DriverInput.PARKED, 80, (x, z) -> 0);
        assertEquals(6, body.wheelsDown());
        assertTrue(body.state().velocity().length() < 0.02);
        assertEquals(0, body.state().position().y(), 0.12);
        assertTrue(body.state().up().y() > 0.999, "leans " + body.state().up());
    }

    @Test
    void theRocketLorryDrivesTurnsAndClimbs() {
        VehicleBody body = lars(0);
        run(body, GO, 300, (x, z) -> 0);
        assertTrue(body.state().forwardSpeed() > 14, "top speed " + body.state().forwardSpeed());
        double yaw = body.state().yawDegrees();
        double lean = 1;
        for (int i = 0; i < 40; i++) {
            run(body, new DriverInput(1, 1, false), 1, (x, z) -> 0);
            lean = Math.min(lean, body.state().up().y());
        }
        double turned = yaw - body.state().yawDegrees();
        assertTrue(turned > 15, "turned " + turned);
        assertTrue(lean > 0.94, "leaned to " + lean);

        VehicleBody ledge = lars(20);
        run(ledge, new DriverInput(0.6, 0, false), 200, (x, z) -> z >= 9 ? 1 : 0);
        assertTrue(ledge.state().position().z() > 14, "got to " + ledge.state().position());
        VehicleBody hill = lars(0);
        run(hill, GO, 400, (x, z) -> Math.clamp(Math.floorDiv(z - 8, 2), 0, 12));
        assertTrue(hill.state().position().y() > 9, "climbed to " + hill.state().position());
    }
}
