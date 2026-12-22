package com.conasg.modernwarfare.core.vision;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.vision.VisionProfile.Display;
import com.conasg.modernwarfare.core.vision.VisionProfile.Sensor;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class VisionProfileTest {

    @Test
    void everySensorWorksOnEveryDisplay() {
        for (Sensor sensor : Sensor.values()) {
            for (Display display : Display.values()) {
                VisionProfile p = VisionProfile.of(sensor, display);
                assertEquals(sensor, p.sensor());
                assertEquals(display, p.display());
                assertEquals(1.0f, p.linkSignal());
                assertFalse(p.spotMeter());
            }
        }
    }

    @Test
    void shaderIdsAreDistinct() {
        assertEquals(Sensor.values().length,
                Arrays.stream(Sensor.values()).mapToInt(Sensor::shaderId).distinct().count());
        assertEquals(Display.values().length,
                Arrays.stream(Display.values()).mapToInt(Display::shaderId).distinct().count());
    }

    @Test
    void pureThermalNeedsNoLightAndPureIntensifierSeesNoHeat() {
        assertFalse(Sensor.THERMAL_WHITE_HOT.amplifiesLight());
        assertFalse(Sensor.THERMAL_BLACK_HOT.amplifiesLight());
        assertTrue(Sensor.FUSED.amplifiesLight() && Sensor.FUSED.seesHeat());
        assertFalse(Sensor.INTENSIFIER.seesHeat());
    }

    @Test
    void gainAndSignalStayInRange() {
        VisionProfile p = VisionProfile.of(Sensor.FUSED, Display.ANALOG_LINK);
        assertEquals(VisionProfile.MAX_GAIN, p.withThermalGain(9f).thermalGain());
        assertEquals(VisionProfile.MIN_GAIN, p.withThermalGain(-1f).thermalGain());
        assertEquals(0f, p.withLinkSignal(-0.5f).linkSignal());
        assertEquals(1f, p.withLinkSignal(2f).linkSignal());
        assertEquals(0f, p.withLinkSignal(Float.NaN).linkSignal());
    }

    @Test
    void changingOneSettingKeepsTheRest() {
        VisionProfile p = VisionProfile.of(Sensor.THERMAL_BLACK_HOT, Display.ANALOG_LINK)
                .withThermalGain(0.3f).withSpotMeter().withLinkSignal(0.4f);
        assertEquals(new VisionProfile(Sensor.THERMAL_BLACK_HOT, Display.ANALOG_LINK, 0.3f, 0.4f, true), p);
    }
}
