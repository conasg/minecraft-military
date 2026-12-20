package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Client-side soldier controls for head-mounted ENVG-B goggles:
 * <ul>
 *   <li><b>Thermal Fusion Overlay Toggle ({@code [M]}):</b> switches between ENVG-B fused thermal
 *       outline mode (white-phosphor I² + glowing orange thermal borders) and pure I² night vision.</li>
 *   <li><b>Thermal Gain / Sensitivity Dial ({@code [} / {@code ]}):</b> adjusts the thermal edge
 *       threshold from {@code 10%} (only intense heat like fire/engines) to {@code 100%} (high
 *       sensitivity picking up subtle warmth).</li>
 * </ul>
 */
public final class EnvgState {

    private static final float MIN_GAIN = 0.10f;
    private static final float MAX_GAIN = 1.00f;
    private static final float GAIN_STEP = 0.10f;
    private static final long TOAST_DURATION_MS = 1800L;

    private static boolean thermalOverlayEnabled = true;
    private static float thermalGain = 0.55f;
    private static String toastText = "";
    private static long toastUntilMs = 0L;

    private EnvgState() {
    }

    public static boolean isThermalOverlayEnabled() {
        return thermalOverlayEnabled;
    }

    public static float thermalGain() {
        return thermalGain;
    }

    public static void toggleThermalOverlay() {
        thermalOverlayEnabled = !thermalOverlayEnabled;
        showToast(thermalOverlayEnabled ? "THERMAL FUSION: ON" : "NVG ONLY (I²)");
        playClick(thermalOverlayEnabled ? 1.55f : 1.15f);
    }

    public static void adjustGain(int steps) {
        float next = Mth.clamp(Math.round((thermalGain + steps * GAIN_STEP) * 100.0f) / 100.0f, MIN_GAIN, MAX_GAIN);
        if (Math.abs(next - thermalGain) < 0.001f) {
            showToast(String.format(Locale.ROOT, "THERMAL GAIN %d%%", Math.round(thermalGain * 100.0f)));
            playClick(0.95f);
            return;
        }
        thermalGain = next;
        if (!thermalOverlayEnabled) {
            thermalOverlayEnabled = true;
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
