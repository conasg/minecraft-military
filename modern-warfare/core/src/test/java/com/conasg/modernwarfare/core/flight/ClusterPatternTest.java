package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.AirburstWarhead;
import com.conasg.modernwarfare.core.warhead.ClusterPattern;
import com.conasg.modernwarfare.core.warhead.ClusterWarhead;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Opened well above the ground, and spread evenly over the target. */
class ClusterPatternTest {

    private static final double GROUND = 64;

    private static Vec3 lands(Vec3 from, Vec3 way) {
        Vec3 at = from;
        Vec3 speed = way;
        while (at.y() > GROUND) {
            speed = speed.add(0, -ClusterPattern.GRAVITY, 0).scale(ClusterPattern.DRAG);
            at = at.add(speed);
        }
        return at;
    }

    private static void covers(MissileConfig airframe, ClusterWarhead warhead, double height, double radius) {
        Vec3 target = new Vec3(400, GROUND, 120);
        FlightController flight = LaunchScenario.coldLaunch(new Vec3(0, GROUND + 1, 0), target, new FlatTerrain(GROUND), airframe, warhead);
        while (!flight.status().isTerminal()) {
            flight.step(1.0 / 80);
        }
        ImpactReport report = flight.impactReport();
        assertEquals(height, report.center().y() - GROUND, 4, "it opens in the air");
        List<Vec3> ways = ClusterPattern.open(report.impactVelocity(), report.center().y() - GROUND, report.submunitions(), report.radius(), new Random(7));
        double x = 0;
        double z = 0;
        double nearest = Double.MAX_VALUE;
        double furthest = 0;
        for (Vec3 way : ways) {
            Vec3 at = lands(report.center(), way);
            x += at.x() / ways.size();
            z += at.z() / ways.size();
            nearest = Math.min(nearest, at.horizontalDistance(target));
            furthest = Math.max(furthest, at.horizontalDistance(target));
        }
        double off = new Vec3(x, GROUND, z).horizontalDistance(target);
        assertTrue(off < radius * 0.6, "the middle of the patch is off by " + off);
        assertTrue(furthest > radius * 0.7 && furthest < radius * 1.7, "it covers " + furthest);
        assertTrue(nearest < radius * 0.6, "and the target itself: " + nearest);
    }

    @Test
    void aKamikazeDroneOpensOverTheTarget() {
        covers(OwaProfileTest.owaConfig(), new ClusterWarhead(10, 7, 18), 18, 7);
    }

    @Test
    void aShrapnelBurstIsRightAboveTheTarget() {
        Vec3 target = new Vec3(400, GROUND, 120);
        AirburstWarhead warhead = new AirburstWarhead(3, 6, 8);
        FlightController flight = LaunchScenario.coldLaunch(new Vec3(0, GROUND + 1, 0), target, new FlatTerrain(GROUND), OwaProfileTest.owaConfig(), warhead);
        while (!flight.status().isTerminal()) {
            flight.step(1.0 / 80);
        }
        assertEquals(FlightStatus.HIT, flight.status());
        assertEquals(8, flight.impactReport().center().y() - GROUND, 3);
        assertTrue(flight.impactReport().center().horizontalDistance(target) < 4, "not on its way there");
    }

    @Test
    void theyLandOneAfterAnother() {
        List<Vec3> ways = ClusterPattern.open(new Vec3(0, -30, 0), 18, 20, 10, new Random(1));
        double lowest = ways.stream().mapToDouble(Vec3::y).min().orElseThrow();
        double highest = ways.stream().mapToDouble(Vec3::y).max().orElseThrow();
        assertTrue(highest - lowest > 0.3, "not all at the same moment");
    }

    @Test
    void howeverFlatItComesInTheyDoNotFlyOnForever() {
        for (Vec3 way : ClusterPattern.open(new Vec3(80, 0.5, 0), 18, 20, 10, new Random(1))) {
            assertTrue(lands(new Vec3(0, GROUND + 18, 0), way).x() < 40);
        }
    }
}
