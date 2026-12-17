package com.conasg.modernwarfare.core.ui;

import com.conasg.modernengineering.core.ui.PixelSurface;
import com.conasg.modernengineering.core.ui.TacticalChrome;
import com.conasg.modernengineering.core.ui.TacticalTheme;
import com.conasg.modernwarfare.core.comms.RadioChannel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class TacticalUiFrameworkTest {

    @Test
    void tabletChassisReturnsInsetScreenAndRegistersBezelButtons() {
        PixelSurface s = new PixelSurface(485, 337);
        s.beginFrame(0x00000000);
        TacticalChrome.Rect screen = TacticalChrome.drawTabletChassis(
                s, 0, 0, 484, 336, true,
                "min", "<<", "Minimise", "close", "Close", null, null);

        assertTrue(screen.w() >= 450 && screen.h() >= 300);
        assertEquals(2, s.hitRegionCount());
        // Corner chamfer at (0, 0) stays transparent
        assertEquals(0, (s.pixels()[0] >>> 24) & 0xFF);
    }

    @Test
    void signalIconDrawsGreenAmberAndRedOfflineDistinctly() {
        PixelSurface strong = new PixelSurface(32, 16);
        strong.beginFrame(TacticalTheme.SCREEN_HEADER);
        TacticalChrome.drawSignalIcon(strong, 28, 13, 10, 5, 90, false);

        PixelSurface weak = new PixelSurface(32, 16);
        weak.beginFrame(TacticalTheme.SCREEN_HEADER);
        TacticalChrome.drawSignalIcon(weak, 28, 13, 10, 5, 25, false);

        PixelSurface offline = new PixelSurface(32, 16);
        offline.beginFrame(TacticalTheme.SCREEN_HEADER);
        TacticalChrome.drawSignalIcon(offline, 28, 13, 10, 5, 0, false);

        assertTrue(containsColor(strong, TacticalTheme.GREEN));
        assertFalse(containsColor(strong, TacticalTheme.RED));
        assertTrue(containsColor(weak, TacticalTheme.AMBER));
        assertTrue(containsColor(offline, TacticalTheme.RED));
    }

    @Test
    void radioViewRendersAndRegistersInteractiveKeys() {
        PixelSurface s = new PixelSurface(TacticalRadioView.CANVAS_W, TacticalRadioView.CANVAS_H);
        TacticalRadioView.State st = new TacticalRadioView.State(
                true, new RadioChannel(5, 0, true, 80), null, 85, false,
                false, false, "", true, List.of(), true, true, "-", true, null, null);
        TacticalRadioView.render(s, st);

        assertTrue(s.hitRegionCount() >= 25);
        assertTrue(containsColor(s, TacticalTheme.GREEN));
        assertTrue(containsColor(s, TacticalTheme.OLIVE_BASE));
    }

    @Test
    void scrambledRadioRendersStaticWarningWithoutChannelPills() {
        PixelSurface s = new PixelSurface(TacticalRadioView.CANVAS_W, TacticalRadioView.CANVAS_H);
        TacticalRadioView.State st = new TacticalRadioView.State(
                true, new RadioChannel(5, 0, true, 80), "ALPHA", 0, true,
                false, false, "", true, List.of(), true, true, "-", true, null, null, true);
        TacticalRadioView.render(s, st);

        // Channel pills inside the LCD should not be registered when scrambled
        assertNull(s.hitTest(30, 72));
        assertTrue(containsColor(s, TacticalTheme.RED) || containsColor(s, TacticalTheme.AMBER));
    }

    @Test
    void monitorAndContainerBezelsRenderCleanly() {
        PixelSurface mon = new PixelSurface(320, 240);
        mon.beginFrame(0x00000000);
        TacticalChrome.Rect scr = TacticalChrome.drawMonitorChassis(
                mon, 0, 0, 319, 239, 12, 16, 12, true, "close", "Close", null, null);
        assertTrue(scr.w() >= 290 && scr.h() >= 200);
        assertEquals(1, mon.hitRegionCount());
        assertTrue(containsColor(mon, TacticalTheme.MONITOR_BASE));
        assertTrue(containsColor(mon, TacticalTheme.GREEN));

        PixelSurface ctr = new PixelSurface(196, 188);
        ctr.beginFrame(0x00000000);
        TacticalChrome.drawContainerChassis(ctr, 0, 0, 196, 188, 90);
        assertTrue(containsColor(ctr, TacticalTheme.MONITOR_BASE));
        assertTrue(containsColor(ctr, TacticalTheme.SCREEN_BG));
    }

    private static boolean containsColor(PixelSurface s, int rgb) {
        int target = rgb & 0xFFFFFF;
        for (int p : s.pixels()) {
            if ((p & 0xFFFFFF) == target) {
                return true;
            }
        }
        return false;
    }
}
