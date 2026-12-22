package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WarheadTest {

    private final MissileConfig config = MissileConfig.defaults();

    private ImpactContext impactAt(Vec3 point, Vec3 velocity, boolean onTarget) {
        return new ImpactContext(point, velocity, onTarget, config);
    }

    @Test
    void inertWarheadProducesNoEffect() {
        ImpactReport r = new InertWarhead().detonate(
                impactAt(new Vec3(10, 64, 0), new Vec3(0, -40, 0), true));
        assertEquals(WarheadType.INERT, r.type());
        assertEquals(0.0, r.radius());
        assertEquals(0.0, r.power());
        assertFalse(r.destroysTerrain());
        assertEquals(ChemicalAgent.NONE, r.chemicalAgent(), "non-chemical reports carry no agent");
    }

    @Test
    void markerWarheadReportsAtImpactWithRadius() {
        Vec3 point = new Vec3(5, 64, -3);
        ImpactReport r = new MarkerWarhead(4.0).detonate(impactAt(point, new Vec3(30, -20, 0), true));
        assertEquals(WarheadType.MARKER, r.type());
        assertEquals(point, r.center());
        assertEquals(4.0, r.radius());
        assertFalse(r.destroysTerrain());
    }

    @Test
    void highExplosiveCarriesPowerAndImpactSpeed() {
        Vec3 vel = new Vec3(0, -45, 0);
        ImpactReport r = new HighExplosiveWarhead(6.0, 8.0, true)
                .detonate(impactAt(new Vec3(0, 64, 0), vel, true));
        assertEquals(WarheadType.HIGH_EXPLOSIVE, r.type());
        assertEquals(6.0, r.power());
        assertEquals(8.0, r.radius());
        assertTrue(r.destroysTerrain());
        assertEquals(45.0, r.impactSpeed(), 1e-9);
    }

    @Test
    void impactAngleIsSteepForADive() {
        // Velocity straight down => 90° below horizontal.
        ImpactContext straightDown = impactAt(Vec3.ZERO, new Vec3(0, -40, 0), true);
        assertEquals(90.0, straightDown.impactAngleDeg(), 1e-6);
        // Level velocity => 0°.
        ImpactContext level = impactAt(Vec3.ZERO, new Vec3(40, 0, 0), true);
        assertEquals(0.0, level.impactAngleDeg(), 1e-6);
    }

    @Test
    void airburstFuzesHighAndSparesTerrain() {
        Vec3 burst = new Vec3(0, 71, 0);
        AirburstWarhead w = new AirburstWarhead(5.0, 9.0, 7.0);
        assertEquals(7.0, w.fuzeHeight());
        ImpactReport r = w.detonate(impactAt(burst, new Vec3(10, -30, 0), true));
        assertEquals(WarheadType.AIRBURST, r.type());
        assertEquals(burst, r.center());
        assertEquals(5.0, r.power());
        assertFalse(r.destroysTerrain(), "an airburst must never crater");
    }

    @Test
    void chemicalAgentsDescribeAFieldNotABlast() {
        ImpactReport blister = new ChemicalWarhead(ChemicalAgent.BLISTER, 8.0, 10.0)
                .detonate(impactAt(Vec3.ZERO, new Vec3(0, -20, 0), true));
        assertEquals(WarheadType.CHEMICAL, blister.type());
        assertEquals(ChemicalAgent.BLISTER, blister.chemicalAgent());
        assertEquals("blister_agent", new ChemicalWarhead(ChemicalAgent.BLISTER).id());
        assertEquals(8.0, blister.radius());
        assertEquals(0.0, blister.power(), "an agent field is area denial, not a blast");
        assertFalse(blister.destroysTerrain());

        // The lethal agent is the same warhead with a different agent — the discriminator the
        // integration layer switches its effect mix on.
        ImpactReport nerve = new ChemicalWarhead(ChemicalAgent.NERVE)
                .detonate(impactAt(Vec3.ZERO, new Vec3(0, -20, 0), true));
        assertEquals(WarheadType.CHEMICAL, nerve.type());
        assertEquals(ChemicalAgent.NERVE, nerve.chemicalAgent());
        assertEquals("nerve_agent", new ChemicalWarhead(ChemicalAgent.NERVE).id());
    }

    @Test
    void bunkerBusterIsContactFuzedWithDepth() {
        BunkerBusterWarhead w = new BunkerBusterWarhead(8.0, 7.0);
        assertEquals(0.0, w.fuzeHeight(), "a penetrator strikes the surface, it doesn't airburst");
        ImpactReport r = w.detonate(impactAt(Vec3.ZERO, new Vec3(0, -50, 0), true));
        assertEquals(WarheadType.BUNKER_BUSTER, r.type());
        assertEquals(8.0, r.penetrationDepth());
        assertEquals(7.0, r.power());
        assertTrue(r.destroysTerrain());
    }

    @Test
    void clusterCarriesSubmunitionCountAndSpread() {
        ImpactReport r = new ClusterWarhead(16, 9.0, 16.0).detonate(impactAt(Vec3.ZERO, new Vec3(0, -30, 0), true));
        assertEquals(WarheadType.CLUSTER, r.type());
        assertEquals(16, r.submunitions());
        assertEquals(9.0, r.radius());
    }

    @Test
    void thermobaricComesInTwoSizes() {
        ImpactReport light = ThermobaricWarhead.light().detonate(impactAt(Vec3.ZERO, new Vec3(0, -30, 0), true));
        ImpactReport heavy = ThermobaricWarhead.heavy().detonate(impactAt(Vec3.ZERO, new Vec3(0, -30, 0), true));
        assertEquals(WarheadType.THERMOBARIC, light.type());
        assertTrue(heavy.power() > light.power() * 3);
        assertTrue(WarheadRegistry.withDefaults().has("thermobaric"));
        assertTrue(WarheadRegistry.withDefaults().has("thermobaric_light"));
    }

    @Test
    void napalmDescribesAFireField() {
        ImpactReport r = new NapalmWarhead(10.0, 6.0).detonate(impactAt(Vec3.ZERO, new Vec3(0, -30, 0), true));
        assertEquals(WarheadType.NAPALM, r.type());
        assertEquals(10.0, r.radius());
        assertFalse(r.destroysTerrain());
    }

    @Test
    void registryRegistersAndRetrievesById() {
        WarheadRegistry reg = WarheadRegistry.withDefaults();
        assertTrue(reg.has("inert"));
        assertTrue(reg.has("marker"));
        assertTrue(reg.has("high_explosive"));
        assertTrue(reg.has("airburst"));
        assertTrue(reg.has("blister_agent"));
        assertTrue(reg.has("nerve_agent"));
        assertTrue(reg.has("bunker_buster"));
        assertTrue(reg.has("cluster"));
        assertTrue(reg.has("napalm"));
        assertEquals("high_explosive", reg.get("high_explosive").orElseThrow().id());
        assertTrue(reg.get("nonexistent").isEmpty());

        // Adding a new warhead type is just implementing the interface — the extension seam.
        reg.register(new Warhead() {
            @Override
            public String id() {
                return "custom";
            }

            @Override
            public ImpactReport detonate(ImpactContext ctx) {
                return ImpactReport.marker(ctx.impactPoint(), 99.0, ctx.impactVelocity());
            }
        });
        assertTrue(reg.has("custom"));
        assertEquals(99.0, reg.get("custom").orElseThrow()
                .detonate(impactAt(Vec3.ZERO, new Vec3(0, -10, 0), true)).radius());
    }

    @Test
    void defaultWarheadIsInert() {
        assertEquals("inert", WarheadRegistry.defaultWarhead().id());
    }
}
