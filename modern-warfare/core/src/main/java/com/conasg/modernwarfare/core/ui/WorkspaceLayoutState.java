package com.conasg.modernwarfare.core.ui;

/**
 * Pure-Java layout &amp; focus controller for the dual-pane Tactical Workspace (Radio + EUD Tablet).
 *
 * <p>Tracks the player's remembered dual-pane preference ({@link WorkspaceLayoutMode#SPLIT},
 * {@link WorkspaceLayoutMode#TABLET_ONLY}, or {@link WorkspaceLayoutMode#RADIO_ONLY}), resolves
 * effective visibility when only one device is carried or opened directly from the hotbar, and
 * computes non-overlapping pane rectangles &amp; side-edge restore tabs for any GUI resolution.
 */
public final class WorkspaceLayoutState {

    public static final int RADIO_PREFERRED_W = 166;
    public static final int RADIO_PREFERRED_H = 266;
    public static final int EDGE_TAB_W = 18;
    public static final int EDGE_TAB_H = 74;
    public static final int PANE_GAP = 10;
    public static final int MARGIN_X = 16;
    public static final int MARGIN_Y = 14;

    public record Rect(int x, int y, int w, int h) {
        public boolean isEmpty() {
            return w <= 0 || h <= 0;
        }

        public boolean contains(double px, double py) {
            return !isEmpty() && px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    public record ComputedLayout(
            WorkspaceLayoutMode effectiveMode,
            boolean dualCapable,
            Rect radioPane,
            Rect tabletPane,
            Rect leftEdgeTab,
            Rect rightEdgeTab
    ) {
    }

    private WorkspaceLayoutMode preferredMode;

    public WorkspaceLayoutState(WorkspaceLayoutMode initialMode) {
        this.preferredMode = initialMode != null ? initialMode : WorkspaceLayoutMode.SPLIT;
    }

    public WorkspaceLayoutMode preferredMode() {
        return preferredMode;
    }

    public void setPreferredMode(WorkspaceLayoutMode mode) {
        if (mode != null) {
            this.preferredMode = mode;
        }
    }

    /** Minimises left / shifts dominance right->left: RADIO_ONLY -> SPLIT -> TABLET_ONLY. */
    public WorkspaceLayoutMode minimiseLeft(boolean dualCapable) {
        if (!dualCapable) {
            return preferredMode;
        }
        preferredMode = preferredMode.minimiseLeft();
        return preferredMode;
    }

    /** Minimises right / shifts dominance left->right: TABLET_ONLY -> SPLIT -> RADIO_ONLY. */
    public WorkspaceLayoutMode minimiseRight(boolean dualCapable) {
        if (!dualCapable) {
            return preferredMode;
        }
        preferredMode = preferredMode.minimiseRight();
        return preferredMode;
    }

    /**
     * Resolves the effective display mode given equipment availability and an optional
     * single-pane override (e.g. right-clicking a held Radio or Tablet directly in the hotbar).
     */
    public WorkspaceLayoutMode resolveEffectiveMode(boolean hasRadio, boolean hasTablet,
                                                    WorkspaceLayoutMode forcedSingle) {
        if (forcedSingle == WorkspaceLayoutMode.RADIO_ONLY) {
            return WorkspaceLayoutMode.RADIO_ONLY;
        }
        if (forcedSingle == WorkspaceLayoutMode.TABLET_ONLY) {
            return WorkspaceLayoutMode.TABLET_ONLY;
        }
        if (hasRadio && hasTablet) {
            return preferredMode;
        }
        if (hasTablet) {
            return WorkspaceLayoutMode.TABLET_ONLY;
        }
        if (hasRadio) {
            return WorkspaceLayoutMode.RADIO_ONLY;
        }
        return WorkspaceLayoutMode.TABLET_ONLY;
    }

    /** Computes non-overlapping screen rectangles for panes and off-screen edge switcher tabs. */
    public ComputedLayout computeLayout(int screenW, int screenH,
                                        boolean hasRadio, boolean hasTablet,
                                        WorkspaceLayoutMode forcedSingle) {
        boolean dual = forcedSingle == null && hasRadio && hasTablet;
        WorkspaceLayoutMode mode = resolveEffectiveMode(hasRadio, hasTablet, forcedSingle);
        Rect empty = new Rect(0, 0, 0, 0);

        int availH = Math.max(160, screenH - MARGIN_Y * 2);

        if (mode == WorkspaceLayoutMode.SPLIT) {
            int radioW = Math.min(RADIO_PREFERRED_W, Math.max(132, (int) Math.round(screenW * 0.30)));
            int radioH = Math.min(RADIO_PREFERRED_H, availH);
            int maxTotalW = Math.max(280, screenW - MARGIN_X * 2);
            int tabletW = Math.max(180, Math.min(520, maxTotalW - radioW - PANE_GAP));
            int tabletH = Math.min(340, availH);

            int totalW = radioW + PANE_GAP + tabletW;
            int startX = Math.max(MARGIN_X, (screenW - totalW) / 2);

            int radioY = (screenH - radioH) / 2;
            int tabletY = (screenH - tabletH) / 2;

            Rect radioRect = new Rect(startX, radioY, radioW, radioH);
            Rect tabletRect = new Rect(startX + radioW + PANE_GAP, tabletY, tabletW, tabletH);
            return new ComputedLayout(mode, dual, radioRect, tabletRect, empty, empty);
        }

        if (mode == WorkspaceLayoutMode.TABLET_ONLY) {
            int leftClear = dual ? (EDGE_TAB_W + 10) : MARGIN_X;
            int maxW = Math.max(200, screenW - leftClear - MARGIN_X);
            int tabletW = Math.min(580, maxW);
            int tabletH = Math.min(368, availH);
            int tx = leftClear + Math.max(0, (maxW - tabletW) / 2);
            int ty = (screenH - tabletH) / 2;
            Rect tabletRect = new Rect(tx, ty, tabletW, tabletH);
            Rect leftTab = dual
                    ? new Rect(0, (screenH - EDGE_TAB_H) / 2, EDGE_TAB_W, EDGE_TAB_H)
                    : empty;
            return new ComputedLayout(mode, dual, empty, tabletRect, leftTab, empty);
        }

        // RADIO_ONLY — centered cleanly!
        int radioW = Math.min(RADIO_PREFERRED_W, Math.max(136, screenW - MARGIN_X * 2));
        int radioH = Math.min(RADIO_PREFERRED_H, availH);
        int rx = (screenW - radioW) / 2;
        int ry = (screenH - radioH) / 2;
        Rect radioRect = new Rect(rx, ry, radioW, radioH);
        Rect rightTab = dual
                ? new Rect(screenW - EDGE_TAB_W, (screenH - EDGE_TAB_H) / 2, EDGE_TAB_W, EDGE_TAB_H)
                : empty;
        return new ComputedLayout(mode, dual, radioRect, empty, empty, rightTab);
    }
}
