package com.conasg.modernwarfare.core.vision;

import java.util.Objects;

/**
 * What a night-vision or thermal device shows its user: which {@link Sensor} looks at the world, and
 * which {@link Display} the picture is viewed on. The two are independent, so a new device is a new
 * pairing (a thermal weapon sight is {@code THERMAL_WHITE_HOT} on an {@code EYEPIECE}) and needs no
 * rendering code of its own.
 *
 * @param sensor      what the device detects and how it draws it
 * @param display     what the picture is viewed on
 * @param thermalGain sensitivity of the thermal overlay on fused sensors, {@code [0.1, 1]}
 * @param linkSignal  quality of the video link, {@code [0, 1]}; only {@link Display#ANALOG_LINK} degrades
 * @param spotMeter   whether the device reads out the temperature at the centre of the picture
 */
public record VisionProfile(Sensor sensor, Display display, float thermalGain, float linkSignal,
                            boolean spotMeter) {

    public static final float MIN_GAIN = 0.10f;
    public static final float MAX_GAIN = 1.00f;
    public static final float DEFAULT_GAIN = 0.55f;

    /** Shader ids match the {@code SENSOR_*} constants in {@code thermal.fsh}. */
    public enum Sensor {
        /** Image intensifier with thermal fused in and warm targets outlined in orange. */
        FUSED_OUTLINE(0, true, true),
        /** Image intensifier with thermal fused in as white-hot. */
        FUSED(1, true, true),
        /** Image intensifier alone: amplifies light, blind to heat. */
        INTENSIFIER(2, true, false),
        /** Thermal camera, hot is white. */
        THERMAL_WHITE_HOT(3, false, true),
        /** Thermal camera, hot is black. */
        THERMAL_BLACK_HOT(4, false, true);

        private final int shaderId;
        private final boolean amplifiesLight;
        private final boolean seesHeat;

        Sensor(int shaderId, boolean amplifiesLight, boolean seesHeat) {
            this.shaderId = shaderId;
            this.amplifiesLight = amplifiesLight;
            this.seesHeat = seesHeat;
        }

        public int shaderId() {
            return shaderId;
        }

        /** Whether dark places must be lit up for this sensor (the game's own night-vision lightmap). */
        public boolean amplifiesLight() {
            return amplifiesLight;
        }

        public boolean seesHeat() {
            return seesHeat;
        }
    }

    /** Shader ids match the {@code DISPLAY_*} constants in {@code thermal.fsh}. */
    public enum Display {
        /** Held to the eye: phosphor-tube resolution, soft glass, and a dark round edge in first person. */
        EYEPIECE(0),
        /** A clean, wired picture filling the view. */
        SCREEN(1),
        /** A 240-line analogue radio feed that breaks up as the signal fades. */
        ANALOG_LINK(2);

        private final int shaderId;

        Display(int shaderId) {
            this.shaderId = shaderId;
        }

        public int shaderId() {
            return shaderId;
        }
    }

    public VisionProfile {
        Objects.requireNonNull(sensor, "sensor");
        Objects.requireNonNull(display, "display");
        thermalGain = clamp(thermalGain, MIN_GAIN, MAX_GAIN);
        linkSignal = clamp(linkSignal, 0.0f, 1.0f);
    }

    /** A device with default gain, a perfect link, and no spot meter. */
    public static VisionProfile of(Sensor sensor, Display display) {
        return new VisionProfile(sensor, display, DEFAULT_GAIN, 1.0f, false);
    }

    public VisionProfile withThermalGain(float gain) {
        return new VisionProfile(sensor, display, gain, linkSignal, spotMeter);
    }

    public VisionProfile withLinkSignal(float signal) {
        return new VisionProfile(sensor, display, thermalGain, signal, spotMeter);
    }

    public VisionProfile withSpotMeter() {
        return new VisionProfile(sensor, display, thermalGain, linkSignal, true);
    }

    /** NaN counts as the lowest value, so a bad reading never reaches the shader. */
    private static float clamp(float v, float lo, float hi) {
        return v >= lo ? Math.min(v, hi) : lo;
    }
}
