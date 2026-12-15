package com.conasg.modernwarfare.core.comms;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CommsMeshTest {

    @Test
    void solarBatterySurvivesFullNightAndRechargesInDaylightAndDrainsInCave() {
        SolarBatteryCell cell = new SolarBatteryCell();
        // Full 10-minute Minecraft night (12,000 ticks) in darkness -> still > 50% charged!
        cell.tick(0.0, true, 12_000);
        assertTrue(cell.isPowered());
        assertTrue(cell.percent() >= 55, "Should survive night with generous leeway, got " + cell.percent() + "%");

        // Morning daylight (6,000 ticks) -> back to 100%
        cell.tick(1.0, true, 6_000);
        assertEquals(100, cell.percent());

        // Deep cave for 31,000 ticks -> drains to 0 and shuts off
        cell.tick(0.0, true, 31_000);
        assertFalse(cell.isPowered());
        assertEquals(0, cell.percent());
    }

    @Test
    void overburdenAndJammingDegradeRfRealistically() {
        Vec3 a = new Vec3(0, 70, 0);
        Vec3 b = new Vec3(60, 70, 0);

        var clear = RfAttenuation.evaluate(a, b, 280.0, 0.0, 0.0, 0.0);
        assertTrue(clear.connected());
        assertEquals(1.0, clear.snr(), 1e-6);
        assertFalse(clear.jamDominated());

        var underground = RfAttenuation.evaluate(a, b, 280.0, 18.0, 0.0, 0.0);
        assertTrue(underground.snr() < 0.35, "Deep rock overburden should heavily attenuate signal");
        assertFalse(underground.jamDominated());

        var buried = RfAttenuation.evaluate(a, b, 280.0, 30.0, 0.0, 0.0);
        assertFalse(buried.connected());

        var jammed = RfAttenuation.evaluate(a, b, 280.0, 0.0, 0.75, 0.0);
        assertTrue(jammed.snr() < 0.40);
        assertTrue(jammed.jamDominated(), "Enemy jammer should flag jamDominated for radio DSP");

        var satcomJammed = RfAttenuation.evaluate(a, new Vec3(5000, 70, 0),
                Double.POSITIVE_INFINITY, 0.0, 0.75, 0.70);
        assertTrue(satcomJammed.connected());
        assertTrue(satcomJammed.snr() > 0.70, "SATCOM resists 70% of EW jamming");
    }

    @Test
    void multiHopFieldRelaysAndSatcomBridgeDistantEndpoints() {
        var alice = new CommsMesh.Endpoint(new Vec3(0, 70, 0), CommsMesh.HANDHELD_DIRECT_RANGE, 0, 0, 0);
        var bob = new CommsMesh.Endpoint(new Vec3(900, 70, 0), CommsMesh.HANDHELD_DIRECT_RANGE, 0, 0, 0);

        // Without relays, 900m exceeds handheld direct range (280m)
        assertFalse(CommsMesh.connectEndpoints(alice, bob, List.of()).connected());

        // Place two field relays at x=250 and x=650 (400m apart, within 480m relay range)
        CommsNode r1 = new CommsNode("r1", "t_a", new Vec3(250, 90, 0), CommsNode.NodeKind.FIELD_RELAY,
                480.0, 0.0, true, 0.0, 0.0, Set.of());
        CommsNode r2 = new CommsNode("r2", "t_a", new Vec3(650, 90, 0), CommsNode.NodeKind.FIELD_RELAY,
                480.0, 0.0, true, 0.0, 0.0, Set.of());

        var linked = CommsMesh.connectEndpoints(alice, bob, List.of(r1, r2));
        assertTrue(linked.connected());
        assertTrue(linked.relayed());
        assertEquals(2, linked.hops());

        // Power down r2 -> link drops
        CommsNode r2Dead = new CommsNode("r2", "t_a", new Vec3(650, 90, 0), CommsNode.NodeKind.FIELD_RELAY,
                480.0, 0.0, false, 0.0, 0.0, Set.of());
        assertFalse(CommsMesh.connectEndpoints(alice, bob, List.of(r1, r2Dead)).connected());

        // Two SATCOM dishes 10,000 blocks apart bridge globally!
        var farBob = new CommsMesh.Endpoint(new Vec3(10_000, 70, 0), CommsMesh.HANDHELD_DIRECT_RANGE, 0, 0, 0);
        CommsNode satA = new CommsNode("satA", "t_a", new Vec3(50, 80, 0), CommsNode.NodeKind.SATCOM,
                Double.POSITIVE_INFINITY, 0.70, true, 0.0, 0.0, Set.of());
        CommsNode satB = new CommsNode("satB", "t_a", new Vec3(10_050, 80, 0), CommsNode.NodeKind.SATCOM,
                Double.POSITIVE_INFINITY, 0.70, true, 0.0, 0.0, Set.of());
        var global = CommsMesh.connectEndpoints(alice, farBob, List.of(satA, satB));
        assertTrue(global.connected());
        assertTrue(global.snr() > 0.85);
    }
}
