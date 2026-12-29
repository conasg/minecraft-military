package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.DetectableTarget;
import com.conasg.modernwarfare.core.sensing.NoseRadar;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Gepard: that somebody who keeps the sight on the mark hits what flies, and that its guns clear its own hull. */
class GepardTest {

    private static final VehicleSpec GEPARD = Vehicles.GEPARD;
    private static final TurretSpec TURRET = GEPARD.turret().orElseThrow();
    private static final double TICK = 0.05;

    /** Fires for a second at something that flies past, a barrel at a time. @return how many shells pass within reach of it */
    private static int hits(Vec3 at, Vec3 moving, double size, double astray) {
        int hits = 0;
        for (int shot = 0; shot < 20; shot++) {
            Vec3 now = at.add(moving.scale(shot * TICK));
            FlakAim.Target target = new FlakAim.Target(1, now, moving);
            Vec3 pivot = TURRET.ring().add(TURRET.trunnion());
            Vec3 way = FlakAim.lead(ShellKind.FLAK, pivot, target).way();
            double turn = Math.toDegrees(Math.atan2(way.x(), way.z())) + astray;
            double raise = Math.toDegrees(Math.asin(way.y()));
            Vec3 middle = TURRET.muzzleAt(turn, raise);
            Vec3 muzzle = TURRET.muzzleAt(turn, raise, shot % 2 == 0 ? 1 : -1);
            Vec3 shell = muzzle;
            Vec3 velocity = FlakAim.toward(LauncherSpec.direction(turn, raise), muzzle.sub(middle), now.sub(middle).length())
                    .scale(ShellKind.FLAK.speed());
            double nearest = 1e9;
            for (int tick = 0; tick < 40; tick++) { // as Shells does it, in straight steps
                for (int i = 0; i < 20; i++) {
                    Vec3 there = now.add(moving.scale((tick + i / 20.0) * TICK));
                    nearest = Math.min(nearest, shell.add(velocity.scale(i / 20.0 * TICK)).sub(there).length());
                }
                shell = shell.add(velocity.scale(TICK));
                velocity = velocity.add(0, -ShellKind.GRAVITY * TICK, 0);
            }
            hits += nearest < size ? 1 : 0;
        }
        return hits;
    }

    @Test
    void whoeverKeepsToTheMarkHits() {
        assertTrue(hits(new Vec3(40, 90, 250), new Vec3(-70, 0, 0), 1.6, 0) >= 18, "a jet flying across: " + hits(new Vec3(40, 90, 250), new Vec3(-70, 0, 0), 1.6, 0));
        assertTrue(hits(new Vec3(-60, 50, 120), new Vec3(10, 0, -15), 0.9, 0) >= 18, "a drone: " + hits(new Vec3(-60, 50, 120), new Vec3(10, 0, -15), 0.9, 0));
        assertTrue(hits(new Vec3(0, 60, 400), new Vec3(0, 0, -50), 1.6, 0) >= 18, "one that comes head on");
        assertEquals(0, hits(new Vec3(40, 90, 250), new Vec3(-70, 0, 0), 1.6, 2), "it takes aiming");
    }

    @Test
    void theMarkGoesToWhateverIsNearestTheCross() {
        FlakAim.Target near = new FlakAim.Target(1, new Vec3(0, 50, 100), Vec3.ZERO);
        FlakAim.Target aside = new FlakAim.Target(2, new Vec3(80, 50, 100), new Vec3(5, 0, 0));
        FlakAim.Target far = new FlakAim.Target(3, new Vec3(0, 300, 600), Vec3.ZERO);
        List<FlakAim.Target> all = List.of(near, aside, far);
        Vec3 muzzle = new Vec3(0, 3, 0);
        assertEquals(1, FlakAim.wanted(ShellKind.FLAK, muzzle, new Vec3(0, 0.45, 1).normalize(), all).orElseThrow().id());
        assertEquals(2, FlakAim.wanted(ShellKind.FLAK, muzzle, new Vec3(0.8, 0.45, 1).normalize(), all).orElseThrow().id());
        assertTrue(FlakAim.wanted(ShellKind.FLAK, muzzle, new Vec3(0, 0, -1), all).isEmpty());
        assertTrue(FlakAim.wanted(ShellKind.FLAK, muzzle, far.at().normalize(), List.of(far)).isEmpty(), "out of reach");
    }

    @Test
    void theGunnerIsWarnedOfFriendsInTheWay() {
        Vec3 muzzle = new Vec3(0, 3, 0);
        FlakAim.Target friend = new FlakAim.Target(1, new Vec3(0, 63, 200), new Vec3(40, 0, 0));
        Vec3 at = friend.at().sub(muzzle).normalize();
        Vec3 ahead = FlakAim.lead(ShellKind.FLAK, muzzle, friend).way();
        assertTrue(FlakAim.endangers(ShellKind.FLAK, muzzle, at, List.of(friend)), "right at it");
        assertTrue(FlakAim.endangers(ShellKind.FLAK, muzzle, ahead, List.of(friend)), "where it will be");
        assertFalse(FlakAim.endangers(ShellKind.FLAK, muzzle, new Vec3(-0.2, 0.3, 1).normalize(), List.of(friend)), "well behind it");
        assertFalse(FlakAim.endangers(ShellKind.FLAK, muzzle, at, List.of()));
        FlakAim.Target far = new FlakAim.Target(2, at.scale(600), Vec3.ZERO);
        assertFalse(FlakAim.endangers(ShellKind.FLAK, muzzle, at, List.of(far)), "the shells do not get there");
    }

    @Test
    void bothGunsFireInTurnAndSoonRunDry() {
        assertTrue(TURRET.isTwin());
        assertEquals(List.of(ShellKind.FLAK, ShellKind.FLAK_PIERCING), TURRET.choices());
        Cannon guns = new Cannon(TURRET);
        guns.setRounds(ShellKind.FLAK, 640);
        int ticks = 0;
        while (guns.rounds(ShellKind.FLAK) > 0) {
            assertTrue(guns.tick(true));
            ticks++;
        }
        assertEquals(640, ticks, "twenty a second, close to the 1100 a minute of the real pair");
        Vec3 left = TURRET.muzzleAt(90, 0, 1);
        Vec3 right = TURRET.muzzleAt(90, 0, -1);
        assertEquals(2 * TURRET.apart(), left.sub(right).length(), 1e-9);
        assertTrue(left.z() < right.z(), "facing left, the left gun is at the back: " + left + right);
    }

    @Test
    void theBarrelsNeverTouchTheHull() {
        for (int turn = -180; turn < 180; turn += 5) {
            for (double raise : new double[] {TURRET.lowestAt(turn), 30, TURRET.highest()}) {
                for (int side = -1; side <= 1; side += 2) {
                    Vec3 pivot = TURRET.ring().add(TurretSpec.turned(TURRET.trunnion().add(side * TURRET.apart(), 0, 0), turn));
                    Vec3 along = TURRET.muzzleAt(turn, raise, side).sub(pivot).normalize();
                    for (double far = -0.62; far <= TURRET.muzzle(); far += 0.1) { // the housing reaches back behind what it tips about
                        Vec3 at = pivot.add(along.scale(far));
                        for (Box hull : GEPARD.hull().subList(0, 2)) {
                            assertFalse(hull.contains(at), "at " + turn + " degrees, raised " + raise + ": " + at);
                        }
                    }
                }
            }
        }
    }

    @Test
    void itsRadarSeesAllRound() {
        SearchRadar radar = TURRET.radar().orElseThrow();
        NoseRadar seeing = new NoseRadar(radar.sees());
        List<DetectableTarget> around = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            around.add(new DetectableTarget(i, LauncherSpec.direction(i * 45, 20).scale(400), Vec3.ZERO, 1));
        }
        around.add(new DetectableTarget(99, new Vec3(0, 0, -900), Vec3.ZERO, 1));
        assertEquals(8, seeing.update(Vec3.ZERO, around, (a, b) -> true, 0.25).size());
        assertTrue(seeing.emission(Vec3.ZERO).reaches(new Vec3(0, 0, -800)), "and is heard from further away than that");
        assertTrue(TURRET.antennaAt(0).y() > GEPARD.hull().getLast().maxY(), "it looks over the turret");
    }

    @Test
    void theCrewOfThreeAreAllInside() {
        assertEquals(3, GEPARD.seats().size());
        List<Opening> openings = Shelter.openings(GEPARD, new VehicleDamage(GEPARD), WindowSpec.asNew(GEPARD), false);
        for (int seat = 0; seat < 3; seat++) {
            Vec3 eyes = GEPARD.seats().get(seat).eyes();
            assertTrue(Shelter.isInside(GEPARD, eyes), "seat " + seat);
            for (int i = 0; i < 360; i += 3) {
                Vec3 archer = eyes.add(LauncherSpec.direction(i, 0).scale(20));
                assertFalse(Shelter.reaches(GEPARD, openings, archer, eyes), "seat " + seat);
            }
        }
        assertEquals(1, GEPARD.seatAfter(0, seat -> true), "somebody alone goes from the wheel to the guns");
        assertEquals(2, GEPARD.seatAfter(1, seat -> true), "then to the radar screen");
        assertEquals(0, GEPARD.seatAfter(2, seat -> true), "and back again");
    }

    /** It is no tank: whatever stops one goes straight through, but bullets and splinters stay out. */
    @Test
    void itsArmourIsThin() {
        assertTrue(from(ShellKind.SABOT) <= 2, "sabot " + from(ShellKind.SABOT));
        assertTrue(from(ShellKind.ARMOUR_PIERCING) < 100, "autocannon " + from(ShellKind.ARMOUR_PIERCING));
        assertEquals(1000, from(ShellKind.BULLET));
    }

    private static int from(ShellKind kind) {
        VehicleDamage damage = new VehicleDamage(GEPARD);
        int shots = 0;
        while (!damage.isWreck() && shots < 1000) {
            damage.shell(new Vec3(12, 1.3, 0), new Vec3(-1, 0, 0), kind);
            shots++;
        }
        return shots;
    }

    @Test
    void theTrackFitsRoundItsWheels() {
        TrackSpec tracks = GEPARD.tracks().orElseThrow();
        assertEquals(0.155, new TrackPath(GEPARD, tracks, 1, new double[14]).length() / tracks.links(), 0.012);
    }

    @Test
    void theRadarRisesTurnsAndFacesForwardsBeforeItFolds() {
        RadarMast mast = new RadarMast();
        for (int i = 0; i < SearchRadar.RISES - 1; i++) {
            mast.tick(true);
            assertEquals(0, mast.spin(1), 1e-9, "it does not turn on the way up");
        }
        assertFalse(mast.isUp());
        mast.tick(true);
        assertTrue(mast.isUp());
        for (int i = 0; i < 107; i++) {
            double before = mast.spin(1);
            mast.tick(true);
            assertEquals(SearchRadar.SPIN, mast.spin(1) - mast.spin(0), 1e-9);
            assertEquals(0, (mast.spin(0) - before) % 360, 1e-9, "without a jump");
        }
        int ticks = 0;
        while (mast.up(1) > 0) {
            mast.tick(false);
            assertTrue(mast.up(1) >= 1 || mast.spin(1) % 360 == 0.0, "folding, it faces forwards");
            assertTrue(++ticks < 100);
        }
    }
}
