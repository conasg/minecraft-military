package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TracksTest {

    private static final VehicleSpec SPEC = Vehicles.BRADLEY;
    private static final TrackSpec TRACKS = SPEC.tracks().orElseThrow();

    private static int flat(int x, int z) {
        return 0;
    }

    private static Ground around(VehicleState s, IntBinaryOperator height, double grip) {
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
        Ground ground = Ground.of(boxes);
        return new Ground(ground.boxes(), ground.open(), grip, ground.water());
    }

    private static VehicleBody bradley() {
        VehicleBody body = new VehicleBody(SPEC, VehicleState.parked(new Vec3(0.5, 0, 0.5), VehicleState.facing(0)));
        run(body, DriverInput.PARKED, 30, TracksTest::flat);
        return body;
    }

    private static void run(VehicleBody body, DriverInput input, int ticks, IntBinaryOperator height) {
        for (int i = 0; i < ticks; i++) {
            body.tick(input, around(body.state(), height, 1));
        }
    }

    private static double turned(VehicleBody body, DriverInput input, int ticks) {
        double sum = 0;
        for (int i = 0; i < ticks; i++) {
            double yaw = body.state().yawDegrees();
            body.tick(input, around(body.state(), TracksTest::flat, 1));
            double by = body.state().yawDegrees() - yaw;
            sum += by > 180 ? by - 360 : by < -180 ? by + 360 : by;
        }
        return sum;
    }

    @Test
    void standsStillAndLevel() {
        VehicleBody body = bradley();
        assertEquals(0, body.state().position().y(), 0.08);
        assertTrue(body.state().up().y() > 0.999);
        assertTrue(body.state().velocity().length() < 0.05);
        assertEquals(12, body.wheelsDown());
    }

    @Test
    void turnsWhereItStands() {
        VehicleBody body = bradley();
        Vec3 from = body.state().position();
        double left = turned(body, new DriverInput(0, 1, false), 60);
        assertTrue(left < -130 && left > -220, "turned " + left); // Minecraft counts to the right
        assertTrue(body.state().position().horizontalDistance(from) < 0.5, "wandered off");
        double right = turned(body, new DriverInput(0, -1, false), 80);
        assertTrue(right > 130, "turned back " + right);
        turned(body, DriverInput.PARKED, 20);
        assertTrue(Math.abs(turned(body, DriverInput.PARKED, 40)) < 1, "keeps turning");
    }

    @Test
    void drivesStraightAndTurnsOnTheMove() {
        VehicleBody body = bradley();
        double drift = turned(body, new DriverInput(1, 0, false), 300);
        double speed = body.state().forwardSpeed();
        assertTrue(speed > 14 && speed < 18, "speed " + speed);
        assertTrue(Math.abs(drift) < 1, "drifted " + drift);
        double turn = turned(body, new DriverInput(1, -1, false), 60);
        assertTrue(turn > 50 && turn < 150, "turned " + turn);
        assertTrue(body.state().up().y() > 0.95, "leaned over");
        assertTrue(body.state().forwardSpeed() > 8, "lost its speed: " + body.state().forwardSpeed());
        double slip = body.state().rotation().inverse().rotate(body.state().velocity()).x();
        assertTrue(Math.abs(slip) < 2, "slid sideways at " + slip);
    }

    @Test
    void crossesATrenchAndClimbsSteps() {
        VehicleBody body = bradley();
        double lowest = 0;
        for (int i = 0; i < 160; i++) {
            run(body, new DriverInput(0.6, 0, false), 1, (x, z) -> z == 12 || z == 13 ? -4 : 0);
            lowest = Math.min(lowest, body.state().position().y());
        }
        assertTrue(body.state().position().z() > 18, "stuck at " + body.state().position());
        assertTrue(lowest > -0.7, "fell in as far as " + lowest);
        body = bradley();
        run(body, new DriverInput(1, 0, false), 240, (x, z) -> Math.clamp((z - 8) / 2, 0, 5));
        assertTrue(body.state().position().y() > 4.5, "stuck at " + body.state().position());
    }

    @Test
    void softGroundHardlySlowsIt() {
        VehicleBody body = bradley();
        VehicleBody truck = new VehicleBody(Vehicles.UTILITY_TRUCK, body.state());
        for (int i = 0; i < 40; i++) {
            body.tick(new DriverInput(1, 0, false), around(body.state(), TracksTest::flat, 0.15));
            truck.tick(new DriverInput(1, 0, false), around(truck.state(), TracksTest::flat, 0.15));
        }
        assertTrue(body.state().forwardSpeed() > truck.state().forwardSpeed() * 1.2,
                body.state().forwardSpeed() + " and " + truck.state().forwardSpeed());
    }

    @Test
    void goesRoundInCirclesWithoutATrack() {
        VehicleDamage damage = new VehicleDamage(SPEC);
        int left = SPEC.parts().stream().map(PartSpec::id).toList().indexOf("track_left");
        while (!damage.isBroken(left)) {
            damage.hit(new Vec3(5, 0.4, 0), new Vec3(-1, 0, 0), 30);
        }
        assertEquals(0b010101010101, damage.flatWheels());
        VehicleBody body = bradley();
        body.handle(1, damage.flatWheels());
        double turn = turned(body, new DriverInput(1, 0, false), 100);
        assertTrue(turn < -30, "turned " + turn);
        assertTrue(body.state().velocity().length() < 8);
    }

    @Test
    void theTrackLiesOnTheGroundAndRunsRound() {
        VehicleBody body = bradley();
        double[] pressed = new double[12];
        VehicleBody.restWheels(SPEC, body.state(), around(body.state(), TracksTest::flat, 1), 0, pressed);
        TrackPath path = new TrackPath(SPEC, TRACKS, 1, pressed);
        assertTrue(path.length() > 11 && path.length() < 14, "length " + path.length());
        List<TrackPath.Link> links = path.links(TRACKS.links(), 0);
        assertEquals(TRACKS.links(), links.size());
        double pitch = path.length() / TRACKS.links();
        for (int i = 0; i < links.size(); i++) {
            TrackPath.Link a = links.get(i);
            TrackPath.Link b = links.get((i + 1) % links.size());
            double gap = Math.hypot(a.z() - b.z(), a.y() - b.y());
            assertTrue(gap <= pitch + 1e-6 && gap > pitch * 0.9, "gap " + gap);
            double under = body.state().toWorld(new Vec3(0, a.y(), a.z())).y() - TRACKS.shoe() / 2;
            assertTrue(under > -0.02, "link " + i + " is underground at " + under);
        }
        long down = links.stream().filter(l -> Math.abs(l.angle()) < 0.05 && l.y() < 0.1).count();
        assertTrue(down >= 24, down + " links on the ground");
        // Driving forwards, a link on the ground goes back past the hull
        TrackPath.Link still = links.stream().filter(l -> l.y() < 0.1 && Math.abs(l.z()) < 0.1).findFirst().orElseThrow();
        assertTrue(path.links(TRACKS.links(), 0.05).stream().anyMatch(
                l -> l.y() < 0.1 && Math.abs(l.z() - (still.z() - 0.05)) < 1e-6));
    }

    @Test
    void theTrackFollowsAWheelOverABump() {
        double[] pressed = new double[12];
        pressed[4] = 0.4;
        for (TrackPath.Link link : new TrackPath(SPEC, TRACKS, 1, pressed).links(TRACKS.links(), 0.3)) {
            assertTrue(link.y() > -0.2 && link.y() < 1.3 && Math.abs(link.z()) < 3.2, "astray at " + link);
        }
    }
}
