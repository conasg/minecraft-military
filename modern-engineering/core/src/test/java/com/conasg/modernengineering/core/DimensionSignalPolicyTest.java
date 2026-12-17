package com.conasg.modernengineering.core;

import com.conasg.modernengineering.core.ui.PixelSurface;
import com.conasg.modernengineering.core.ui.TacticalTheme;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class DimensionSignalPolicyTest {

    @Test
    void overworldWithoutCeilingIsClear() {
        assertFalse(DimensionSignalPolicy.isScrambledDimensionId(DimensionSignalPolicy.OVERWORLD_ID));
        assertFalse(DimensionSignalPolicy.isScrambled(DimensionSignalPolicy.OVERWORLD_ID, false));
        assertFalse(DimensionSignalPolicy.isScrambled("custom:open_sky_world", false));
    }

    @Test
    void netherEndAndCeilingDimensionsAreScrambled() {
        assertTrue(DimensionSignalPolicy.isScrambledDimensionId(DimensionSignalPolicy.NETHER_ID));
        assertTrue(DimensionSignalPolicy.isScrambledDimensionId(DimensionSignalPolicy.END_ID));
        assertTrue(DimensionSignalPolicy.isScrambled(DimensionSignalPolicy.NETHER_ID, true));
        assertTrue(DimensionSignalPolicy.isScrambled(DimensionSignalPolicy.NETHER_ID, false));
        assertTrue(DimensionSignalPolicy.isScrambled(DimensionSignalPolicy.END_ID, false));
        assertTrue(DimensionSignalPolicy.isScrambled("custom:cave_realm", true));
    }

    @Test
    void detailLabelsMatchDimensionCause() {
        assertEquals("NETHER INTERFERENCE",
                DimensionSignalPolicy.detailLabel(DimensionSignalPolicy.NETHER_ID, true));
        assertEquals("END VOID INTERFERENCE",
                DimensionSignalPolicy.detailLabel(DimensionSignalPolicy.END_ID, false));
        assertEquals("ROOF / CEILING INTERFERENCE",
                DimensionSignalPolicy.detailLabel("custom:underground", true));
    }

    @Test
    void scrambledStaticDrawsSnowAndRedWarning() {
        PixelSurface s = new PixelSurface(240, 160);
        s.beginFrame(0xFF000000);
        s.drawScrambledStatic(0, 0, 240, 160, "SIGNAL SCRAMBLED", "NETHER INTERFERENCE", 0L);

        boolean hasRed = false;
        boolean hasAmber = false;
        int distinctNonBlack = 0;
        for (int p : s.pixels()) {
            int rgb = p & 0xFFFFFF;
            if (rgb == (TacticalTheme.RED & 0xFFFFFF)) {
                hasRed = true;
            }
            if (rgb == (TacticalTheme.AMBER & 0xFFFFFF)) {
                hasAmber = true;
            }
            if (rgb != 0) {
                distinctNonBlack++;
            }
        }
        assertTrue(hasRed, "Expected red warning indicator on scrambled static screen");
        assertTrue(hasAmber, "Expected amber subtitle text on scrambled static screen");
        assertTrue(distinctNonBlack > 10_000, "Expected full-surface animated static snow");
    }
}
