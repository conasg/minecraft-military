package com.conasg.modernwarfare.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceLayoutStateTest {

    @Test
    void minimiseLeftAndRightFollowExactSlidingFocusSequence() {
        WorkspaceLayoutState state = new WorkspaceLayoutState(WorkspaceLayoutMode.SPLIT);
        assertEquals(WorkspaceLayoutMode.SPLIT, state.preferredMode());

        // Start SPLIT -> click minimise left -> radio goes away, tablet is max
        assertEquals(WorkspaceLayoutMode.TABLET_ONLY, state.minimiseLeft(true));
        // Click minimise left again -> stays TABLET_ONLY
        assertEquals(WorkspaceLayoutMode.TABLET_ONLY, state.minimiseLeft(true));

        // Click minimise right -> radio comes back (SPLIT)
        assertEquals(WorkspaceLayoutMode.SPLIT, state.minimiseRight(true));
        // Click minimise right again -> tablet goes away, radio is centered (RADIO_ONLY)
        assertEquals(WorkspaceLayoutMode.RADIO_ONLY, state.minimiseRight(true));
        // Click minimise right again -> stays RADIO_ONLY
        assertEquals(WorkspaceLayoutMode.RADIO_ONLY, state.minimiseRight(true));

        // Click minimise left from RADIO_ONLY -> tablet comes back (SPLIT)
        assertEquals(WorkspaceLayoutMode.SPLIT, state.minimiseLeft(true));
    }

    @Test
    void singleDeviceOrDirectHotbarOpenDoesNotMutatePreferredMode() {
        WorkspaceLayoutState state = new WorkspaceLayoutState(WorkspaceLayoutMode.TABLET_ONLY);

        // Player only has radio -> shows RADIO_ONLY with no edge tabs
        var radioOnly = state.computeLayout(640, 360, true, false, null);
        assertEquals(WorkspaceLayoutMode.RADIO_ONLY, radioOnly.effectiveMode());
        assertFalse(radioOnly.dualCapable());
        assertFalse(radioOnly.radioPane().isEmpty());
        assertTrue(radioOnly.tabletPane().isEmpty());
        assertTrue(radioOnly.leftEdgeTab().isEmpty());
        assertTrue(radioOnly.rightEdgeTab().isEmpty());

        // Direct hotbar activation of radio when carrying both -> shows only radio, no edge tab, preference preserved
        var direct = state.computeLayout(640, 360, true, true, WorkspaceLayoutMode.RADIO_ONLY);
        assertEquals(WorkspaceLayoutMode.RADIO_ONLY, direct.effectiveMode());
        assertFalse(direct.dualCapable());
        assertTrue(direct.rightEdgeTab().isEmpty());
        assertEquals(WorkspaceLayoutMode.TABLET_ONLY, state.preferredMode());
    }

    @Test
    void splitLayoutPlacesRadioOnLeftAndTabletOnRightAtExactEqualHeightWithoutOverlap() {
        WorkspaceLayoutState state = new WorkspaceLayoutState(WorkspaceLayoutMode.SPLIT);
        int[][] viewports = {{480, 270}, {640, 360}, {960, 540}, {1280, 720}};
        for (int[] vp : viewports) {
            int sw = vp[0], sh = vp[1];
            var layout = state.computeLayout(sw, sh, true, true, null);

            assertEquals(WorkspaceLayoutMode.SPLIT, layout.effectiveMode());
            assertTrue(layout.dualCapable());
            assertFalse(layout.radioPane().isEmpty());
            assertFalse(layout.tabletPane().isEmpty());
            assertEquals(layout.radioPane().h(), layout.tabletPane().h(),
                    "Radio and Tablet must share exact equal height in SPLIT at " + sw + "x" + sh);
            assertEquals(layout.radioPane().y(), layout.tabletPane().y(),
                    "Radio and Tablet top/bottom edges must align flush in SPLIT at " + sw + "x" + sh);
            assertTrue(layout.radioPane().x() + layout.radioPane().w() < layout.tabletPane().x(),
                    "Radio pane must be strictly left of Tablet pane at " + sw + "x" + sh);
            assertTrue(layout.tabletPane().x() + layout.tabletPane().w() <= sw,
                    "Tablet must stay inside screen bounds at " + sw + "x" + sh);
            assertTrue(layout.leftEdgeTab().isEmpty());
            assertTrue(layout.rightEdgeTab().isEmpty());
        }
    }

    @Test
    void maximisedModesExposeCorrectSideEdgeTabsAndKeepPanesInBounds() {
        WorkspaceLayoutState state = new WorkspaceLayoutState(WorkspaceLayoutMode.TABLET_ONLY);
        var tabOnly = state.computeLayout(640, 360, true, true, null);
        assertFalse(tabOnly.leftEdgeTab().isEmpty());
        assertEquals(0, tabOnly.leftEdgeTab().x());
        assertTrue(tabOnly.rightEdgeTab().isEmpty());
        assertTrue(tabOnly.tabletPane().x() >= tabOnly.leftEdgeTab().w());

        state.setPreferredMode(WorkspaceLayoutMode.RADIO_ONLY);
        var radOnly = state.computeLayout(640, 360, true, true, null);
        assertTrue(radOnly.leftEdgeTab().isEmpty());
        assertFalse(radOnly.rightEdgeTab().isEmpty());
        assertEquals(640 - WorkspaceLayoutState.EDGE_TAB_W, radOnly.rightEdgeTab().x());
        // Radio is centered
        int center = radOnly.radioPane().x() + radOnly.radioPane().w() / 2;
        assertTrue(Math.abs(center - 320) <= 1, "Radio should be centered in RADIO_ONLY mode");
    }

    @Test
    void modeIdRoundTrip() {
        for (WorkspaceLayoutMode m : WorkspaceLayoutMode.values()) {
            assertEquals(m, WorkspaceLayoutMode.fromId(m.id()));
        }
        assertEquals(WorkspaceLayoutMode.SPLIT, WorkspaceLayoutMode.fromId("unknown"));
        assertEquals(WorkspaceLayoutMode.SPLIT, WorkspaceLayoutMode.fromId(null));
    }

    @Test
    void minimapSizingScalesProportionallyWithResolutionAndIndependentOfGuiScale() {
        TacticalUiConfig cfg = new TacticalUiConfig();
        // Same 1080p display at GUI scale 2 vs 3 -> same physical map pixels!
        var hd2 = cfg.computeMinimapMetrics(1920, 1080, 2, 960, 540);
        var hd3 = cfg.computeMinimapMetrics(1920, 1080, 3, 640, 360);
        assertEquals(hd2.physicalMapPx(), hd3.physicalMapPx());
        assertTrue(hd2.physicalMapPx() >= 240 && hd2.physicalMapPx() <= 280,
                "1080p physical map should be ~260px (~24% screen height), got " + hd2.physicalMapPx());
        assertTrue(hd3.guiW() < hd2.guiW(), "GUI coordinates shrink proportionally when MC GUI scale grows");

        // Larger Retina/4K display scales up proportionally (~24% of shorter dimension, not tiny fixed 216px)
        var retina = cfg.computeMinimapMetrics(2880, 1800, 4, 720, 450);
        assertTrue(retina.physicalMapPx() > hd2.physicalMapPx() + 100,
                "Retina 1800p physical map must scale proportionally larger than 1080p, got " + retina.physicalMapPx());

        // User scale adjustment scales proportionally & clamps cleanly
        cfg.adjustMinimapScale(0.5);
        assertEquals(1.5, cfg.minimapScale(), 1e-6);
        assertTrue(cfg.computeMinimapMetrics(1920, 1080, 3, 640, 360).physicalMapPx() > hd3.physicalMapPx());

        cfg.adjustMinimapScale(-10.0);
        assertEquals(TacticalUiConfig.MIN_SCALE, cfg.minimapScale(), 1e-6);
    }
}
