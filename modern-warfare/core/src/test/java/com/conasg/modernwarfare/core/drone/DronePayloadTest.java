package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.core.grenade.GrenadeKind;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DronePayloadTest {

    @Test
    void everyGrenadeAndBothMinesCanBeDropped() {
        for (GrenadeKind grenade : GrenadeKind.values()) {
            assertTrue(Arrays.stream(DronePayload.values()).anyMatch(p -> p.grenade() == grenade), grenade + " cannot be carried");
        }
        for (ChargeKind charge : ChargeKind.values()) {
            assertEquals(charge.isMine() && !charge.isScattered(), Arrays.stream(DronePayload.values()).anyMatch(p -> p.mine() == charge), charge + " should only be carried if it is a mine");
        }
    }

    @Test
    void savesFindTheirPayloadAgain() {
        for (DronePayload payload : DronePayload.values()) {
            assertEquals(payload, DronePayload.byId(payload.id()));
        }
        assertNull(DronePayload.byId(""));
    }

    /** The heaviest still leaves more than half of the flight, or nobody would carry it. */
    @Test
    void whatIsHeavyCostsFlightTime() {
        for (DronePayload payload : DronePayload.values()) {
            assertTrue(payload.drain() > 1 && payload.drain() < 2, payload + " drains " + payload.drain());
            assertTrue(payload.drain() <= DronePayload.ANTI_TANK_MINE.drain());
        }
        assertTrue(DronePayload.ANTI_TANK_WARHEAD.drain() > DronePayload.FRAG.drain());
    }
}
