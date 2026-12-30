package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.mortar.MortarArc;
import com.conasg.modernwarfare.core.vehicle.ArtillerySpec;
import com.conasg.modernwarfare.core.vehicle.GunMission;
import com.conasg.modernwarfare.core.vehicle.ShellArc;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Flies whole shells: they have to burst high up, and right over the target. */
class ThermiteWarheadTest {

    private static final double GROUND = 64;

    private static Vec3 burst(ShellArc arc, ThermiteWarhead warhead, Vec3 from, double bearing, Vec3 target) {
        BallisticMissile shell = new BallisticMissile(arc.flight(), warhead, (x, z) -> GROUND, target, arc.loft(), bearing, from);
        while (shell.status() == FlightStatus.FLYING) {
            shell.step(1.0 / 20);
        }
        Vec3 at = shell.impactPoint();
        assertNotNull(at);
        return at;
    }

    @Test
    void theHowitzerPutsItOverTheTarget() {
        ArtillerySpec gun = Vehicles.PZH.turret().orElseThrow().artillery().orElseThrow();
        Vec3 from = new Vec3(0, GROUND + 5, 0);
        for (double range : new double[] {gun.nearest() * 1.3, 600, 1500, gun.furthest() * 0.95}) {
            for (double loft : new double[] {40, 55, 65}) {
                Vec3 target = new Vec3(range * 0.6, GROUND, range * 0.8);
                GunMission.Shot shot = GunMission.shootOver(from, Math.toRadians(loft), target, ThermiteWarhead.HOWITZER.fuzeHeight(), gun, new Random(4))
                        .orElseThrow(() -> new AssertionError("no shot at " + range));
                Vec3 at = burst(shot.arc(), ThermiteWarhead.HOWITZER, from, shot.bearing(), shot.aim());
                assertEquals(ThermiteWarhead.HOWITZER.fuzeHeight(), at.y() - GROUND, 10, "height at " + range);
                double off = at.horizontalDistance(shot.aim());
                assertTrue(off < 10, "at " + range + ", raised " + loft + ": off by " + off);
            }
        }
    }

    @Test
    void soDoesTheMortar() {
        for (int range = MortarArc.NEAREST; range <= 560; range += 40) {
            Vec3 from = MortarArc.muzzle(0, range).add(0, GROUND, 0);
            Vec3 target = new Vec3(0, GROUND, range);
            Vec3 at = burst(MortarArc.over(range, ThermiteWarhead.MORTAR.fuzeHeight()), ThermiteWarhead.MORTAR, from, 0, target);
            assertEquals(ThermiteWarhead.MORTAR.fuzeHeight(), at.y() - GROUND, 6, "height at " + range);
            assertTrue(at.horizontalDistance(target) < 6, "at " + range + " off by " + at.horizontalDistance(target));
        }
    }

    @Test
    void theChargeIsThatOfTheShell() {
        assertEquals(ShellKind.THERMITE.megajoules(), ThermiteWarhead.HOWITZER.megajoules());
    }
}
