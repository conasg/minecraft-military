package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.sim.SimHarness;
import com.conasg.modernwarfare.core.sim.SimResult;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The full strike, end to end: cold-eject launch → acquisition → terrain-following cruise →
 * terminal pop-up/dive → impact. Asserts the missile lands within the hit radius of the
 * designated point on flat ground, from several azimuths and ranges.
 */
class FullStrikeTest {

    private static final double GROUND = 64.0;
    private final MissileConfig config = MissileConfig.defaults();
    private final TerrainSampler terrain = new FlatTerrain(GROUND);
    private final Vec3 launch = new Vec3(0, GROUND + 1, 0);

    private SimResult strike(Vec3 target) {
        return SimHarness.run(LaunchScenario.coldLaunch(launch, target, terrain, config));
    }

    @Test
    void hitsDownrangeTargetOnFlatGround() {
        SimResult r = strike(new Vec3(250, GROUND, 0));
        assertTrue(r.hit(), "expected HIT, got " + r);
        assertTrue(r.missDistance() <= config.hitRadius(), "miss " + r.missDistance());
    }

    @Test
    void hitsFromEveryAzimuth() {
        Vec3[] targets = {
                new Vec3(250, GROUND, 0),
                new Vec3(-250, GROUND, 0),
                new Vec3(0, GROUND, 250),
                new Vec3(0, GROUND, -250),
                new Vec3(180, GROUND, 180),
        };
        for (Vec3 t : targets) {
            SimResult r = strike(t);
            assertTrue(r.hit(), "expected HIT toward " + t + ", got " + r);
        }
    }

    @Test
    void hitsAcrossARangeOfDistances() {
        for (double dist : new double[]{120, 200, 350, 500}) {
            SimResult r = strike(new Vec3(dist, GROUND, 0));
            assertTrue(r.hit(), "expected HIT at distance " + dist + ", got " + r);
        }
    }

    @Test
    void climbsDuringFlightThenStrikes() {
        SimResult r = strike(new Vec3(300, GROUND, 0));
        assertTrue(r.hit(), "expected HIT, got " + r);
        // It should have cruised above the ground and popped up before diving.
        assertTrue(r.maxAltitude() > GROUND + config.cruiseClearance(),
                "expected a cruise/pop-up climb, maxAlt=" + r.maxAltitude());
    }
}
