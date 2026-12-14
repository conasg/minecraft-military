package com.conasg.acoustics.mc.client;

import com.conasg.acoustics.mc.Acoustics;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hardware-accelerated OpenAL Soft EFX manager with clean Sound Physics Remastered coexistence.
 *
 * <ul>
 *   <li>All OpenAL / EFX calls run exclusively on the active audio thread where
 *       {@code ALC10.alcGetCurrentContext() != 0} (inside {@code Library.init/cleanup} and
 *       {@code Channel} callbacks).</li>
 *   <li>Uses a 24-filter round-robin {@code AL_FILTER_LOWPASS} pool so concurrent direct and
 *       reflection voices each maintain independent cutoff frequencies without clobbering each
 *       other.</li>
 *   <li>Allocates a single lightweight indoor {@code AL_EFFECT_EAXREVERB} aux slot only when
 *       Sound Physics Remastered ({@code sound_physics_remastered}) is NOT installed.</li>
 *   <li>When SPR IS installed, allocates zero aux slots so SPR retains all 4 of its reverb slots
 *       for vanilla Minecraft audio, while Acoustics-managed sources cleanly bypass SPR's
 *       straight-line occlusion/re-positioning before {@code alSourcePlay} starts.</li>
 * </ul>
 */
public final class OpenAlEfxManager {

    private static final int DIRECT_FILTER_POOL_SIZE = 24;
    private static final int SPR_MAX_AUX_SENDS = 4;

    private static final boolean SPR_LOADED =
            FabricLoader.getInstance().isModLoaded("sound_physics_remastered");

    /** Immutable per-voice EFX filter & indoor reverb parameters. */
    public record EfxParams(
            float lowPassGain,
            float lowPassGainHf,
            float cutoffHz,
            float occlusion,
            float indoorEnclosure) {
    }

    private static volatile boolean efxSupported;
    private static volatile boolean efxInitialized;

    private static int[] directFilters = new int[0];
    private static final AtomicInteger NEXT_FILTER_IDX = new AtomicInteger(0);

    private static int indoorAuxSlot;
    private static int indoorReverbEffect;
    private static int indoorSendFilter;

    /** OpenAL source IDs currently managed by Acoustics (skipped by SPR before and during play). */
    private static final Set<Integer> MANAGED_PLAYING_SOURCES = ConcurrentHashMap.newKeySet();
    /** Procedural SoundBuffers currently bound to a live OpenAL Channel (never deleted while bound). */
    private static final Set<SoundBuffer> BOUND_BUFFERS =
            Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    /** Expired procedural SoundBuffers queued from the main thread to be deleted safely on the audio thread. */
    private static final ConcurrentLinkedQueue<SoundBuffer> PENDING_BUFFER_DISCARDS = new ConcurrentLinkedQueue<>();

    private OpenAlEfxManager() {}

    /** Marks an OpenAL source as managed by Acoustics before {@code Channel.play()} runs. */
    public static void markManagedPlayingSource(int alSource) {
        if (alSource != 0) {
            MANAGED_PLAYING_SOURCES.add(alSource);
        }
    }

    /** Clears an OpenAL source from the active Acoustics-managed set on stop/destroy. */
    public static void unmarkManagedPlayingSource(int alSource) {
        if (alSource != 0) {
            MANAGED_PLAYING_SOURCES.remove(alSource);
        }
    }

    /** True while {@code alSource} is playing an Acoustics-managed direct or echo voice. */
    public static boolean isManagedPlayingSource(int alSource) {
        return alSource != 0 && MANAGED_PLAYING_SOURCES.contains(alSource);
    }

    /** Records that a procedural {@link SoundBuffer} is currently attached to a live OpenAL source. */
    public static void markBufferBound(SoundBuffer buffer) {
        if (buffer != null) {
            BOUND_BUFFERS.add(buffer);
        }
    }

    /** Releases a procedural {@link SoundBuffer} once its OpenAL source has unbound/destroyed it. */
    public static void unmarkBufferBound(SoundBuffer buffer) {
        if (buffer != null) {
            BOUND_BUFFERS.remove(buffer);
        }
    }

    /** True if {@code buffer} is still bound to an active/paused OpenAL source and must not be deleted yet. */
    public static boolean isBufferBound(SoundBuffer buffer) {
        return buffer != null && BOUND_BUFFERS.contains(buffer);
    }

    /** Queues an expired procedural {@link SoundBuffer} for safe deletion on the OpenAL audio thread. */
    public static void enqueueBufferDiscard(SoundBuffer buffer) {
        if (buffer != null) {
            PENDING_BUFFER_DISCARDS.add(buffer);
        }
    }

    /** Drains queued expired {@link SoundBuffer}s strictly when an OpenAL context is current on the audio thread. */
    public static void drainPendingBufferDiscardsOnAudioThread() {
        if (PENDING_BUFFER_DISCARDS.isEmpty() || ALC10.alcGetCurrentContext() == 0L) {
            return;
        }
        int budget = PENDING_BUFFER_DISCARDS.size();
        for (int i = 0; i < budget; i++) {
            SoundBuffer buf = PENDING_BUFFER_DISCARDS.poll();
            if (buf == null) {
                break;
            }
            if (BOUND_BUFFERS.contains(buf)) {
                // Still bound to a paused/playing source — re-queue cleanly without hitting AL_INVALID_OPERATION
                PENDING_BUFFER_DISCARDS.add(buf);
                continue;
            }
            try {
                buf.discardAlBuffer();
            } catch (Throwable ignored) {
                // Safe cleanup if context is shutting down
            }
        }
        AL10.alGetError();
    }

    /** True if Sound Physics Remastered is installed alongside Acoustics. */
    public static boolean isSprLoaded() {
        return SPR_LOADED;
    }

    /** True if native hardware EFX direct filters are active (also active in SPR-COEXIST mode). */
    public static boolean isNativeEfxActive() {
        return efxInitialized && efxSupported;
    }

    /** Short status label for the debug telemetry HUD. */
    public static String statusLabel() {
        if (SPR_LOADED && efxInitialized && efxSupported) {
            return "SPR+EFX-HYBRID";
        }
        if (SPR_LOADED) {
            return "SPR-COEXIST";
        }
        if (efxInitialized && efxSupported) {
            return "NATIVE-EFX";
        }
        return "SOFTWARE-ONLY";
    }

    /**
     * Called from {@code LibraryEfxMixin} at {@code @At("TAIL")} of {@code Library.init(...)},
     * immediately after the OpenAL context becomes current on the audio thread.
     */
    public static synchronized void onLibraryInit() {
        cleanupInternal();

        long ctx = ALC10.alcGetCurrentContext();
        if (ctx == 0L) {
            return;
        }
        long device = ALC10.alcGetContextsDevice(ctx);
        if (device == 0L || !ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")) {
            efxSupported = false;
            Acoustics.LOGGER.warn("OpenAL ALC_EXT_EFX extension unavailable — falling back to waveform-only filtering");
            return;
        }

        // Clear any pre-existing AL error flag before creating EFX objects
        AL10.alGetError();

        try {
            int[] pool = new int[DIRECT_FILTER_POOL_SIZE];
            int created = 0;
            for (int i = 0; i < DIRECT_FILTER_POOL_SIZE; i++) {
                int filter = EXTEfx.alGenFilters();
                if (AL10.alGetError() != AL10.AL_NO_ERROR || filter == 0) {
                    break;
                }
                EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
                EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, 1.0f);
                EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, 1.0f);
                pool[created++] = filter;
            }
            if (created == 0) {
                efxSupported = false;
                return;
            }
            directFilters = new int[created];
            System.arraycopy(pool, 0, directFilters, 0, created);
            NEXT_FILTER_IDX.set(0);

            // Allocate our lightweight indoor EAX reverb aux slot ONLY when SPR is NOT installed.
            if (!SPR_LOADED) {
                initIndoorReverb();
            }

            efxSupported = true;
            efxInitialized = true;
            if (SPR_LOADED) {
                Acoustics.LOGGER.info(
                        "Sound Physics Remastered detected — Acoustics running in SPR+EFX hybrid mode "
                                + "({} diffraction-aware direct LP filters; SPR retains all 4 aux reverb slots)",
                        created);
            } else {
                Acoustics.LOGGER.info("OpenAL Soft EFX initialized ({} low-pass filters, indoor reverb={})",
                        created, indoorAuxSlot != 0);
            }
        } catch (Throwable t) {
            Acoustics.LOGGER.warn("Failed to initialize OpenAL EFX resources: {}", t.getMessage());
            cleanupInternal();
        }
    }

    private static void initIndoorReverb() {
        int slot = EXTEfx.alGenAuxiliaryEffectSlots();
        if (AL10.alGetError() != AL10.AL_NO_ERROR || slot == 0) {
            return;
        }
        int effect = EXTEfx.alGenEffects();
        if (AL10.alGetError() != AL10.AL_NO_ERROR || effect == 0) {
            EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
            return;
        }
        EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_EAXREVERB);
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
            if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                EXTEfx.alDeleteEffects(effect);
                EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
                return;
            }
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DENSITY, 0.75f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DIFFUSION, 0.85f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAIN, 0.28f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAINHF, 0.65f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_TIME, 1.35f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_HFRATIO, 0.60f);
        } else {
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DENSITY, 0.75f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DIFFUSION, 0.85f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_GAIN, 0.28f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_GAINHF, 0.65f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DECAY_TIME, 1.35f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DECAY_HFRATIO, 0.60f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_REFLECTIONS_GAIN, 0.22f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_LATE_REVERB_GAIN, 0.35f);
            EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_LATE_REVERB_DELAY, 0.025f);
        }

        int send = EXTEfx.alGenFilters();
        if (AL10.alGetError() != AL10.AL_NO_ERROR || send == 0) {
            EXTEfx.alDeleteEffects(effect);
            EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
            return;
        }
        EXTEfx.alFilteri(send, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        EXTEfx.alFilterf(send, EXTEfx.AL_LOWPASS_GAIN, 0.35f);
        EXTEfx.alFilterf(send, EXTEfx.AL_LOWPASS_GAINHF, 0.55f);

        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_AUXILIARY_SEND_AUTO, AL10.AL_TRUE);
        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            EXTEfx.alDeleteFilters(send);
            EXTEfx.alDeleteEffects(effect);
            EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
            return;
        }

        indoorAuxSlot = slot;
        indoorReverbEffect = effect;
        indoorSendFilter = send;
    }

    /**
     * Called from {@code LibraryEfxMixin} at {@code @At("HEAD")} of {@code Library.cleanup()},
     * strictly BEFORE {@code alcDestroyContext(context)}.
     */
    public static synchronized void onLibraryCleanup() {
        cleanupInternal();
    }

    private static void cleanupInternal() {
        long ctx = ALC10.alcGetCurrentContext();
        BOUND_BUFFERS.clear();
        if (ctx != 0L) {
            drainPendingBufferDiscardsOnAudioThread();
            try {
                if (indoorAuxSlot != 0 && EXTEfx.alIsAuxiliaryEffectSlot(indoorAuxSlot)) {
                    EXTEfx.alDeleteAuxiliaryEffectSlots(indoorAuxSlot);
                }
                if (indoorReverbEffect != 0 && EXTEfx.alIsEffect(indoorReverbEffect)) {
                    EXTEfx.alDeleteEffects(indoorReverbEffect);
                }
                if (indoorSendFilter != 0 && EXTEfx.alIsFilter(indoorSendFilter)) {
                    EXTEfx.alDeleteFilters(indoorSendFilter);
                }
                for (int f : directFilters) {
                    if (f != 0 && EXTEfx.alIsFilter(f)) {
                        EXTEfx.alDeleteFilters(f);
                    }
                }
                AL10.alGetError();
            } catch (Throwable ignored) {
                // Context may already be tearing down on shutdown
            }
        }
        MANAGED_PLAYING_SOURCES.clear();
        PENDING_BUFFER_DISCARDS.clear();
        directFilters = new int[0];
        indoorAuxSlot = 0;
        indoorReverbEffect = 0;
        indoorSendFilter = 0;
        efxInitialized = false;
    }

    /**
     * Applies hardware EFX direct low-pass (and optional standalone indoor reverb) ONCE strictly
     * BEFORE {@code AL10.alSourcePlay(alSource)} begins, clearing any stale SPR aux sends or air
     * absorption factor on recycled OpenAL sources. Must run on the audio thread.
     */
    public static boolean applyToSourceBeforePlayOnAudioThread(int alSource, EfxParams params) {
        drainPendingBufferDiscardsOnAudioThread();
        if (!efxInitialized || !efxSupported || params == null || alSource == 0) {
            return false;
        }
        if (ALC10.alcGetCurrentContext() == 0L || !AL10.alIsSource(alSource)) {
            return false;
        }
        int[] pool = directFilters;
        if (pool.length == 0) {
            return false;
        }

        int filter = pool[Math.floorMod(NEXT_FILTER_IDX.getAndIncrement(), pool.length)];
        if (filter == 0 || !EXTEfx.alIsFilter(filter)) {
            return false;
        }

        float gain = clamp(params.lowPassGain(), 0.24f, 1.0f);
        float gainHf = clamp(params.lowPassGainHf(), 0.02f, 1.0f);

        EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, gain);
        EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, gainHf);
        AL10.alSourcei(alSource, EXTEfx.AL_DIRECT_FILTER, filter);
        // Disable OpenAL's extra built-in air absorption since Acoustics computes exact Stokes-Kirchhoff absorption
        AL10.alSourcef(alSource, EXTEfx.AL_AIR_ABSORPTION_FACTOR, 0.0f);

        if (SPR_LOADED) {
            // Clear any stale SPR aux reverb sends left on a recycled OpenAL source
            for (int sendIdx = 0; sendIdx < SPR_MAX_AUX_SENDS; sendIdx++) {
                AL11.alSource3i(alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER,
                        EXTEfx.AL_EFFECTSLOT_NULL, sendIdx, EXTEfx.AL_FILTER_NULL);
            }
        } else if (indoorAuxSlot != 0) {
            if (indoorSendFilter != 0 && params.indoorEnclosure() > 0.15f
                    && EXTEfx.alIsAuxiliaryEffectSlot(indoorAuxSlot)) {
                float sendGain = clamp(params.indoorEnclosure() * 0.52f, 0.0f, 0.55f);
                float sendHf = clamp(gainHf * 0.75f, 0.05f, 0.85f);
                EXTEfx.alFilterf(indoorSendFilter, EXTEfx.AL_LOWPASS_GAIN, sendGain);
                EXTEfx.alFilterf(indoorSendFilter, EXTEfx.AL_LOWPASS_GAINHF, sendHf);
                AL11.alSource3i(alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER, indoorAuxSlot, 0, indoorSendFilter);
            } else {
                AL11.alSource3i(alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER,
                        EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
            }
        }

        // Consume any transient AL error cleanly so Minecraft's OpenAlUtil doesn't complain
        AL10.alGetError();
        return true;
    }

    /**
     * Resets EFX direct &amp; (when standalone) aux sends on a previously Acoustics-filtered OpenAL
     * source before it returns to Minecraft's channel pool so vanilla sounds never inherit stale filters.
     */
    public static void clearSourceOnAudioThread(int alSource) {
        if (!efxInitialized || alSource == 0) {
            return;
        }
        if (ALC10.alcGetCurrentContext() == 0L || !AL10.alIsSource(alSource)) {
            return;
        }
        AL10.alSourcei(alSource, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
        if (!SPR_LOADED && indoorAuxSlot != 0) {
            AL11.alSource3i(alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER,
                    EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
        }
        AL10.alGetError();
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
