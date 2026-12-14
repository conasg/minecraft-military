package com.conasg.modernwarfare.core.drone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DroneEnduranceTest {

    @Test
    void neutralInputConsumesTheHoverRate() {
        float remaining = DroneEndurance.remainingAfterTick(
                1.0f, DroneInputs.NEUTRAL, 100, 0.05, 0.6);

        assertEquals(0.9995f, remaining, 1.0e-7f);
    }

    @Test
    void hardestControlAxisAppliesTheManoeuvreMultiplierOnce() {
        DroneInputs inputs = new DroneInputs(0.5, -1.0, 0.75, 1.0);

        float remaining = DroneEndurance.remainingAfterTick(1.0f, inputs, 100, 0.05, 0.6);

        assertEquals(0.9992f, remaining, 1.0e-7f);
    }

    @Test
    void depletedAndInvalidHighChargeAreClamped() {
        assertEquals(0.0f, DroneEndurance.remainingAfterTick(
                0.0001f, DroneInputs.NEUTRAL, 100, 0.05, 0.6));
        assertEquals(1.0f, DroneEndurance.remainingAfterTick(
                2.0f, DroneInputs.NEUTRAL, 100, 0.05, 0.6));
    }
}
