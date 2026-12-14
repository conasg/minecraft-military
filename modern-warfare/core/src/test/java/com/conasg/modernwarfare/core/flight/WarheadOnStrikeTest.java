package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.sim.SimHarness;
import com.conasg.modernwarfare.core.sim.SimResult;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.AirburstWarhead;
import com.conasg.modernwarfare.core.warhead.BunkerBusterWarhead;
import com.conasg.modernwarfare.core.warhead.ClusterWarhead;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.WarheadType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The warhead seam exercised through a full flight: the effect fires at the strike. */
class WarheadOnStrikeTest {

    private static final double GROUND = 64.0;
    private final MissileConfig config = MissileConfig.defaults();
    private final TerrainSampler terrain = new FlatTerrain(GROUND);
    private final Vec3 launch = new Vec3(0, GROUND + 1, 0);

    @Test
    void defaultStrikeIsInertButReported() {
        SimResult r = SimHarness.run(LaunchScenario.coldLaunch(launch, new Vec3(250, GROUND, 0), terrain, config));
        assertTrue(r.hit(), "expected HIT, got " + r);
        assertNotNull(r.impactReport(), "a surface strike should produce an impact report");
        assertEquals(WarheadType.INERT, r.impactReport().type(), "v1 default warhead is inert");
    }

    @Test
    void highExplosiveDetonatesOnTargetWithImpactSpeed() {
        Vec3 target = new Vec3(280, GROUND, 0);
        SimResult r = SimHarness.run(LaunchScenario.coldLaunch(
                launch, target, terrain, config, new HighExplosiveWarhead(5.0, 7.0, true)));
        assertTrue(r.hit(), "expected HIT, got " + r);
        assertNotNull(r.impactReport());
        assertEquals(WarheadType.HIGH_EXPLOSIVE, r.impactReport().type());
        assertEquals(5.0, r.impactReport().power());
        // It struck near the target, fast, in a dive.
        assertTrue(r.impactReport().center().distance(target) <= config.hitRadius(),
                "blast centred on target");
        assertTrue(r.impactReport().impactSpeed() > 20, "should impact at speed, got "
                + r.impactReport().impactSpeed());
    }

    @Test
    void airburstFuzesAboveTheTargetNotOnIt() {
        Vec3 target = new Vec3(260, GROUND, 0);
        AirburstWarhead warhead = new AirburstWarhead(5.0, 9.0, 7.0);
        SimResult r = SimHarness.run(LaunchScenario.coldLaunch(launch, target, terrain, config, warhead));
        assertTrue(r.hit(), "a burst whose footprint covers the aim point is a HIT, got " + r);
        assertEquals(WarheadType.AIRBURST, r.impactReport().type());
        double burstHeight = r.impactReport().center().y() - GROUND;
        assertTrue(burstHeight > 4.0 && burstHeight <= 7.1,
                "burst should sit just under the 7-block fuze height, got " + burstHeight);
        double horiz = Math.hypot(r.impactReport().center().x() - target.x(),
                r.impactReport().center().z() - target.z());
        assertTrue(horiz < 8.0, "burst should be nearly overhead the target, got " + horiz);
    }

    @Test
    void clusterOpensHighWithItsSubmunitionCount() {
        Vec3 target = new Vec3(260, GROUND, 0);
        ClusterWarhead warhead = new ClusterWarhead(16, 9.0, 16.0);
        SimResult r = SimHarness.run(LaunchScenario.coldLaunch(launch, target, terrain, config, warhead));
        assertTrue(r.hit(), "the projected footprint lands on target -> HIT, got " + r);
        assertEquals(WarheadType.CLUSTER, r.impactReport().type());
        assertEquals(16, r.impactReport().submunitions());
        double burstHeight = r.impactReport().center().y() - GROUND;
        assertTrue(burstHeight > 10.0 && burstHeight <= 16.1,
                "should open just under the 16-block fuze, got " + burstHeight);
    }

    @Test
    void bunkerBusterStillStrikesTheSurface() {
        Vec3 target = new Vec3(260, GROUND, 0);
        SimResult r = SimHarness.run(LaunchScenario.coldLaunch(
                launch, target, terrain, config, new BunkerBusterWarhead(8.0, 7.0)));
        assertTrue(r.hit(), "expected HIT, got " + r);
        assertEquals(WarheadType.BUNKER_BUSTER, r.impactReport().type());
        assertEquals(8.0, r.impactReport().penetrationDepth());
        // Contact fuze: the strike registers within hitRadius of the aim point (the swept
        // proximity test), i.e. essentially at the surface — never an airburst.
        assertEquals(GROUND, r.impactReport().center().y(), config.hitRadius() + 0.1,
                "a contact fuze detonates at the surface, not at fuze height above it");
    }
}
