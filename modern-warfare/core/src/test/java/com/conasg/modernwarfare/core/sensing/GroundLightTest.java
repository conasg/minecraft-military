package com.conasg.modernwarfare.core.sensing;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroundLightTest {

    @Test
    void runwayLightNeverFlashesOrGoesDarkOnApproach() {
        GroundLight light = GroundLight.RUNWAY_WHITE;
        for (double distance = 390; distance > 10; distance--) {
            double near = GroundLight.near(distance);
            double both = 0.7 * near + light.strength(distance, near);
            assertEquals(0.7, both, 0.01, "at " + distance);
        }
    }

    @Test
    void lampsFadeOutInsteadOfVanishing() {
        for (GroundLight light : GroundLight.values()) {
            double before = 0;
            for (double distance = light.reach(); distance > 20; distance -= 5) {
                double now = light.strength(distance, light.isRunway() ? GroundLight.near(distance) : 0);
                assertTrue(Math.abs(now - before) < 0.08, light + " at " + distance);
                before = now;
            }
        }
    }

    @Test
    void glowGetsFinerFarAway() {
        double close = GroundLight.BULB.size(390) / 390;
        double far = GroundLight.BULB.size(2000) / 2000;
        assertTrue(far < close * 0.5 && far > close * 0.2);
        assertTrue(GroundLight.RUNWAY_WHITE.strength(3000, 0) > 0.2, "a pilot must still find the runway");
    }
}
