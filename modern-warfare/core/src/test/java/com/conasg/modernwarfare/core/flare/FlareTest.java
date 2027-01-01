package com.conasg.modernwarfare.core.flare;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.mortar.MortarArc;
import com.conasg.modernwarfare.core.vehicle.ArtillerySpec;
import com.conasg.modernwarfare.core.vehicle.GunMission;
import com.conasg.modernwarfare.core.vehicle.ShellArc;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.core.warhead.IlluminationWarhead;
import com.conasg.modernwarfare.core.warhead.SmokeWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How a flare comes down and how long it burns, and that shells with flares or smoke open over their target. */
class FlareTest {

    private static final double GROUND = 64;

    private static Vec3 opens(ShellArc arc, Warhead warhead, Vec3 from, double bearing, Vec3 target) {
        BallisticMissile shell = new BallisticMissile(arc.flight(), warhead, (x, z) -> GROUND, target, arc.loft(), bearing, from);
        while (shell.status() == FlightStatus.FLYING) {
            shell.step(BallisticSolver.DT);
        }
        Vec3 at = shell.impactPoint();
        assertNotNull(at);
        return at;
    }

    /** On the way down it lights more and more brightly, but is out before it can fall on anybody. */
    @Test
    void burnsOutShortlyBeforeItLands() {
        for (Flare.Kind kind : Flare.Kind.values()) {
            for (long seed = 1; seed < 40; seed++) {
                Flare flare = new Flare(kind, new Vec3(0, kind.height(), 0), seed * 0x9E3779B97F4A7C15L);
                Vec3 end = flare.at(kind.burns());
                assertTrue(end.y() > 7 && end.y() < 25, kind + " ends at " + end.y());
                assertTrue(end.horizontalLength() < kind.reach() / 2, kind + " drifts " + end.horizontalLength());
            }
        }
    }

    @Test
    void neverJumps() {
        Flare flare = new Flare(Flare.Kind.HOWITZER, new Vec3(10, 100, -20), 0x1234_5678_9ABCL);
        assertEquals(0, flare.at(0).sub(flare.from()).length(), 1e-9);
        Vec3 before = flare.at(0);
        Vec3 speed = null;
        for (double t = 0.05; t < Flare.Kind.HOWITZER.burns(); t += 0.05) {
            Vec3 now = flare.at(t);
            Vec3 going = now.sub(before).scale(20);
            assertTrue(going.length() < 6, "at " + t + " it moves at " + going.length());
            assertTrue(speed == null || going.sub(speed).length() < 0.8, "jerks at " + t);
            speed = going;
            before = now;
        }
    }

    @Test
    void lightsUpAndDiesAway() {
        Flare flare = new Flare(Flare.Kind.MORTAR, Vec3.ZERO, 77);
        assertEquals(0, flare.strength(0));
        assertEquals(0, flare.strength(Flare.Kind.MORTAR.burns()));
        for (double t = 1; t < Flare.Kind.MORTAR.burns() - 5; t += 0.1) {
            assertTrue(flare.strength(t) > 0.9 && flare.strength(t) <= 1, "steady at " + t);
        }
        assertTrue(flare.strength(Flare.Kind.MORTAR.burns() - 0.5) < 0.5);
    }

    @Test
    void theHowitzerOpensThemOverTheTarget() {
        ArtillerySpec gun = Vehicles.PZH.turret().orElseThrow().artillery().orElseThrow();
        Vec3 from = new Vec3(0, GROUND + 5, 0);
        for (Warhead warhead : new Warhead[] {IlluminationWarhead.HOWITZER, SmokeWarhead.HOWITZER}) {
            for (double range : new double[] {400, 600, 1500, gun.furthest() * 0.95}) {
                for (double loft : new double[] {45, 55, 65}) {
                    Vec3 target = new Vec3(range * 0.6, GROUND, range * 0.8);
                    GunMission.Shot shot = GunMission.shootOver(from, Math.toRadians(loft), target, warhead.fuzeHeight(), gun, new Random(4)).orElseThrow();
                    Vec3 at = opens(shot.arc(), warhead, from, shot.bearing(), shot.aim());
                    assertEquals(warhead.fuzeHeight(), at.y() - GROUND, 6, warhead + " at " + range);
                    assertTrue(at.horizontalDistance(shot.aim()) < 8, warhead + " at " + range + ", raised " + loft + ": off by " + at.horizontalDistance(shot.aim()));
                }
            }
        }
    }

    @Test
    void soDoesTheMortar() {
        for (int range = MortarArc.NEAREST; range <= 540; range += 40) {
            Vec3 from = MortarArc.muzzle(0, range).add(0, GROUND, 0);
            Vec3 at = opens(MortarArc.over(range, IlluminationWarhead.MORTAR.fuzeHeight()), IlluminationWarhead.MORTAR, from, 0, new Vec3(0, GROUND, range));
            assertEquals(IlluminationWarhead.MORTAR.fuzeHeight(), at.y() - GROUND, 5, "height at " + range);
            assertTrue(at.horizontalDistance(new Vec3(0, GROUND, range)) < 7, "at " + range + " off by " + at.horizontalDistance(new Vec3(0, GROUND, range)));
        }
    }
}
