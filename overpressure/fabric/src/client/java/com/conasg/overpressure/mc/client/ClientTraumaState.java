package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.mc.network.BlastTraumaPayload;
import net.minecraft.util.Mth;

/**
 * Tracks all client-side sensory trauma channels driving RenderPearl post-effects, camera shake,
 * OpenAL world-audio muffling, and continuous tinnitus ear-ringing.
 */
public final class ClientTraumaState {

    private static float skyFlash = 0.0f;
    private static float doubleFlashPhase = -1.0f; // >= 0 while playing nuclear double-flash curve
    private static float doubleFlashPeak = 0.0f;
    private static float empFlashClock = -1.0f;    // >= 0 while playing sustained atmospheric EMP glow
    private static float empFlashPeak = 0.0f;
    private static float empFlashTint = 0.0f;

    private static float retinalWhiteout = 0.0f;
    private static int blindHoldTicks = 0;
    private static int blindTotalTicks = 1;

    private static float concussionBlur = 0.0f;
    private static int concussionTicks = 0;

    private static float deafness = 0.0f;
    private static float tinnitus = 0.0f;
    private static int deafnessTicks = 0;
    private static int deafnessTotalTicks = 1;

    private static float shockwaveRippleStrength = 0.0f;
    private static float shockwaveRippleProgress = 1.0f;

    private static float cameraShake = 0.0f;
    private static float shakeClock = 0.0f;

    private static float groundRumble = 0.0f;
    private static int groundRumbleTicks = 0;
    private static int groundRumbleTotalTicks = 1;

    private ClientTraumaState() {}

    public static void clear() {
        skyFlash = 0.0f;
        doubleFlashPhase = -1.0f;
        doubleFlashPeak = 0.0f;
        empFlashClock = -1.0f;
        empFlashPeak = 0.0f;
        empFlashTint = 0.0f;
        retinalWhiteout = 0.0f;
        blindHoldTicks = 0;
        concussionBlur = 0.0f;
        concussionTicks = 0;
        deafness = 0.0f;
        tinnitus = 0.0f;
        deafnessTicks = 0;
        shockwaveRippleStrength = 0.0f;
        shockwaveRippleProgress = 1.0f;
        cameraShake = 0.0f;
        groundRumble = 0.0f;
        groundRumbleTicks = 0;
    }

    /** Applies a server-authored prompt flash or delayed shockwave trauma packet. */
    public static void applyTraumaPacket(BlastTraumaPayload p) {
        if (p.stage() == BlastTraumaPayload.STAGE_PROMPT_FLASH) {
            if (p.doubleFlash()) {
                doubleFlashPhase = 0.0f;
                doubleFlashPeak = Math.max(doubleFlashPeak, p.flashIntensity());
            } else {
                skyFlash = Math.max(skyFlash, p.flashIntensity());
            }
            if (p.flashBlindnessTicks() > 0) {
                blindHoldTicks = Math.max(blindHoldTicks, p.flashBlindnessTicks());
                blindTotalTicks = Math.max(blindTotalTicks, blindHoldTicks);
                retinalWhiteout = 1.0f;
            }
        } else {
            // Stage 2: Shockwave hit — keep blur & camera shake bounded so overlapping blasts never stack unpleasantly
            if (p.concussionTicks() > 0) {
                concussionTicks = Math.min(100, Math.max(concussionTicks, p.concussionTicks()));
                concussionBlur = Math.min(0.55f, Math.max(concussionBlur, p.blurIntensity() * 0.72f));
            }
            // Note: tinnitus ringing and harsh deafness audio-chopping are intentionally disabled so explosion
            // audio and rolling terrain echoes always play cleanly without artificial ringing or volume cutoffs.
            if (p.cameraShake() > 0.02f) {
                cameraShake = Math.min(0.82f, Math.max(cameraShake, p.cameraShake() * 0.85f));
                shockwaveRippleStrength = Math.max(shockwaveRippleStrength, Math.min(0.85f, p.cameraShake() * 0.80f));
                shockwaveRippleProgress = 0.0f;
            }
        }
    }

    /** Local ambient sky flash / distant arrival rumble triggered by ClientBlastInstance. */
    public static void addAmbientFlash(float intensity, boolean nuclearDoubleFlash) {
        empFlashTint = 0.0f;
        if (nuclearDoubleFlash) {
            doubleFlashPhase = 0.0f;
            doubleFlashPeak = Math.max(doubleFlashPeak, intensity);
        } else {
            skyFlash = Math.max(skyFlash, intensity);
        }
    }

    /** Long, bright, atmospheric upper-atmosphere EMP sky flash (~3.5s hold + ~5s smooth fade). */
    public static void addEmpSkyFlash(float intensity) {
        empFlashClock = 0.0f;
        empFlashPeak = Math.max(empFlashPeak, Mth.clamp(intensity, 0.0f, 0.78f));
        empFlashTint = 1.0f;
        skyFlash = Math.max(skyFlash, empFlashPeak);
    }

    public static void addDistantShockwaveHit(float shakeStrength) {
        cameraShake = Math.max(cameraShake, shakeStrength);
        if (shakeStrength > 0.15f) {
            shockwaveRippleStrength = Math.max(shockwaveRippleStrength, shakeStrength * 0.7f);
            shockwaveRippleProgress = 0.0f;
        }
    }

    /** Long, low shaking felt through the ground while sheltering. */
    public static void addGroundRumble(float strength, float seconds) {
        if (strength < groundRumbleLevel(0.0f)) {
            return;
        }
        groundRumble = Mth.clamp(strength, 0.0f, 1.0f);
        groundRumbleTotalTicks = Math.max(1, Math.round(seconds * 20.0f));
        groundRumbleTicks = groundRumbleTotalTicks;
    }

    /** Advances all sensory decay curves once per client tick (20 Hz). */
    public static void tick() {
        shakeClock += 1.0f;

        // Nuclear double-flash curve (sharp initial spike -> 0.15s dip -> broader blinding thermal pulse)
        if (doubleFlashPhase >= 0.0f) {
            doubleFlashPhase += 0.05f; // seconds
            float t = doubleFlashPhase;
            float pulse1 = (float) Math.exp(-Math.pow((t - 0.05f) / 0.06f, 2.0));
            float pulse2 = (float) Math.exp(-Math.pow((t - 0.42f) / 0.38f, 2.0)) * 0.95f;
            skyFlash = Math.max(skyFlash, doubleFlashPeak * Math.max(pulse1, pulse2));
            if (t > 1.8f) {
                doubleFlashPhase = -1.0f;
                doubleFlashPeak = 0.0f;
            }
        }
        // Sustained bright atmospheric EMP glow (holds bright for 3.2s, then gently decays across ~5.5s)
        if (empFlashClock >= 0.0f) {
            empFlashClock += 0.05f;
            float env = empFlashClock <= 3.2f
                    ? (0.90f + 0.10f * Mth.sin(empFlashClock * 6.5f))
                    : (float) Math.exp(-(empFlashClock - 3.2f) * 0.55f);
            skyFlash = Math.max(skyFlash, empFlashPeak * env);
            if (empFlashClock > 9.0f) {
                empFlashClock = -1.0f;
                empFlashPeak = 0.0f;
            }
        }
        skyFlash = Math.max(0.0f, skyFlash * 0.84f - 0.008f);
        if (skyFlash <= 0.002f && empFlashClock < 0.0f) {
            empFlashTint = 0.0f;
        }

        // Retinal whiteout: brief full-dazzle peak (~25% of hold) then rapid photobleach recovery so
        // bright incandescent plasma burns through the afterimage as vision returns.
        if (blindHoldTicks > 0) {
            blindHoldTicks--;
            float frac = (float) blindHoldTicks / Math.max(1, blindTotalTicks);
            retinalWhiteout = Mth.clamp((float) Math.pow(frac, 1.35), 0.0f, 1.0f);
        } else {
            retinalWhiteout = Math.max(0.0f, retinalWhiteout * 0.86f - 0.012f);
        }

        // Concussion blur decay
        if (concussionTicks > 0) {
            concussionTicks--;
            concussionBlur = Math.max(0.0f, concussionBlur * 0.978f);
        } else {
            concussionBlur = Math.max(0.0f, concussionBlur * 0.88f - 0.008f);
        }

        // Deafness & tinnitus recovery
        if (deafnessTicks > 0) {
            deafnessTicks--;
            float frac = (float) deafnessTicks / Math.max(1, deafnessTotalTicks);
            deafness = Mth.clamp(deafness * 0.96f + frac * 0.035f, 0.0f, 0.92f);
            tinnitus = Mth.clamp(tinnitus * 0.985f, 0.0f, 1.0f);
            if (deafnessTicks < 25) {
                float fade = deafnessTicks / 25.0f;
                deafness *= fade;
                tinnitus *= fade;
            }
        } else {
            deafness = Math.max(0.0f, deafness * 0.85f - 0.01f);
            tinnitus = Math.max(0.0f, tinnitus * 0.85f - 0.01f);
        }

        // Shockwave refraction ring sweeps rapidly across screen (~0.45 s)
        if (shockwaveRippleProgress < 1.0f) {
            shockwaveRippleProgress = Math.min(1.0f, shockwaveRippleProgress + 0.11f);
            if (shockwaveRippleProgress >= 1.0f) {
                shockwaveRippleStrength = 0.0f;
            }
        }

        if (groundRumbleTicks > 0) {
            groundRumbleTicks--;
        }

        // Camera shake decay
        cameraShake = Math.max(0.0f, cameraShake * 0.87f - 0.006f);
    }

    public static boolean hasActivePostEffect() {
        return skyFlash > 0.005f
                || retinalWhiteout > 0.005f
                || concussionBlur > 0.005f
                || (shockwaveRippleStrength > 0.01f && shockwaveRippleProgress < 1.0f);
    }

    public static float skyFlash() {
        return skyFlash;
    }

    /** Flash dazzling a viewer or sensor at this position: full outdoors, fading to nothing in cover. */
    public static float dazzleAt(double x, double y, double z) {
        float open = BlastExposureGrid.lightAt(x, y, z);
        return Math.min(1.0f, skyFlash * open * open * 1.15f + retinalWhiteout * 1.55f);
    }

    /** Cool electric blue-white tint factor [0..1] while a high-altitude EMP flash is active. */
    public static float empFlashTint() {
        return empFlashTint;
    }

    public static float retinalWhiteout() {
        return retinalWhiteout;
    }

    public static float concussionBlur() {
        return concussionBlur;
    }

    public static float shockwaveRippleStrength() {
        return shockwaveRippleStrength;
    }

    public static float shockwaveRippleProgress() {
        return shockwaveRippleProgress;
    }

    /** World audio ducking factor [0 = normal hearing, ~0.88 = heavily muffled]. */
    public static float deafnessFactor() {
        return deafness;
    }

    /** Current tinnitus ear-ringing gain [0..1]. */
    public static float tinnitusLevel() {
        return tinnitus;
    }

    public static float cameraShake() {
        return cameraShake;
    }

    public static boolean isShaking() {
        return cameraShake > 0.004f || groundRumbleTicks > 0;
    }

    /** Swells over the first quarter second, then rolls away. */
    private static float groundRumbleLevel(float partialTick) {
        if (groundRumbleTicks <= 0) {
            return 0.0f;
        }
        float elapsed = groundRumbleTotalTicks - groundRumbleTicks + partialTick;
        float remaining = Mth.clamp(1.0f - elapsed / groundRumbleTotalTicks, 0.0f, 1.0f);
        return groundRumble * Math.min(1.0f, elapsed / 5.0f) * (float) Math.pow(remaining, 1.4);
    }

    public static float shakeYawOffset(float partialTick) {
        float t = shakeClock + partialTick;
        float jolt = cameraShake * cameraShake * 7.5f;
        float rumble = groundRumbleLevel(partialTick) * 0.45f;
        return (Mth.sin(t * 2.7f) * 0.6f + Mth.sin(t * 6.3f) * 0.4f) * jolt
                + (Mth.sin(t * 1.3f) * 0.6f + Mth.sin(t * 2.1f + 0.8f) * 0.4f) * rumble;
    }

    public static float shakePitchOffset(float partialTick) {
        float t = shakeClock + partialTick;
        float jolt = cameraShake * cameraShake * 5.8f;
        float rumble = groundRumbleLevel(partialTick) * 0.65f;
        return (Mth.cos(t * 3.1f) * 0.55f + Mth.sin(t * 7.1f) * 0.45f) * jolt
                + (Mth.sin(t * 1.7f + 0.4f) * 0.6f + Mth.sin(t * 2.6f) * 0.4f) * rumble;
    }
}
