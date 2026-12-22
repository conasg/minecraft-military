package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.core.vision.VisionProfile;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.vision.ClientVision;
import com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Client-side soldier controls for head-mounted ENVG-B (AN/PSQ-42) goggles:
 * <ul>
 *   <li><b>Mode Cycle ({@code [M]}):</b> cycles the three ENVG-B modes —
 *       {@link Mode#ENVG_OUTLINE} (P45 white-phosphor I² + fused thermal + glowing orange outlines),
 *       {@link Mode#ENVG} (P45 white-phosphor I² + white-hot thermal fusion, no outlines), and
 *       {@link Mode#NVG} (pure Gen 3 white-phosphor I² night vision, thermal off).</li>
 *   <li><b>Thermal Gain / Sensitivity Dial ({@code [} / {@code ]}):</b> adjusts thermal sensitivity
 *       and brightness from {@code 10%} to {@code 100%}.</li>
 * </ul>
 */
public final class EnvgState {

    public enum Mode {
        ENVG_OUTLINE(VisionProfile.Sensor.FUSED_OUTLINE, "ENVG + OUTLINE", 1.55f),
        ENVG(VisionProfile.Sensor.FUSED, "ENVG (THERMAL)", 1.35f),
        NVG(VisionProfile.Sensor.INTENSIFIER, "NVG (I² ONLY)", 1.05f);

        private final VisionProfile.Sensor sensor;
        private final String toastLabel;
        private final float clickPitch;

        Mode(VisionProfile.Sensor sensor, String toastLabel, float clickPitch) {
            this.sensor = sensor;
            this.toastLabel = toastLabel;
            this.clickPitch = clickPitch;
        }

        public VisionProfile.Sensor sensor() {
            return sensor;
        }

        public String toastLabel() {
            return toastLabel;
        }

        public Mode next() {
            Mode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    private static final float GAIN_STEP = 0.10f;
    private static final long TOAST_DURATION_MS = 1800L;

    private static Mode mode = Mode.ENVG_OUTLINE;
    private static float thermalGain = VisionProfile.DEFAULT_GAIN;
    private static String toastText = "";
    private static long toastUntilMs = 0L;

    private EnvgState() {
    }

    /** True while the player looks through their own flipped-down goggles, not a drone or other camera. */
    public static boolean isActive(Minecraft mc) {
        return ClientVision.throughOwnEyes(mc) && ThermalHelmetItem.isThermalGogglesActive(mc.player);
    }

    /** The goggles as a {@link ClientVision.Source}. */
    @Nullable
    public static VisionProfile vision(Minecraft mc) {
        return isActive(mc)
                ? VisionProfile.of(mode.sensor(), VisionProfile.Display.EYEPIECE).withThermalGain(thermalGain)
                : null;
    }

    public static Mode mode() {
        return mode;
    }

    public static void toggleThermalOverlay() {
        mode = mode.next();
        showToast(mode.toastLabel());
        playClick(mode.clickPitch);
    }

    public static void adjustGain(int steps) {
        float next = Mth.clamp(Math.round((thermalGain + steps * GAIN_STEP) * 100.0f) / 100.0f, VisionProfile.MIN_GAIN, VisionProfile.MAX_GAIN);
        if (Math.abs(next - thermalGain) < 0.001f) {
            showToast(String.format(Locale.ROOT, "THERMAL GAIN %d%%", Math.round(thermalGain * 100.0f)));
            playClick(0.95f);
            return;
        }
        thermalGain = next;
        if (mode == Mode.NVG) {
            mode = Mode.ENVG_OUTLINE;
        }
        showToast(String.format(Locale.ROOT, "THERMAL GAIN %d%%", Math.round(thermalGain * 100.0f)));
        playClick(1.10f + thermalGain * 0.55f);
    }

    public static String activeToast() {
        if (System.currentTimeMillis() > toastUntilMs) {
            return "";
        }
        return toastText;
    }

    private static void showToast(String text) {
        toastText = text;
        toastUntilMs = System.currentTimeMillis() + TOAST_DURATION_MS;
    }

    private static void playClick(float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.25f, pitch);
        }
    }
}
