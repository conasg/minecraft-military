package com.conasg.acoustics.mc.client;

import com.conasg.acoustics.core.AcousticPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Clean on-screen telemetry HUD toggled via {@code /acoustics debug [on|off|rays|clear]}.
 *
 * <p>Displays live in-flight wavefront ETAs, queued upcoming directional slap-back echo countdowns,
 * arrived direct &amp; slap-back reflection voices with player-relative directions ({@code AHEAD /
 * LEFT / RIGHT / BEHIND} + compass), live playback progress, EFX low-pass cutoff Hz, occlusion,
 * cached terrain reflectors, reflection voice pool usage, and SPR coexistence status.
 */
public final class AcousticsDebugHud {

    private static final int BG_COLOR = 0xB810141A;
    private static final int BORDER_COLOR = 0xCC3B7EA1;
    private static final int HEADER_COLOR = 0xFF6CE5FF;
    private static final int SECTION_COLOR = 0xFFFFCC66;
    private static final int TEXT_MAIN = 0xFFE6EEF5;
    private static final int TEXT_DIM = 0xFF9EB0C2;
    private static final int TEXT_DIRECT = 0xFF7DF5A8;
    private static final int TEXT_ECHO = 0xFFFFB266;
    private static final int TEXT_QUEUED = 0xFFE6C87A;
    private static final int TEXT_WAVEFRONT = 0xFF8CD6FF;

    private static final String[] COMPASS_8 = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final String[] RELATIVE_8 = {
            "AHEAD", "AHEAD-R", "RIGHT", "BEHIND-R", "BEHIND", "BEHIND-L", "LEFT", "AHEAD-L"
    };

    private record Line(String text, int color) {}

    private AcousticsDebugHud() {}

    public static void render(GuiGraphicsExtractor graphics) {
        if (!AcousticPropagationManager.isDebugHudEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Font font = mc.font;
        Vec3 listener = mc.getSoundManager().getListenerTransform().position();
        // Convert Minecraft camera yaw (0=South/+Z, 90=West/-X, 180=North/-Z, 270=East/+X)
        // to compass bearing (0=North/-Z, 90=East/+X, 180=South/+Z, 270=West/-X)
        double lookBearingDeg = (mc.gameRenderer.mainCamera().yRot() + 180.0) % 360.0;
        if (lookBearingDeg < 0.0) {
            lookBearingDeg += 360.0;
        }
        long nowTick = AcousticPropagationManager.currentClientTick();

        List<Line> lines = new ArrayList<>();
        lines.add(new Line(
                String.format(Locale.ROOT, "ACOUSTICS DEBUG | SPR: %s | EFX: %s | Rays: %s",
                        OpenAlEfxManager.isSprLoaded() ? "YES" : "NO",
                        OpenAlEfxManager.statusLabel(),
                        AcousticPropagationManager.isDebugRaysEnabled() ? "ON" : "OFF"),
                HEADER_COLOR));

        lines.add(new Line(
                String.format(Locale.ROOT, "Reflectors: %d | Refl Voices: %d/%d (queued %d) | Enclosure: %.0f%%",
                        AcousticPropagationManager.reflectorMap().reflectorCount(),
                        AcousticPropagationManager.activeReflectionVoiceCount(),
                        AcousticPropagationManager.MAX_CONCURRENT_REFLECTION_VOICES,
                        AcousticPropagationManager.pendingReflectionCount(),
                        AcousticPropagationManager.cachedIndoorEnclosure() * 100.0f),
                TEXT_MAIN));

        // Active in-flight wavefronts
        List<AcousticPropagationManager.InFlightWavefront> inFlight =
                AcousticPropagationManager.inFlightWavefronts();
        lines.add(new Line(
                String.format(Locale.ROOT, "In-Flight Wavefronts (%d):", inFlight.size()),
                SECTION_COLOR));
        if (inFlight.isEmpty()) {
            lines.add(new Line("  (none — use /acoustics emit <pos> [energyMJ])", TEXT_DIM));
        } else {
            int shown = 0;
            for (AcousticPropagationManager.InFlightWavefront wf : inFlight) {
                if (shown >= 4) {
                    lines.add(new Line("  ... +" + (inFlight.size() - shown) + " more", TEXT_DIM));
                    break;
                }
                double brg = (Math.toDegrees(Math.atan2(wf.spec.x() - listener.x, -(wf.spec.z() - listener.z))) + 360.0) % 360.0;
                lines.add(new Line(
                        String.format(Locale.ROOT,
                                "  #%d %s | %.0fm | %.0f MJ | %s | ETA %.2fs | %.0f dB",
                                wf.eventId, formatDirection(brg, lookBearingDeg),
                                wf.currentDistBlocks, wf.spec.energyMJ(), wf.lod.name(),
                                wf.remainingEtaSeconds, wf.estimatedSplDb),
                        TEXT_WAVEFRONT));
                shown++;
            }
        }

        // Queued upcoming slap-back echoes counting down live
        List<AcousticPropagationManager.QueuedReflectionView> queued =
                AcousticPropagationManager.queuedReflections(listener);
        if (!queued.isEmpty()) {
            lines.add(new Line(
                    String.format(Locale.ROOT, "Queued Slap-Back Echoes (%d):", queued.size()),
                    SECTION_COLOR));
            int shown = 0;
            for (AcousticPropagationManager.QueuedReflectionView q : queued) {
                if (shown >= 4) {
                    lines.add(new Line("  ... +" + (queued.size() - shown) + " more", TEXT_DIM));
                    break;
                }
                lines.add(new Line(
                        String.format(Locale.ROOT,
                                "  #%d in %.2fs from %s (%.0fm away, gain %.0f%%)",
                                q.eventId(), q.remainingSeconds(),
                                formatDirection(q.bearingDeg(), lookBearingDeg),
                                q.reflectorDistBlocks(), q.gain() * 100.0),
                        TEXT_QUEUED));
                shown++;
            }
        }

        // Arrived direct & slap-back voices
        List<AcousticPropagationManager.VoiceTelemetry> voices =
                AcousticPropagationManager.recentVoices();
        lines.add(new Line(
                String.format(Locale.ROOT, "Arrived Voices & Slap-Back Echoes (%d):", voices.size()),
                SECTION_COLOR));
        if (voices.isEmpty()) {
            lines.add(new Line("  (no recent arrivals)", TEXT_DIM));
        } else {
            int shown = 0;
            for (AcousticPropagationManager.VoiceTelemetry v : voices) {
                if (shown >= 6) {
                    break;
                }
                double ageSec = Math.max(0.0, (nowTick - v.recordedTick()) / AcousticPhysics.TICKS_PER_SECOND);
                String playState = ageSec < v.durationSeconds()
                        ? String.format(Locale.ROOT, "PLAY %.1f/%.1fs", ageSec, v.durationSeconds())
                        : "done";
                String dir = formatDirection(v.bearingDeg(), lookBearingDeg);
                if (v.isReflection()) {
                    lines.add(new Line(
                            String.format(Locale.ROOT,
                                    "  #%d [ECHO +%dms %s] %.0fm | LP %.0f Hz | %.0f dB | %s",
                                    v.eventId(), v.bounceDelayMs(), dir,
                                    v.distanceBlocks(), v.cutoffHz(), v.receivedSplDb(), playState),
                            TEXT_ECHO));
                } else {
                    lines.add(new Line(
                            String.format(Locale.ROOT,
                                    "  #%d [DIRECT %s] %.0fm | LP %.0f Hz | occ %.0f%% | %.0f dB | %s",
                                    v.eventId(), dir,
                                    v.distanceBlocks(), v.cutoffHz(), v.occlusion() * 100.0f,
                                    v.receivedSplDb(), playState),
                            TEXT_DIRECT));
                }
                shown++;
            }
        }

        int maxWidth = 0;
        for (Line line : lines) {
            maxWidth = Math.max(maxWidth, font.width(line.text()));
        }

        int pad = 5;
        int lineHeight = 10;
        int x0 = 6;
        int y0 = 6;
        int x1 = x0 + maxWidth + pad * 2;
        int y1 = y0 + lines.size() * lineHeight + pad * 2 - 1;

        graphics.fill(x0, y0, x1, y1, BG_COLOR);
        // Subtle 1px top accent bar
        graphics.fill(x0, y0, x1, y0 + 1, BORDER_COLOR);

        int y = y0 + pad;
        for (Line line : lines) {
            graphics.text(font, line.text(), x0 + pad, y, line.color(), true);
            y += lineHeight;
        }
    }

    private static String formatDirection(double bearingDeg, double lookBearingDeg) {
        int compassIdx = ((int) Math.floor(((bearingDeg + 22.5) % 360.0) / 45.0)) & 7;
        double rel = (bearingDeg - lookBearingDeg + 360.0) % 360.0;
        int relIdx = ((int) Math.floor(((rel + 22.5) % 360.0) / 45.0)) & 7;
        return RELATIVE_8[relIdx] + " (" + COMPASS_8[compassIdx] + ")";
    }
}
