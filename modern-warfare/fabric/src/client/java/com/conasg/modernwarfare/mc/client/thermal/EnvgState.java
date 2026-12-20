package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Client-side soldier controls for head-mounted ENVG-B (AN/PSQ-42) goggles:
 * <ul>
 *   <li><b>Mode Cycle ({@code [M]}):</b> cycles authentic ENVG-B viewing modes —
 *       {@link Mode#OUTLINE} (P45 white-phosphor I² + glowing orange thermal outlines),
 *       {@link Mode#WHITE_HOT} (white-hot thermal fusion),
 *       {@link Mode#BLACK_HOT} (inverted black-hot thermal fusion), and
 *       {@link Mode#NVG_ONLY} (pure Gen 3 white-phosphor I² with thermal off).</li>
 *   <li><b>Thermal Gain / Sensitivity Dial ({@code [} / {@code ]}):</b> adjusts thermal sensitivity
 *       and brightness from {@code 10%} to {@code 100%}.</li>
 * </ul>
 */
public final class EnvgState {

    public enum Mode {
        OUTLINE(0, "ENVG: OUTLINE", 1.55f),
        WHITE_HOT(1, "ENVG: WHITE-HOT", 1.40f),
        BLACK_HOT(2, "ENVG: BLACK-HOT", 1.25f),
        NVG_ONLY(3, "NVG ONLY (I²)", 1.05f);

        private final int shaderId;
        private final String toastLabel;
        private final float clickPitch;

        Mode(int shaderId, String toastLabel, float clickPitch) {
            this.shaderId = shaderId;
            this.toastLabel = toastLabel;
            this.clickPitch = clickPitch;
        }

        public int shaderId() {
            return shaderId;
        }

        public String toastLabel() {
            return toastLabel;
        }

        public Mode next() {
            Mode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    private static final float MIN_GAIN = 0.10f;
    private static final float MAX_GAIN = 1.00f;
    private static final float GAIN_STEP = 0.10f;
    private static final long TOAST_DURATION_MS = 1800L;

    private static Mode mode = Mode.OUTLINE;
    private static float thermalGain = 0.55f;
    private static String toastText = "";
    private static long toastUntilMs = 0L;

    private EnvgState() {
    }

    public static Mode mode() {
        return mode;
    }

    public static boolean isThermalOverlayEnabled() {
        return mode != Mode.NVG_ONLY;
    }

    public static float thermalGain() {
        return thermalGain;
    }

    public static void toggleThermalOverlay() {
        mode = mode.next();
        showToast(mode.toastLabel());
        playClick(mode.clickPitch);
    }

    public static void adjustGain(int steps) {
        float next = Mth.clamp(Math.round((thermalGain + steps * GAIN_STEP) * 100.0f) / 100.0f, MIN_GAIN, MAX_GAIN);
        if (Math.abs(next - thermalGain) < 0.001f) {
            showToast(String.format(Locale.ROOT, "THERMAL GAIN %d%%", Math.round(thermalGain * 100.0f)));
            playClick(0.95f);
            return;
        }
        thermalGain = next;
        if (mode == Mode.NVG_ONLY) {
            mode = Mode.OUTLINE;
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
