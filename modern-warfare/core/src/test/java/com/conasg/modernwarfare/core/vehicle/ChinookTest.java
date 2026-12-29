package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChinookTest {

    private static final VehicleSpec SPEC = Vehicles.CHINOOK;
    private static final RampSpec RAMP = SPEC.ramp().orElseThrow();
    private static final RotorSpec ROTOR = SPEC.rotor().orElseThrow();
    private static final DriverInput AHEAD = new DriverInput(1, 0, false);

    private static Ground flat(VehicleState s) {
        List<Box> boxes = new ArrayList<>();
        for (int x = -12; x <= 12 && s.position().y() < 12; x++) {
            for (int z = -14; z <= 14; z++) {
                int cx = (int) Math.floor(s.position().x()) + x;
                int cz = (int) Math.floor(s.position().z()) + z;
                boxes.add(new Box(cx, -1, cz, cx + 1, 0, cz + 1));
            }
        }
        return Ground.of(boxes);
    }

    private static VehicleBody at(double height) {
        VehicleBody body = new VehicleBody(SPEC, VehicleState.parked(new Vec3(0, height, 0), VehicleState.facing(0)));
        body.setRotorSpeed(height > 1 ? 1 : 0);
        return body;
    }

    private static void run(VehicleBody body, DriverInput input, double seconds) {
        for (int i = 0; i < seconds * 20; i++) {
            body.turnRotor(true);
            body.tick(input, flat(body.state()));
        }
    }

    @Test
    void standsLevelAndClimbsStraightUp() {
        VehicleBody body = at(0.1);
        run(body, DriverInput.PARKED, 5);
        assertEquals(4, body.wheelsDown());
        assertTrue(body.state().up().y() > 0.999 && Math.abs(body.state().position().y()) < 0.08, body.state().toString());
        run(body, new DriverInput(0, 0, false, 1, 0), 14);
        assertTrue(body.state().position().y() > 20 && body.state().up().y() > 0.99);
    }

    @Test
    void fliesFastAndStopsInAHover() {
        VehicleBody body = at(60);
        run(body, AHEAD, 22);
        assertEquals(47, body.state().forwardSpeed(), 4);
        run(body, DriverInput.NONE, 16);
        assertTrue(body.state().velocity().length() < 0.5, "drifts at " + body.state().velocity().length());
        assertEquals(60, body.state().position().y(), 7);
    }

    /** It has no tail rotor to lose, but it cannot fly on one of its two. */
    @Test
    void needsBothRotors() {
        for (Vec3 hub : ROTOR.hubs()) {
            VehicleDamage damage = new VehicleDamage(SPEC);
            assertFalse(damage.isLost(PartSpec.Kind.ROTOR));
            damage.hit(hub.add(4, 0.05, 0), new Vec3(-1, 0, 0), 200);
            assertTrue(damage.isLost(PartSpec.Kind.ROTOR));
        }
        VehicleBody body = at(100);
        body.loseRotors(false, true);
        run(body, DriverInput.NONE, 4);
        assertTrue(Math.abs(body.state().spin().y()) < 0.1, "spins");
    }

    @Test
    void bothRotorsCutAndNeitherIsLow() {
        VehicleState parked = VehicleState.parked(Vec3.ZERO, VehicleState.facing(0));
        assertTrue(ROTOR.mainReaches(parked, new Vec3(0, 4.6, 14.9), 0) && ROTOR.mainReaches(parked, new Vec3(0, 5.55, -14.9), 0));
        assertFalse(ROTOR.mainReaches(parked, new Vec3(0, 5.55, 14.9), 0) || ROTOR.tailReaches(parked, new Vec3(0, 5.55, -5.9), 0));
        for (double z = -15; z < 15; z += 1) {
            assertFalse(ROTOR.mainReaches(parked, new Vec3(0.5, 2.0, z), 0.3), "it would hit somebody walking up to it");
        }
        // The overlap: the rear blades pass over the front ones
        assertTrue(ROTOR.hub().y() + 0.9 < ROTOR.tail().y() && ROTOR.hub().z() - ROTOR.tail().z() < 2 * ROTOR.radius());
    }

    /** One long room: from the ground over the ramp and between the benches to the pilots, standing up all the way. */
    @Test
    void canBeWalkedThrough() {
        double z = RAMP.hinge().z() - 2.8;
        Vec3 feet = new Vec3(0, 0, z);
        boolean inside = false;
        while (z < 4.9) {
            RampSpec.Footing at = RAMP.walk(new Vec3(feet.x(), feet.y(), z), 0.3, 1.8, true);
            assertNotNull(at, "nothing to stand on at " + z);
            assertTrue(at.feet().y() - feet.y() < 0.15 && at.feet().y() >= feet.y() - 1e-6, "a step at " + z);
            feet = at.feet();
            if (!at.inside()) { // in there nothing pushes them
                assertEquals(0, HullShape.clear(SPEC, VehicleState.parked(Vec3.ZERO, Quat.IDENTITY), feet, 0.3, 1.8).length(), 1e-6, "their head meets the tail at " + z);
            }
            inside |= at.inside();
            z += 0.1;
        }
        assertTrue(inside && !RAMP.isLow(feet, true, 0) && RAMP.isIn(feet, true, 0));
        assertNull(RAMP.walk(new Vec3(0, 0.1, RAMP.hinge().z() - 1.5), 0.3, 1.8, false), "no ramp to walk on while it is up");
        assertTrue(Vehicles.BRADLEY.ramp().orElseThrow().isLow(new Vec3(0, 0.6, -2), true, 0), "people still stoop in a Bradley");
    }

    /** Thrown about in the air, nobody goes through a wall, the floor or the shut ramp. Only the open ramp lets them out. */
    @Test
    void nobodyIsThrownThroughTheWalls() {
        for (Vec3 at : new Vec3[] {new Vec3(2.4, 0.5, 0), new Vec3(-2.4, 2, 1), new Vec3(0, -1.2, 2), new Vec3(0.3, 4, -3), new Vec3(0, 1, 7)}) {
            assertNull(RAMP.walk(at, 0.3, 1.8, true, false), "a stranger there is outside: " + at);
            RampSpec.Footing kept = RAMP.walk(at, 0.3, 1.8, true, true);
            assertTrue(kept != null && kept.inside() && RAMP.isIn(kept.feet(), true, 0), "kept in from " + at);
        }
        assertNotNull(RAMP.walk(new Vec3(0, 0.8, -6), 0.3, 1.8, false, true), "the ramp is shut");
        assertNull(RAMP.walk(new Vec3(0, 0.8, -6), 0.3, 1.8, true, true), "they jump out");
    }

    @Test
    void theRampMeetsTheGroundAndShutsTheTail() {
        double down = Math.toRadians(RAMP.leans() + RAMP.opens());
        double up = Math.toRadians(RAMP.leans());
        assertEquals(0, RAMP.hinge().y() + Math.cos(down) * RAMP.length(), 0.06);
        assertEquals(2.45, RAMP.hinge().y() + Math.cos(up) * RAMP.length(), 0.1);
    }

    @Test
    void theGunsCoverBothSidesAndBehindButNotTheMachine() {
        ArmsSpec arms = SPEC.arms().orElseThrow();
        for (ArmsSpec.DoorGun door : arms.doors()) {
            GunMount mount = new GunMount(door.gun(), door.facing());
            Vec3 out = LauncherSpec.direction(door.facing(), 0);
            for (int i = 0; i < 20; i++) {
                mount.step(Quat.IDENTITY, out.add(0, -0.4, 0).normalize(), false);
            }
            assertEquals(0, mount.off(Quat.IDENTITY, out.add(0, -0.4, 0).normalize()), 1e-6);
            // As far forward, back, up and down as it goes, the barrel ends outside
            for (int corner = 0; corner < 4; corner++) {
                double turn = (corner & 1) == 0 ? door.gun().sideways() : -door.gun().sideways();
                double raise = (corner & 2) == 0 ? door.gun().lowest() : door.gun().highest();
                Vec3 muzzle = door.muzzleAt(turn, raise);
                Vec3 way = LauncherSpec.direction(door.facing() + turn, raise);
                for (Box box : SPEC.hull()) {
                    double hits = box.enteredAt(muzzle.add(way.scale(door.ramp() ? 0.3 : 0.05)), way);
                    assertTrue(hits > 20, "seat " + door.seat() + " shoots at the machine, turned " + turn + ", raised " + raise + ": " + box);
                }
                for (Vec3 hub : ROTOR.hubs()) {
                    double steps = way.y() > 0 ? (hub.y() - muzzle.y()) / way.y() : 1e9;
                    Vec3 at = muzzle.add(way.scale(steps)).sub(hub);
                    assertTrue(steps > 1e8 || Math.hypot(at.x(), at.z()) > ROTOR.radius() * 0.3, "through the hub");
                }
            }
        }
        assertEquals(List.of(ShellKind.BULLET), arms.choices(2, true));
        assertTrue(arms.choices(0, false).isEmpty() && arms.choices(9, false).isEmpty());
    }

    /** Alone, somebody gets from the controls to every gun and back, and never has to go through the benches. */
    @Test
    void onePersonReachesEveryGun() {
        List<Integer> went = new ArrayList<>(List.of(0));
        for (int i = 0; i < 5; i++) {
            int from = went.getLast();
            went.add(SPEC.seatAfter(from, seat -> seat != from));
        }
        assertEquals(List.of(0, 2, 3, 4, 1, 0), went);
        assertEquals(0, SPEC.seatAfter(12, seat -> true));
        assertEquals(4, SPEC.seatAfter(0, seat -> seat > 3));
    }

    @Test
    void everybodyAndEveryChestHasRoom() {
        assertEquals(25, SPEC.seats().size());
        assertEquals(20, SPEC.cargo().size());
        for (int i = 0; i < SPEC.cargo().size(); i++) {
            CargoSpec place = SPEC.cargo().get(i);
            assertTrue(place.box().contains(new Vec3(SPEC.seats().get(place.seat()).hips().x(), 1.0, SPEC.seats().get(place.seat()).hips().z())));
            for (int k = 0; k < i; k++) {
                Box other = SPEC.cargo().get(k).box();
                assertTrue(place.box().minX() >= other.maxX() || other.minX() >= place.box().maxX()
                        || place.box().minZ() >= other.maxZ() || other.minZ() >= place.box().maxZ(), i + " and " + k);
            }
        }
    }

    @Test
    void isBuiltOnABigPad() {
        assertTrue(BuildZone.between(0, 0, 0, 19, 0, 31).fits(SPEC, 0));
        assertFalse(BuildZone.between(0, 0, 0, 17, 0, 31).fits(SPEC, 0));
        assertTrue(BuildZone.between(0, 0, 0, 19, 0, 31).isUsableFrom(new Vec3(-3, 1, 16)));
    }

    /** The lists that tell every game about a vehicle hold 64 numbers at most. */
    @Test
    void everythingAboutItCanBeSent() {
        assertTrue(new VehicleDamage(Vehicles.CHINOOK).packed().size() <= 64, "damage: " + new VehicleDamage(Vehicles.CHINOOK).packed().size());
        assertTrue(Vehicles.CHINOOK.seats().size() <= 64);
    }

    @Test
    void theLargestBayIsLargeEnough() {
        assertTrue(BuildZone.between(0, 0, 0, 31, 0, 19).fits(Vehicles.CHINOOK, 1));
        assertFalse(BuildZone.between(0, 0, 0, 25, 0, 19).fits(Vehicles.CHINOOK, 1));
    }
}
