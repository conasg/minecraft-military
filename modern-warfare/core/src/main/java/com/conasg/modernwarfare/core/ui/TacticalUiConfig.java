package com.conasg.modernwarfare.core.ui;

/**
 * Pure-Java client UI configuration model for the Tactical Minimap and EUD Tablet.
 *
 * <p>Minimap sizing scales proportionally with the window's physical framebuffer dimensions
 * (matching Xaero's Minimap auto-scale behavior across 720p, 1080p, 1440p, and 4K/Retina displays)
 * while remaining independent of Minecraft's GUI Scale setting and locking every canvas pixel to
 * an exact integer physical pixel multiple to eliminate gridline shimmer.
 */
public final class TacticalUiConfig {

    public static final double MIN_SCALE = 0.50;
    public static final double MAX_SCALE = 2.00;
    public static final double SCALE_STEP = 0.10;
    private static final int[] ZOOM_PRESETS = {64, 96, 128, 192, 256};

    public static final int MINIMAP_BEZEL_PX = 5;
    public static final int MINIMAP_TOP_BAR_H = 11;
    public static final int MINIMAP_BOT_BAR_H = 11;

    public record MinimapMetrics(
            int canvasMapSize,
            int canvasTotalW,
            int canvasTotalH,
            int pixelScale,
            int guiW,
            int guiH,
            int physicalMapPx
    ) {
    }

    public enum MinimapCorner {
        TOP_RIGHT("top_right", "TOP RIGHT"),
        TOP_LEFT("top_left", "TOP LEFT"),
        BOTTOM_RIGHT("bottom_right", "BOT RIGHT"),
        BOTTOM_LEFT("bottom_left", "BOT LEFT");

        private final String id;
        private final String label;

        MinimapCorner(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public String id() { return id; }
        public String label() { return label; }

        public MinimapCorner next() {
            MinimapCorner[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static MinimapCorner fromId(String raw) {
            if (raw != null) {
                for (MinimapCorner c : values()) {
                    if (c.id.equalsIgnoreCase(raw.trim())) {
                        return c;
                    }
                }
            }
            return TOP_RIGHT;
        }
    }

    private boolean minimapVisible = true;
    private double minimapScale = 1.0;
    private int minimapZoomBlocks = 128;
    private MinimapCorner minimapCorner = MinimapCorner.TOP_RIGHT;
    private boolean minimapShowGrid = true;
    private boolean minimapShowCoords = true;
    private boolean minimapTurns = true;

    public boolean minimapVisible() { return minimapVisible; }
    public double minimapScale() { return minimapScale; }
    public int minimapZoomBlocks() { return minimapZoomBlocks; }
    public MinimapCorner minimapCorner() { return minimapCorner; }
    public boolean minimapShowGrid() { return minimapShowGrid; }
    public boolean minimapShowCoords() { return minimapShowCoords; }
    /** Whether the way ahead is at the top. Otherwise north is. */
    public boolean minimapTurns() { return minimapTurns; }

    public void setMinimapVisible(boolean v) { this.minimapVisible = v; }
    public void toggleMinimapVisible() { this.minimapVisible = !this.minimapVisible; }

    public void setMinimapScale(double s) {
        double clamped = Math.max(MIN_SCALE, Math.min(MAX_SCALE, s));
        this.minimapScale = Math.round(clamped * 100.0) / 100.0;
    }

    public void adjustMinimapScale(double delta) {
        setMinimapScale(minimapScale + delta);
    }

    public void setMinimapZoomBlocks(int blocks) {
        int best = ZOOM_PRESETS[0];
        int bestDist = Math.abs(blocks - best);
        for (int z : ZOOM_PRESETS) {
            int d = Math.abs(blocks - z);
            if (d < bestDist) {
                bestDist = d;
                best = z;
            }
        }
        this.minimapZoomBlocks = best;
    }

    public void stepMinimapZoom(int dir) {
        int idx = 2;
        for (int i = 0; i < ZOOM_PRESETS.length; i++) {
            if (ZOOM_PRESETS[i] == minimapZoomBlocks) {
                idx = i;
                break;
            }
        }
        int next = Math.max(0, Math.min(ZOOM_PRESETS.length - 1, idx + (dir > 0 ? 1 : -1)));
        minimapZoomBlocks = ZOOM_PRESETS[next];
    }

    public void setMinimapCorner(MinimapCorner corner) {
        this.minimapCorner = corner != null ? corner : MinimapCorner.TOP_RIGHT;
    }

    public void cycleMinimapCorner() {
        this.minimapCorner = minimapCorner.next();
    }

    public void setMinimapShowGrid(boolean v) { this.minimapShowGrid = v; }
    public void toggleMinimapShowGrid() { this.minimapShowGrid = !this.minimapShowGrid; }

    public void setMinimapShowCoords(boolean v) { this.minimapShowCoords = v; }
    public void toggleMinimapShowCoords() { this.minimapShowCoords = !this.minimapShowCoords; }

    public void setMinimapTurns(boolean v) { this.minimapTurns = v; }
    public void toggleMinimapTurns() { this.minimapTurns = !this.minimapTurns; }

    public void resetDefaults() {
        minimapVisible = true;
        minimapScale = 1.0;
        minimapZoomBlocks = 128;
        minimapCorner = MinimapCorner.TOP_RIGHT;
        minimapShowGrid = true;
        minimapShowCoords = true;
        minimapTurns = true;
    }

    /**
     * Computes framebuffer-proportional minimap canvas &amp; GUI metrics (Xaero-style auto-scale):
     * stays ~24% of the shorter screen dimension across 720p, 1080p, 1440p, and 4K/Retina displays
     * regardless of Minecraft's GUI scale, while snapping each canvas pixel to an integer
     * {@code pixelScale} multiple so 1px chunk gridlines never shimmer.
     */
    public MinimapMetrics computeMinimapMetrics(int framebufferW, int framebufferH,
                                                int mcGuiScale, int guiScreenW, int guiScreenH) {
        int minFb = Math.max(360, Math.min(framebufferW, framebufferH));
        int pixelScale = minFb >= 1500 ? (minFb / 500) : 2;
        int scaledMinDim = minFb / pixelScale;
        int autoMapLogical = Math.min(250, Math.max(76, (2 * scaledMinDim * 130) / 1080));

        int mapCanvas = (int) Math.round(autoMapLogical * minimapScale);
        // Clamp so minimap stays legible and never exceeds ~42% of screen height
        int maxLogical = Math.max(88, (int) ((minFb * 0.42) / pixelScale));
        mapCanvas = Math.max(72, Math.min(maxLogical, mapCanvas));
        // Keep even size so center crosshair & borders align cleanly
        mapCanvas = (mapCanvas / 2) * 2;

        int topBarH = MINIMAP_TOP_BAR_H + 1;
        int bottomBarH = minimapShowCoords ? (MINIMAP_BOT_BAR_H + 1) : 0;
        int totalW = mapCanvas + MINIMAP_BEZEL_PX * 2;
        int totalH = topBarH + mapCanvas + bottomBarH + MINIMAP_BEZEL_PX * 2;

        double safeMcScale = Math.max(1.0, mcGuiScale);
        int guiW = Math.max(54, Math.min(guiScreenW / 2, (int) Math.round((totalW * pixelScale) / safeMcScale)));
        int guiH = Math.max(60, Math.min((int) (guiScreenH * 0.55), (int) Math.round((totalH * pixelScale) / safeMcScale)));
        int physicalMapPx = mapCanvas * pixelScale;
        return new MinimapMetrics(mapCanvas, totalW, totalH, pixelScale, guiW, guiH, physicalMapPx);
    }
}
