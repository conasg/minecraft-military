package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/** The Panzerhaubitze: that its shells land where they are aimed, together if asked to, and that its crew fit inside. */
class HowitzerTest {

    private static final VehicleSpec PZH = Vehicles.PZH;
    private static final TurretSpec TURRET = PZH.turret().orElseThrow();
    private static final ArtillerySpec GUN = TURRET.artillery().orElseThrow();

    private static VehicleState parked(double lean) {
        VehicleState flat = VehicleState.parked(new Vec3(3, 70, -5), VehicleState.facing(40));
        Quat tipped = flat.rotation().times(Quat.aroundAxis(new Vec3(1, 0, 0), Math.toRadians(lean)));
        return VehicleState.parked(flat.position(), tipped);
    }

    /** Where a shell comes down that leaves the gun now, flown as the game flies it. */
    private static Vec3 lands(Vec3 from, GunMission.Shot shot, double floor) {
        return BallisticSolver.fly(from, shot.arc().loft(), shot.bearing(), floor, shot.arc().flight()).orElseThrow().impact();
    }

    @Test
    void hitsWhatItAimsAtFromAnywhere() {
        ArtillerySpec steady = new ArtillerySpec(GUN.fastest(), GUN.nearest(), GUN.flattest(), GUN.steepest(), 0, 0);
        for (double lean : new double[] {0, 9}) {
            VehicleState vehicle = parked(lean);
            for (double range : new double[] {200, 900, 2000}) {
                for (double bearing = 0; bearing < 6; bearing += 0.7) {
                    for (double up : new double[] {-40, 0, 40}) {
                        Vec3 target = vehicle.position().add(Math.sin(bearing) * range, up, Math.cos(bearing) * range);
                        GunMission plan = GunMission.plan(vehicle, TURRET, GUN, target, 45).orElseThrow();
                        Vec3 from = vehicle.toWorld(TURRET.muzzleAt(plan.turn(), plan.raise()));
                        Vec3 way = vehicle.rotation().rotate(LauncherSpec.direction(plan.turn(), plan.raise()));
                        assertTrue(way.distance(plan.way()) < 1e-6, "the way it points");
                        GunMission.Shot shot = GunMission.shoot(from, Math.asin(way.y()), target, steady, new Random(1)).orElseThrow();
                        assertEquals(Math.atan2(way.x(), way.z()), shot.bearing(), 1e-3);
                        double off = lands(from, shot, target.y()).distance(target);
                        assertTrue(off < 1, range + " blocks, " + up + " up: off by " + off);
                        assertEquals(plan.arc().seconds(), BallisticSolver.fly(from, shot.arc().loft(), 0, target.y(), shot.arc().flight())
                                .orElseThrow().flightTime(), 0.05);
                    }
                }
            }
        }
    }

    @Test
    void scattersMoreTheFurtherItFires() {
        Random random = new Random(5);
        for (double range : new double[] {300, 2400}) {
            Vec3 target = new Vec3(0, 0, range);
            double worst = 0;
            for (int i = 0; i < 300; i++) {
                worst = Math.max(worst, GunMission.shoot(Vec3.ZERO, 0.8, target, GUN, random).orElseThrow().aim().distance(target));
            }
            assertTrue(worst <= GUN.scatterAt(range) && worst > 0.8 * GUN.scatterAt(range), "off by " + worst);
        }
        assertTrue(GUN.scatterAt(1000) < FireMission.scatterAt(1000) / 4, "far better than the rockets");
    }

    @Test
    void knowsItsLimits() {
        VehicleState vehicle = parked(0);
        double reach = GUN.furthest();
        assertTrue(reach > 2400 && reach < 2800, "reaches " + reach);
        assertTrue(plan(vehicle, reach - 60, 45).isPresent());
        assertFalse(plan(vehicle, reach + 60, 45).isPresent());
        assertFalse(plan(vehicle, 100, 45).isPresent(), "too near");
        assertFalse(plan(vehicle, 1000, 75).isPresent(), "the gun does not go so high");
        assertTrue(plan(vehicle, 1000, 64).isPresent());
        assertTrue(plan(vehicle, 2400, 30).isEmpty(), "too flat to get so far");
    }

    private static Optional<GunMission> plan(VehicleState vehicle, double range, double loft) {
        return GunMission.plan(vehicle, TURRET, GUN, vehicle.position().add(range, 0, 0), loft);
    }

    /** Fires as the game does, with this many loaders, and says when each shell lands, in ticks. */
    private static List<Double> together(double range, int loaders, boolean helpStops) {
        VehicleState vehicle = parked(0);
        Vec3 target = vehicle.position().add(range, 0, 0);
        List<GunMission> all = GunMission.all(vehicle, TURRET, GUN, target);
        double shortest = all.getFirst().arc().seconds();
        double longest = all.getLast().arc().seconds();
        LoaderSpec loader = TURRET.loader().orElseThrow();
        Together orders = new Together(shortest, longest, Together.MOST);
        Turret turret = new Turret(TURRET);
        Cannon gun = new Cannon(TURRET);
        gun.setRounds(ShellKind.HOWITZER, 60);
        gun.tick(false, 1);
        List<Double> landings = new ArrayList<>();
        for (long now = 0; now < 4000 && !orders.isOver(); now++) {
            double work = loader.work(true, helpStops && !landings.isEmpty() ? 0 : loaders);
            orders.keepUp(now, (1 - gun.loaded()) / work);
            Optional<GunMission> plan = GunMission.lasting(vehicle, TURRET, GUN, target, orders.seconds());
            if (orders.isOver() || plan.isEmpty()) {
                break;
            }
            turret.step(vehicle.rotation(), plan.get().way());
            boolean aimed = Math.abs(turret.raise() - plan.get().raise()) < 0.05 && Math.abs(Turret.wrap(turret.turn() - plan.get().turn())) < 0.05;
            if (gun.tick(aimed && orders.isDue(now), work)) {
                landings.add(now + plan.get().arc().seconds() * 20);
                orders.fired(now, plan.get().arc().seconds(), 1 / work);
            }
        }
        return landings;
    }

    @Test
    void severalShellsLandAtOnce() {
        for (double range : new double[] {500, 1000, 1800}) {
            for (int loaders = 0; loaders <= 2; loaders++) {
                for (boolean stops : new boolean[] {false, true}) {
                    List<Double> landings = together(range, loaders, stops);
                    assertTrue(landings.size() >= 2, range + " blocks with " + loaders + " loaders: " + landings);
                    for (double landing : landings) {
                        assertEquals(landings.getFirst(), landing, 1.01, "they land together: " + landings);
                    }
                }
            }
        }
        assertTrue(together(1800, 2, false).size() >= 4, "a full crew does better: " + together(1800, 2, false));
        assertTrue(together(1800, 2, false).size() > together(1800, 0, false).size());
    }

    @Test
    void theBarrelNeverTouchesTheHull() {
        for (int turn = -180; turn < 180; turn += 5) {
            Vec3 pivot = TURRET.ring().add(TurretSpec.turned(TURRET.trunnion(), turn));
            for (double along = 0; along <= 1; along += 0.02) {
                Vec3 at = pivot.lerp(TURRET.muzzleAt(turn, TURRET.lowestAt(turn)), along).add(0, -0.12, 0);
                for (Box hull : PZH.hull().subList(0, 2)) {
                    assertFalse(hull.contains(at), "at " + turn + " degrees, " + at);
                }
            }
        }
    }

    @Test
    void itsArmourOnlyStopsSmallThings() {
        assertTrue(from(ShellKind.SABOT) <= 2, "it is no tank: " + from(ShellKind.SABOT));
        assertTrue(from(ShellKind.ARMOUR_PIERCING) < 60);
        assertEquals(1000, from(ShellKind.BULLET), "but bullets do nothing");
    }

    private static int from(ShellKind kind) {
        VehicleDamage damage = new VehicleDamage(PZH);
        int shots = 0;
        while (!damage.isWreck() && shots < 1000) {
            damage.shell(new Vec3(0, 1.1, 12), new Vec3(0, 0, -1), kind);
            shots++;
        }
        return shots;
    }

    @Test
    void theCrewOfFiveAreAllInside() {
        assertEquals(5, PZH.seats().size());
        List<Opening> openings = Shelter.openings(PZH, new VehicleDamage(PZH), WindowSpec.asNew(PZH), false);
        for (int seat = 0; seat < 5; seat++) {
            assertTrue(Shelter.isInside(PZH, PZH.seats().get(seat).eyes()), "seat " + seat);
            for (int i = 0; i < 360; i += 3) {
                Vec3 archer = new Vec3(15 * Math.sin(Math.toRadians(i)), 1.5, 15 * Math.cos(Math.toRadians(i)));
                assertFalse(Shelter.reaches(PZH, openings, archer, PZH.seats().get(seat).eyes()), "seat " + seat);
            }
            assertEquals(seat, PZH.fittings().windows().get(WindowSpec.choose(PZH, seat, PZH.seats().get(seat).eyes(),
                    new Vec3(0, 1, 0), s -> false)).seats().getFirst());
        }
        List<Integer> round = new ArrayList<>(List.of(0));
        do {
            round.add(PZH.seatAfter(round.getLast(), seat -> true));
        } while (round.getLast() != 0);
        assertEquals(List.of(0, 1, 4, 3, 2, 0), round, "somebody alone gets everywhere, and to the gunner's seat first");
    }

    @Test
    void theTrackFitsRoundItsWheels() {
        double[] pressed = new double[14];
        TrackSpec tracks = PZH.tracks().orElseThrow();
        double pitch = new TrackPath(PZH, tracks, 1, pressed).length() / tracks.links();
        assertEquals(0.184, pitch, 0.012);
    }
}
