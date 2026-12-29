package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/** What makes a Leopard different from a Bradley: its weight, its armour, and a gun that is loaded by hand. */
class TankTest {

    private static final VehicleSpec TANK = Vehicles.LEOPARD;
    private static final TurretSpec TURRET = TANK.turret().orElseThrow();
    private static final TrackSpec TRACKS = TANK.tracks().orElseThrow();

    // --- Driving -------------------------------------------------------------------------------

    private static Ground around(VehicleState s, IntBinaryOperator height) {
        List<Box> boxes = new ArrayList<>();
        int cx = (int) Math.floor(s.position().x());
        int cy = (int) Math.floor(s.position().y());
        int cz = (int) Math.floor(s.position().z());
        for (int x = cx - 8; x <= cx + 8; x++) {
            for (int z = cz - 8; z <= cz + 8; z++) {
                int top = height.applyAsInt(x, z);
                for (int y = Math.min(top, cy) - 4; y < top; y++) {
                    boxes.add(new Box(x, y, z, x + 1, y + 1, z + 1));
                }
            }
        }
        return Ground.of(boxes);
    }

    private static void run(VehicleBody body, DriverInput input, int ticks, IntBinaryOperator height) {
        for (int i = 0; i < ticks; i++) {
            body.tick(input, around(body.state(), height));
        }
    }

    private static VehicleBody tank() {
        VehicleBody body = new VehicleBody(TANK, VehicleState.parked(new Vec3(0.5, 0, 0.5), VehicleState.facing(0)));
        run(body, DriverInput.PARKED, 30, (x, z) -> 0);
        return body;
    }

    @Test
    void standsStillAndLevel() {
        VehicleBody body = tank();
        assertEquals(0, body.state().position().y(), 0.08);
        assertTrue(body.state().up().y() > 0.999);
        assertTrue(body.state().velocity().length() < 0.05);
        assertEquals(14, body.wheelsDown());
    }

    @Test
    void isQuickForItsWeight() {
        VehicleBody body = tank();
        run(body, new DriverInput(1, 0, false), 120, (x, z) -> 0);
        double early = body.state().forwardSpeed();
        assertTrue(early > 8.9, "32 km/h in six seconds, like the real one: " + early * 3.6);
        run(body, new DriverInput(1, 0, false), 400, (x, z) -> 0);
        double top = body.state().forwardSpeed();
        assertTrue(top > 17 && top < 20, "top speed " + top);
        assertEquals(0, body.state().yawDegrees(), 0.5, "drifted");
    }

    @Test
    void climbsAndCrossesTrenches() {
        VehicleBody body = tank();
        run(body, new DriverInput(1, 0, false), 260, (x, z) -> Math.clamp((z - 9) / 2, 0, 5));
        assertTrue(body.state().position().y() > 4.5, "stuck at " + body.state().position());
        body = tank();
        double lowest = 0;
        for (int i = 0; i < 160; i++) {
            run(body, new DriverInput(0.6, 0, false), 1, (x, z) -> z >= 12 && z <= 14 ? -4 : 0);
            lowest = Math.min(lowest, body.state().position().y());
        }
        assertTrue(body.state().position().z() > 18 && lowest > -0.8, "a trench of three: " + body.state().position() + ", " + lowest);
    }

    @Test
    void theTrackFitsRoundItsWheels() {
        VehicleBody body = tank();
        double[] pressed = new double[14];
        VehicleBody.restWheels(TANK, body.state(), around(body.state(), (x, z) -> 0), 0, pressed);
        TrackPath path = new TrackPath(TANK, TRACKS, 1, pressed);
        double pitch = path.length() / TRACKS.links();
        assertEquals(0.184, pitch, 0.012, "a real link is this long, of " + path.length());
        for (TrackPath.Link link : path.links(TRACKS.links(), 0)) {
            assertTrue(link.y() < 1.2, "under the shelf over the track: " + link);
            assertTrue(body.state().toWorld(new Vec3(0, link.y(), link.z())).y() - TRACKS.shoe() / 2 > -0.02, "underground: " + link);
        }
    }

    @Test
    void onlyTheHeavyOnesFellTrees() {
        List<VehicleSpec> heavy = Blueprint.ALL.stream().map(Blueprint::vehicle).filter(VehicleSpec::fellsTrees).toList();
        assertEquals(List.of(TANK, Vehicles.PZH, Vehicles.GEPARD), heavy);
    }

    @Test
    void aTreeGoesOverSlowlyThenAllAtOnce() {
        for (double height : new double[] {5, 12, 30}) {
            TreeFall fall = new TreeFall(height, 0.3);
            int half = 0;
            int ticks = 0;
            while (!fall.isDown() && ticks < 400) {
                fall.tick();
                ticks++;
                half += fall.angle() < TreeFall.DOWN / 2 ? 1 : 0;
            }
            assertTrue(ticks > 15 && ticks < 130, height + " blocks took " + ticks);
            assertTrue(half > ticks * 0.55, "it speeds up: " + half + " of " + ticks);
        }
    }

    @Test
    void aFastTankBearsATreeDownAheadOfIt() {
        TreeFall fall = new TreeFall(7, 10);
        for (int tick = 1; tick <= 8; tick++) {
            fall.tick();
            double trunk = 1.2 * Math.tan(Math.min(1.5, fall.angle()));
            assertTrue(trunk >= 10 * 0.05 * tick - 1.0e-6, "the trunk must stay ahead of the tank's nose");
        }
    }

    // --- The gun -------------------------------------------------------------------------------

    @Test
    void aLoaderDoublesTheRateOfFire() {
        LoaderSpec loader = TURRET.loader().orElseThrow();
        assertEquals(0, loader.work(false, 0), "an empty turret loads nothing");
        assertTrue(loader.ticks() >= 2 * loader.helped());
        for (boolean helping : new boolean[] {false, true}) {
            Cannon gun = new Cannon(TURRET);
            assertFalse(gun.tick(true, loader.work(true, helping ? 1 : 0)), "there is nothing to load");
            gun.setRounds(ShellKind.HEAT, 100);
            assertEquals(20, gun.rounds(ShellKind.HEAT));
            int fired = 0;
            for (int i = 0; i < 1200; i++) {
                fired += gun.tick(true, loader.work(true, helping ? 1 : 0)) ? 1 : 0;
            }
            assertEquals(1200 / ((helping ? loader.helped() : loader.ticks()) + 1), fired, helping ? "helped" : "alone");
        }
    }

    @Test
    void anotherKindOfRoundHasToBeLoadedAfresh() {
        Cannon gun = new Cannon(TURRET);
        gun.setRounds(ShellKind.HEAT, 3);
        gun.setRounds(ShellKind.SABOT, 1);
        assertEquals(ShellKind.HEAT, gun.chosen());
        assertEquals(ShellKind.SABOT, TURRET.after(ShellKind.HEAT));
        assertEquals(ShellKind.HEAT, TURRET.after(ShellKind.SABOT));
        gun.tick(false, 1);
        assertEquals(1, gun.loaded());
        gun.choose(ShellKind.EXPLOSIVE);
        gun.choose(ShellKind.MISSILE);
        assertEquals(1, gun.loaded(), "it has no such thing, so nothing changes");
        gun.choose(ShellKind.SABOT);
        assertEquals(0, gun.loaded());
        assertFalse(gun.tick(true, 0.5));
        Cannon copy = new Cannon(TURRET);
        copy.unpack(gun.packed());
        assertEquals(gun.packed(), copy.packed());
        assertFalse(gun.tick(true, 0.5));
        assertTrue(gun.tick(true, 0.5));
        assertEquals(0, gun.rounds(ShellKind.SABOT));
        assertEquals(0, gun.loaded(), "and there are no more");
        assertEquals(3, gun.rounds(ShellKind.HEAT));
    }

    @Test
    void theBradleysChoicesAreAsTheyWere() {
        TurretSpec bradley = Vehicles.BRADLEY.turret().orElseThrow();
        assertEquals(List.of(ShellKind.EXPLOSIVE, ShellKind.ARMOUR_PIERCING, ShellKind.MISSILE), bradley.choices());
        assertEquals(ShellKind.EXPLOSIVE, bradley.after(ShellKind.MISSILE));
        assertEquals(1, new Cannon(bradley).loaded(), "a belt is always ready");
    }

    @Test
    void theBarrelNeverTouchesTheHull() {
        for (int turn = -180; turn < 180; turn += 5) {
            double raise = TURRET.lowestAt(turn);
            Vec3 pivot = TURRET.ring().add(TurretSpec.turned(TURRET.trunnion(), turn));
            for (double along = 0; along <= 1; along += 0.02) {
                Vec3 at = pivot.lerp(TURRET.muzzleAt(turn, raise), along).add(0, -0.1, 0);
                for (Box hull : TANK.hull().subList(0, 2)) {
                    assertFalse(hull.contains(at), "at " + turn + " degrees, " + at);
                }
            }
        }
    }

    // --- Armour --------------------------------------------------------------------------------

    /** How many shells it takes to make a wreck, from this way round, counted from its nose. */
    private static int from(VehicleSpec target, double degrees, ShellKind kind) {
        VehicleDamage damage = new VehicleDamage(target);
        Vec3 way = LauncherSpec.direction(degrees, 0).scale(-1);
        int shots = 0;
        while (!damage.isWreck() && shots < 1000) {
            damage.shell(way.scale(-12).add(0, 1.3, 0), way, kind);
            shots++;
        }
        return shots;
    }

    @Test
    void theFrontStopsAnotherTank() {
        assertTrue(from(TANK, 0, ShellKind.SABOT) > 30, "front " + from(TANK, 0, ShellKind.SABOT));
        assertTrue(from(TANK, 0, ShellKind.HEAT) > 30, "front, HEAT " + from(TANK, 0, ShellKind.HEAT));
        assertTrue(from(TANK, 90, ShellKind.SABOT) <= 3, "side " + from(TANK, 90, ShellKind.SABOT));
        assertTrue(from(TANK, 180, ShellKind.SABOT) <= 3, "rear " + from(TANK, 180, ShellKind.SABOT));
        assertTrue(from(TANK, 0, ShellKind.MISSILE) >= 5, "a missile gets through a little: " + from(TANK, 0, ShellKind.MISSILE));
        assertTrue(from(TANK, 90, ShellKind.MISSILE) <= 4, "and does better from the side");
    }

    @Test
    void anAutocannonHasToGetBehindIt() {
        assertTrue(from(TANK, 0, ShellKind.ARMOUR_PIERCING) > 500);
        assertTrue(from(TANK, 90, ShellKind.ARMOUR_PIERCING) > 200);
        int rear = from(TANK, 180, ShellKind.ARMOUR_PIERCING);
        assertTrue(rear > 30 && rear < 80, "rear " + rear);
    }

    @Test
    void nothingLighterStandsUpToIt() {
        assertTrue(from(Vehicles.BRADLEY, 0, ShellKind.SABOT) <= 2);
        assertTrue(from(Vehicles.BRADLEY, 90, ShellKind.HEAT) <= 2);
        assertEquals(1, from(Vehicles.UTILITY_TRUCK, 90, ShellKind.HEAT));
    }

    /** What still works after some shots, out of engine, tank, turret and tracks. */
    private static int vitals(VehicleSpec of, VehicleDamage damage) {
        int working = 0;
        for (int i = 0; i < of.parts().size(); i++) {
            working += switch (of.parts().get(i).kind()) {
                case ENGINE, FUEL_TANK, TURRET, TRACK -> damage.isBroken(i) ? 0 : 1;
                default -> 0;
            };
        }
        return working;
    }

    @Test
    void whateverIsMadeToStopTanksKnocksOutLighterArmourAtOnce() {
        for (VehicleSpec light : List.of(Vehicles.BRADLEY, Vehicles.PZH, Vehicles.GEPARD)) {
            for (ShellKind kind : List.of(ShellKind.ANTI_TANK_ROCKET, ShellKind.HEAT, ShellKind.SABOT, ShellKind.MISSILE, ShellKind.HUNTER)) {
                for (int degrees = 0; degrees < 360; degrees += 45) {
                    Vec3 way = LauncherSpec.direction(degrees, 0).scale(-1);
                    VehicleDamage damage = new VehicleDamage(light);
                    damage.shell(way.scale(-12).add(0, 1.3, 0), way, kind);
                    String what = light.id() + " by " + kind + " from " + degrees;
                    assertTrue(damage.isBurning() && !damage.isWreck(), what + " should burn, with time to get out");
                    assertEquals(0, damage.power(), 1e-9, what);
                    for (int i = 0; i < light.parts().size(); i++) {
                        assertTrue(light.parts().get(i).kind() != PartSpec.Kind.TURRET || damage.isBroken(i), what);
                    }
                }
            }
        }
    }

    @Test
    void eachShotThatGetsIntoATankBreaksSomething() {
        for (ShellKind kind : List.of(ShellKind.ANTI_TANK_ROCKET, ShellKind.HEAT, ShellKind.SABOT, ShellKind.MISSILE)) {
            for (int degrees : new int[] {90, 180, 270}) {
                Vec3 way = LauncherSpec.direction(degrees, 0).scale(-1);
                VehicleDamage damage = new VehicleDamage(TANK);
                int before = vitals(TANK, damage);
                for (int shot = 1; shot <= 2; shot++) {
                    damage.shell(way.scale(-12).add(0, 1.3, 0), way, kind);
                    int now = vitals(TANK, damage);
                    assertTrue(now < before, kind + " from " + degrees + ", shot " + shot);
                    before = now;
                }
                assertFalse(damage.isWreck());
            }
            VehicleDamage front = new VehicleDamage(TANK);
            front.shell(new Vec3(0, 1.3, 12), new Vec3(0, 0, -1), kind);
            assertEquals(vitals(TANK, new VehicleDamage(TANK)), vitals(TANK, front), "nothing breaks behind the front: " + kind);
        }
    }

    @Test
    void theCrewAreAllInside() {
        List<Opening> openings = Shelter.openings(TANK, new VehicleDamage(TANK), WindowSpec.asNew(TANK), false);
        for (int seat = 0; seat < TANK.seats().size(); seat++) {
            assertTrue(Shelter.isInside(TANK, TANK.seats().get(seat).eyes()), "seat " + seat);
            for (int i = 0; i < 360; i += 3) {
                Vec3 archer = new Vec3(15 * Math.sin(Math.toRadians(i)), 1.5, 15 * Math.cos(Math.toRadians(i)));
                assertFalse(Shelter.reaches(TANK, openings, archer, TANK.seats().get(seat).eyes()), "seat " + seat);
            }
            assertEquals(seat, TANK.fittings().windows().get(WindowSpec.choose(TANK, seat, TANK.seats().get(seat).eyes(),
                    new Vec3(0, 1, 0), s -> false)).seats().getFirst());
        }
        assertEquals(1, TANK.seatAfter(0, seat -> true), "the driver goes to the gunner's seat first");
        assertEquals(3, TANK.seatAfter(1, seat -> true), "then somebody alone can load");
        assertEquals(2, TANK.seatAfter(3, seat -> true));
        assertEquals(0, TANK.seatAfter(2, seat -> true), "and drive on");
        assertEquals(1, TANK.seatAfter(2, seat -> seat == 1), "the only seat left");
    }

    @Test
    void bothRoundsKillWhoeverTheyStrike() {
        for (ShellKind kind : TURRET.choices()) {
            assertTrue(kind.onBodies() * 0.8 * 0.36 > 20, kind.name());
        }
        Wall stone = Wall.of(6, false);
        assertTrue(ShellKind.SABOT.punch() >= 4 * stone.thickness(), "a dart goes right through a house");
        assertTrue(ShellKind.SABOT.wear() >= stone.toughness(), "and leaves a hole");
    }
}
