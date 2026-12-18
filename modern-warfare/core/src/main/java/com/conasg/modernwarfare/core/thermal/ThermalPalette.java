package com.conasg.modernwarfare.core.thermal;

/**
 * Physically calibrated thermal imaging colormaps and temperature-to-signal encoding.
 *
 * <p>Real military goggles and digital FLIR pods display colorized palettes (classic FLIR Ironbow:
 * black &rarr; deep indigo &rarr; violet/magenta &rarr; crimson/orange &rarr; gold &rarr; white-hot),
 * whereas analog FPV video downlinks transmit monochrome composite video (White-Hot grayscale).
 */
public final class ThermalPalette {

    public enum Mode {
        /** Color FLIR Ironbow palette for head-mounted thermal goggles / digital color links. */
        IRONBOW_COLOR(0),
        /** Monochrome analog White-Hot grayscale for FPV drone video downlinks. */
        MONO_WHITE_HOT(1),
        /** Inverse monochrome Black-Hot (for testing / optional polarity). */
        MONO_BLACK_HOT(2);

        private final int shaderId;

        Mode(int shaderId) {
            this.shaderId = shaderId;
        }

        public int shaderId() {
            return shaderId;
        }

        public boolean isMonochrome() {
            return this != IRONBOW_COLOR;
        }
    }

    /**
     * Non-linear voxel temperature encoding bounds ({@code [0..1]} packed into an 8-bit texture channel).
     * Uses a square-root-like split curve so {@code -20 °C .. +100 °C} gets fine 0.6 °C resolution for
     * terrain, water, humans, animals, and engines, while {@code +100 °C .. +1200 °C} still preserves
     * fire, lava, magma, and furnace differentiation without hard clipping.
     */
    public static final float VOXEL_MIN_C = -20.0f;
    public static final float VOXEL_KNEE_C = 100.0f;
    public static final float VOXEL_MAX_C = 1200.0f;
    public static final float VOXEL_KNEE_NORM = 0.65f;

    private ThermalPalette() {
    }

    /** Encodes temperature in Celsius into {@code [0, 1]} for 8-bit 3D voxel thermal texture storage. */
    public static float encodeVoxelTemp(float celsius) {
        if (celsius <= VOXEL_MIN_C) {
            return 0.0f;
        }
        if (celsius <= VOXEL_KNEE_C) {
            return VOXEL_KNEE_NORM * ((celsius - VOXEL_MIN_C) / (VOXEL_KNEE_C - VOXEL_MIN_C));
        }
        float hi = Math.min(1.0f, (celsius - VOXEL_KNEE_C) / (VOXEL_MAX_C - VOXEL_KNEE_C));
        // sqrt compression keeps 100..500 C (furnaces, magma, torches) distinct from 900..1200 C (lava)
        return VOXEL_KNEE_NORM + (1.0f - VOXEL_KNEE_NORM) * (float) Math.sqrt(hi);
    }

    /** Inverse of {@link #encodeVoxelTemp(float)} (exact match to GLSL decoder in {@code thermal.fsh}). */
    public static float decodeVoxelTemp(float norm) {
        float t = clamp01(norm);
        if (t <= VOXEL_KNEE_NORM) {
            return VOXEL_MIN_C + (t / VOXEL_KNEE_NORM) * (VOXEL_KNEE_C - VOXEL_MIN_C);
        }
        float u = (t - VOXEL_KNEE_NORM) / (1.0f - VOXEL_KNEE_NORM);
        return VOXEL_KNEE_C + u * u * (VOXEL_MAX_C - VOXEL_KNEE_C);
    }

    /**
     * Maps a temperature in Celsius onto the sensor's active AGC display range {@code [0, 1]} with
     * soft shoulder compression above {@code maxTempC} so superheated emitters saturate into bloom
     * instead of wrapping or losing monotonic ordering.
     */
    public static float normalizeDisplay(float celsius, float minTempC, float maxTempC) {
        float span = Math.max(4.0f, maxTempC - minTempC);
        float raw = (celsius - minTempC) / span;
        if (raw <= 0.0f) {
            return 0.0f;
        }
        if (raw <= 0.85f) {
            return raw;
        }
        // Smooth asymptotic shoulder from 0.85 -> 1.0 for blazing emitters (fire, lava, blasts)
        float excess = raw - 0.85f;
        return 0.85f + 0.15f * (1.0f - (float) Math.exp(-excess * 3.5));
    }

    /**
     * Evaluates the reference FLIR Ironbow palette at {@code t in [0, 1]} and writes RGB in {@code [0, 1]}.
     * Matches the GLSL implementation in {@code thermal.fsh}.
     */
    public static float[] sampleIronbow(float t) {
        float u = clamp01(t);
        // 7 calibrated FLIR Ironbow control stops:
        // 0.00: near-black navy  (0.01, 0.01, 0.05)
        // 0.18: deep indigo      (0.09, 0.04, 0.36)
        // 0.36: violet-magenta   (0.45, 0.06, 0.56)
        // 0.54: crimson-red      (0.79, 0.14, 0.25)
        // 0.72: hot orange       (0.96, 0.48, 0.05)
        // 0.88: bright yellow    (1.00, 0.88, 0.26)
        // 1.00: blazing white    (1.00, 1.00, 0.98)
        float[] stops = {0.00f, 0.18f, 0.36f, 0.54f, 0.72f, 0.88f, 1.00f};
        float[][] cols = {
                {0.01f, 0.01f, 0.05f},
                {0.09f, 0.04f, 0.36f},
                {0.45f, 0.06f, 0.56f},
                {0.79f, 0.14f, 0.25f},
                {0.96f, 0.48f, 0.05f},
                {1.00f, 0.88f, 0.26f},
                {1.00f, 1.00f, 0.98f}
        };
        for (int i = 0; i < stops.length - 1; i++) {
            if (u <= stops[i + 1]) {
                float f = (u - stops[i]) / (stops[i + 1] - stops[i]);
                return new float[] {
                        lerp(cols[i][0], cols[i + 1][0], f),
                        lerp(cols[i][1], cols[i + 1][1], f),
                        lerp(cols[i][2], cols[i + 1][2], f)
                };
            }
        }
        return new float[] {1.00f, 1.00f, 0.98f};
    }

    /** Perceived Rec.709 luminance of an RGB triple (used to verify monotonic Ironbow brightness). */
    public static float luminance(float[] rgb) {
        return 0.2126f * rgb[0] + 0.7152f * rgb[1] + 0.0722f * rgb[2];
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
