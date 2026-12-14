package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.mc.network.RadiationDebugPayload;
import com.conasg.overpressure.mc.network.RadiationStatePayload;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import com.conasg.overpressure.mc.radiation.OverpressureSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.Random;

/**
 * Tracks live client-side radiation exposure for:
 * <ul>
 *   <li>Ionizing screen particle speckles in {@code blast.fsh} (proportional to exposure rate).</li>
 *   <li>Synchronized crisp Geiger-click ticks audible during exposure or when holding a Geiger Counter.</li>
 *   <li>Optional green wireframe block outlines toggled via {@code /blast radiation debug}.</li>
 * </ul>
 */
public final class ClientRadiationState {

    private static final Random RNG = new Random();

    private static float exposedUSvH = 0.0f;
    private static float geigerUSvH = 0.0f;
    private static float smoothedSpeckles = 0.0f;

    private static boolean hasHotspot = false;
    private static int hotX = 0;
    private static int hotY = 0;
    private static int hotZ = 0;
    private static long lastClickTimeMs = 0L;

    private static boolean debugEnabled = false;
    private static long[] debugBlocks = new long[0];

    private ClientRadiationState() {}

    public static void clear() {
        exposedUSvH = 0.0f;
        geigerUSvH = 0.0f;
        smoothedSpeckles = 0.0f;
        hasHotspot = false;
        hotX = hotY = hotZ = 0;
        lastClickTimeMs = 0L;
        debugEnabled = false;
        debugBlocks = new long[0];
    }

    public static void updateState(RadiationStatePayload p) {
        exposedUSvH = Math.max(0.0f, p.exposedUSvPerHour());
        geigerUSvH = Math.max(0.0f, p.geigerUSvPerHour());
        hasHotspot = p.hasHotspot();
        hotX = p.hotX();
        hotY = p.hotY();
        hotZ = p.hotZ();
    }

    public static void updateDebug(RadiationDebugPayload p) {
        debugEnabled = p.enabled();
        debugBlocks = p.enabled() ? p.blockPositions() : new long[0];
    }

    /** Normalized [0..1] ionizing film-speckle intensity for {@code blast.fsh}. */
    public static float speckleIntensity() {
        return smoothedSpeckles;
    }

    public static float exposedUSvH() {
        return exposedUSvH;
    }

    public static float geigerUSvH() {
        return geigerUSvH;
    }

    public static boolean hasHotspot() {
        return hasHotspot;
    }

    public static int hotX() {
        return hotX;
    }

    public static int hotY() {
        return hotY;
    }

    public static int hotZ() {
        return hotZ;
    }

    /** True for ~75 ms right after a Geiger tube pulse fires (drives the live pulse pip on the LCD). */
    public static boolean isClickPulseActive() {
        return (System.currentTimeMillis() - lastClickTimeMs) < 75L;
    }

    public static boolean hasActiveEffect() {
        return smoothedSpeckles > 0.008f;
    }

    public static boolean debugEnabled() {
        return debugEnabled && debugBlocks.length > 0;
    }

    public static long[] debugBlocks() {
        return debugBlocks;
    }

    /** Advances smooth speckle envelope and plays authentic randomized Geiger clicks synced to exposure! */
    public static void tick(ClientLevel level) {
        // Screen speckles appear when biologically exposed (>= 40 µSv/h) — zero speckles in clean air or behind walls!
        float target = 0.0f;
        if (exposedUSvH >= 40.0f) {
            double logScale = (Math.log10(exposedUSvH) - 1.55) / 3.85; // 40 µSv/h -> ~0.01, 100 mSv/h -> ~0.90
            target = (float) Math.max(0.04, Math.min(1.0, logScale));
        }
        smoothedSpeckles += (target - smoothedSpeckles) * 0.25f;
        if (smoothedSpeckles < 0.004f) {
            smoothedSpeckles = 0.0f;
        }

        // Play synchronized crisp Geiger clicks proportional to active screen speckles (or Geiger Counter readout!)
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        boolean holdingGeiger = mc.player.getMainHandItem().is(OverpressureItems.GEIGER_COUNTER)
                || mc.player.getOffhandItem().is(OverpressureItems.GEIGER_COUNTER);
        float clickDrive = smoothedSpeckles;
        if (holdingGeiger && geigerUSvH >= 5.0f) {
            float geigDrive = (float) Math.max(0.04, Math.min(1.0, (Math.log10(geigerUSvH) - 0.6) / 4.2));
            clickDrive = Math.max(clickDrive, geigDrive);
        }
        if (clickDrive <= 0.01f) {
            return;
        }

        // Authentic Geiger-Müller tube audio:
        //   - Low/moderate dose: crisp individual GM clicks + occasional micro-doublets with natural Poisson gaps
        //   - High/extreme dose: seamlessly blends in staggered sub-50ms multi-pulse crackle bursts (no 20Hz metronome!)
        float prob = Math.min(0.96f, 0.05f + clickDrive * 0.90f);
        if (RNG.nextFloat() < prob) {
            lastClickTimeMs = System.currentTimeMillis();
            boolean useCrackle = clickDrive > 0.42f && RNG.nextFloat() < (clickDrive - 0.34f) * 1.45f;
            SoundEvent evt = useCrackle ? OverpressureSounds.GEIGER_CRACKLE : OverpressureSounds.GEIGER_CLICK;
            float pitch = 0.93f + RNG.nextFloat() * 0.16f;
            float vol = Math.min(0.75f, 0.28f + clickDrive * 0.42f) * (0.85f + RNG.nextFloat() * 0.25f);
            level.playLocalSound(
                    mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(),
                    evt, SoundSource.PLAYERS,
                    vol, pitch, false);
        }
    }
}
