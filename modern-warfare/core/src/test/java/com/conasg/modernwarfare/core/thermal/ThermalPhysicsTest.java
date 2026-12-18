package com.conasg.modernwarfare.core.thermal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThermalPhysicsTest {

    @Test
    void voxelTempEncodingRoundTripsSmoothlyAcrossFullRange() {
        float[] samples = {-20f, -5f, 12f, 37f, 75f, 100f, 300f, 650f, 1100f};
        float prevNorm = -1f;
        for (float c : samples) {
            float norm = ThermalPalette.encodeVoxelTemp(c);
            assertTrue(norm > prevNorm, "Encoding must be strictly monotonic at " + c + " C");
            prevNorm = norm;
            float decoded = ThermalPalette.decodeVoxelTemp(norm);
            assertEquals(c, decoded, 0.25f, "Round-trip error too large at " + c + " C");
        }
    }

    @Test
    void ironbowLuminanceIncreasesMonotonicallyFromColdToHot() {
        float prevLum = -1f;
        for (int i = 0; i <= 20; i++) {
            float t = i / 20.0f;
            float[] rgb = ThermalPalette.sampleIronbow(t);
            float lum = ThermalPalette.luminance(rgb);
            assertTrue(lum >= prevLum - 1e-4f, "Ironbow luminance regressed at t=" + t);
            prevLum = lum;
        }
        float[] cold = ThermalPalette.sampleIronbow(0.0f);
        float[] hot = ThermalPalette.sampleIronbow(1.0f);
        assertTrue(cold[2] > cold[0], "Cold end of Ironbow should be deep navy/indigo");
        assertTrue(hot[0] > 0.95f && hot[1] > 0.95f && hot[2] > 0.90f, "Hot end of Ironbow should be white-hot");
    }

    @Test
    void daytimeOutdoorsProducesStrongSolarBloomWhileNightMaximizesContrast() {
        var night = ThermalSignatureModel.computeSensorFrame(
                ThermalSignatureModel.EnvironmentKind.OVERWORLD, 0.8f, 64.0, -0.7f, 0.0f, 1.0f, 37.0f);
        var midday = ThermalSignatureModel.computeSensorFrame(
                ThermalSignatureModel.EnvironmentKind.OVERWORLD, 0.8f, 64.0, 0.95f, 0.0f, 1.0f, 37.0f);
        var undergroundDay = ThermalSignatureModel.computeSensorFrame(
                ThermalSignatureModel.EnvironmentKind.OVERWORLD, 0.8f, 30.0, 0.95f, 0.0f, 0.0f, 37.0f);

        assertTrue(midday.solarWashout() > 0.75f, "Midday clear sun should produce strong solar bloom/washout");
        assertTrue(midday.solarHeatBoostC() > 15.0f, "Midday sun should heat sunlit terrain significantly");
        assertEquals(0.0f, night.solarWashout(), 1e-4f, "Night should have zero solar washout");
        assertTrue(undergroundDay.solarWashout() < midday.solarWashout() * 0.45f,
                "Underground/indoor shade should dramatically reduce daytime solar washout");

        // Human (37 C) contrast over ambient background should be dramatically stronger at night than midday
        float nightHuman = ThermalPalette.normalizeDisplay(37.2f, night.minDisplayTempC(), night.maxDisplayTempC());
        float nightBg = ThermalPalette.normalizeDisplay(night.ambientTempC(), night.minDisplayTempC(), night.maxDisplayTempC());
        float dayHuman = ThermalPalette.normalizeDisplay(37.2f, midday.minDisplayTempC(), midday.maxDisplayTempC());
        float daySunlitBg = ThermalPalette.normalizeDisplay(
                midday.ambientTempC() + midday.solarHeatBoostC() * 0.65f,
                midday.minDisplayTempC(), midday.maxDisplayTempC());

        assertTrue((nightHuman - nightBg) > 0.45f, "Humans should pop strongly at night");
        assertTrue((nightHuman - nightBg) > (dayHuman - daySunlitBg) + 0.25f,
                "Midday solar-heated terrain should compress thermal contrast vs night");
    }

    @Test
    void entityAndMotorAndBlastTemperaturesFollowPhysicalHierarchy() {
        float ambient = 12.0f;
        float undead = ThermalSignatureModel.entityTemperatureC(
                ThermalSignatureModel.EntityThermalClass.UNDEAD, ambient, false, 0f, 0f);
        float player = ThermalSignatureModel.entityTemperatureC(
                ThermalSignatureModel.EntityThermalClass.PLAYER, ambient, false, 0f, 0f);
        float armoredPlayer = ThermalSignatureModel.entityTemperatureC(
                ThermalSignatureModel.EntityThermalClass.PLAYER, ambient, false, 0f, 1.0f);
        float droneFlying = ThermalSignatureModel.entityTemperatureC(
                ThermalSignatureModel.EntityThermalClass.FPV_DRONE, ambient, false, 1.0f, 0f);
        float rocket = ThermalSignatureModel.entityTemperatureC(
                ThermalSignatureModel.EntityThermalClass.ROCKET_MISSILE, ambient, false, 1.0f, 0f);
        float nukePrompt = ThermalSignatureModel.blastTemperatureC(2_000_000.0, 0.2, 40.0, true);
        float nukeLate = ThermalSignatureModel.blastTemperatureC(2_000_000.0, 35.0, 40.0, true);

        assertTrue(undead < player - 15.0f, "Undead should be dramatically cooler than living players");
        assertTrue(armoredPlayer < player && armoredPlayer > ambient + 15.0f,
                "Armor slightly insulates without hiding the player");
        assertTrue(droneFlying > player, "Running FPV brushless motors should be hotter than skin");
        assertTrue(rocket > 1000.0f, "Active rocket motor exhaust should exceed 1000 C");
        assertTrue(nukePrompt > 3500.0f && nukeLate < nukePrompt * 0.35f,
                "Nuclear fireball should start blistering hot and cool over time");
    }
}
