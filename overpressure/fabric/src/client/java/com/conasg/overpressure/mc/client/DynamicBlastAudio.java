package com.conasg.overpressure.mc.client;

import java.util.function.Supplier;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;
import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import com.conasg.acoustics.core.AcousticEventSpec;
import com.conasg.acoustics.mc.client.AcousticPropagationManager;
import com.conasg.overpressure.core.audio.BlastAudioSynthesizer;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.mc.network.FuelMistPayload;
import net.minecraft.sounds.SoundSource;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thin client-side bridge from Overpressure into the standalone {@code :acoustics} module.
 *
 * <ul>
 *   <li>Standard explosive detonations (HE, frag bomblet, thermobaric, breached bunker busters,
 *       tactical nuclear blasts) are emitted server-side via {@code AcousticsServer.emitExplosion}
 *       for 1,000–3,500+ block multiplayer reach, OpenAL Soft EFX, SPR-hybrid reverb, and
 *       directional terrain slap-back echoes.</li>
 *   <li>Specialized Overpressure acoustic profiles (Napalm whoomph, Magnesium Thermite crackle,
 *       contained underground seismic thump, high-altitude EMP crack) synthesize their profile PCM
 *       via {@link BlastAudioSynthesizer} and route directly into
 *       {@link AcousticPropagationManager#playCustomImpulse} so all blast audio shares one unified
 *       hardware OpenAL EFX + directional reflection + telemetry pipeline.</li>
 *   <li>Arrival listeners (used e.g. by Modern Warfare's retarded-time missile engine loops for
 *       zero-gap engine-to-boom handoff) forward cleanly to {@link AcousticPropagationManager}.</li>
 * </ul>
 */
public final class DynamicBlastAudio {

    /** Listener notified on the exact client tick a blast's shockwave sound reaches the listener. */
    @FunctionalInterface
    public interface ArrivalListener {
        void onBlastSoundArrived(double originX, double originY, double originZ);
    }

    private static final Map<ArrivalListener, AcousticPropagationManager.ArrivalListener> BRIDGED_LISTENERS =
            new ConcurrentHashMap<>();

    private DynamicBlastAudio() {}

    public static void addArrivalListener(ArrivalListener listener) {
        if (listener == null) {
            return;
        }
        AcousticPropagationManager.ArrivalListener bridge = listener::onBlastSoundArrived;
        BRIDGED_LISTENERS.put(listener, bridge);
        AcousticPropagationManager.addArrivalListener(bridge);
    }

    public static void removeArrivalListener(ArrivalListener listener) {
        if (listener == null) {
            return;
        }
        AcousticPropagationManager.ArrivalListener bridge = BRIDGED_LISTENERS.remove(listener);
        if (bridge != null) {
            AcousticPropagationManager.removeArrivalListener(bridge);
        }
    }

    /**
     * Synthesizes a specialized Overpressure profile waveform (Napalm, Magnesium Thermite, contained
     * underground seismic thump, or high-altitude EMP) and routes it through {@code :acoustics}.
     */
    public static void playSpecialized(
            BlastSpec spec,
            double distBlocks,
            boolean containedUnderground,
            boolean highAltEmp) {

        double audibleRange = BlastAudioSynthesizer.audibleRangeBlocks(spec, highAltEmp);
        if (distBlocks > audibleRange) {
            return;
        }

        AcousticEventSpec acousticSpec = AcousticEventSpec.explosion(
                spec.origin().x(),
                spec.origin().y(),
                spec.origin().z(),
                Math.max(1.0, spec.energyMJ()),
                spec.seed());
        boolean allowReflections = !containedUnderground && !highAltEmp;
        SoundSource source = highAltEmp ? SoundSource.WEATHER : SoundSource.BLOCKS;
        whenMade(() -> BlastAudioSynthesizer.synthesizeMono16(spec, distBlocks, containedUnderground, highAltEmp, 0.20),
                pcm -> AcousticPropagationManager.playCustomImpulse(acousticSpec, pcm, allowReflections, source));
    }

    /** Share of a thermobaric warhead's energy heard as its casing bursts and the mist rushes out. */
    private static final double FUEL_RELEASE_ENERGY = 0.05;

    /** Plays a thermobaric warhead bursting open and hissing out its fuel. Call when the sound arrives. */
    static void playFuelRelease(FuelMistPayload mist, double distBlocks) {
        // Lifted off the ground so grass and the crater lip do not count as walls in the way
        AcousticEventSpec acousticSpec = AcousticEventSpec.explosion(
                mist.x(), mist.y() + 2.0, mist.z(),
                Math.max(1.0, mist.energyMJ() * FUEL_RELEASE_ENERGY), mist.seed());
        whenMade(() -> BlastAudioSynthesizer.synthesizeFuelRelease(distBlocks, mist.seed()),
                pcm -> AcousticPropagationManager.playCustomImpulse(acousticSpec, pcm, true, SoundSource.BLOCKS));
    }

    /** Plays the deep rumble a sheltering listener hears through the rock, scaled by felt strength. */
    public static void playGroundRumble(BlastSpec spec, double distBlocks, double strength) {
        AcousticEventSpec acousticSpec = AcousticEventSpec.explosion(
                spec.origin().x(), spec.origin().y(), spec.origin().z(),
                Math.max(1.0, spec.energyMJ()), spec.seed());
        whenMade(() -> {
            short[] pcm = BlastAudioSynthesizer.synthesizeMono16(spec, distBlocks, true, false, 0.0);
            for (int i = 0; i < pcm.length; i++) {
                pcm[i] = (short) Math.round(pcm[i] * strength);
            }
            return pcm;
        }, pcm -> AcousticPropagationManager.playGroundBorne(acousticSpec, pcm, SoundSource.BLOCKS));
    }

    /** Working out a few seconds of sound takes longer than a frame may, so another thread does it. */
    private static void whenMade(Supplier<short[]> make, Consumer<short[]> play) {
        CompletableFuture.supplyAsync(make, Util.backgroundExecutor()).thenAcceptAsync(play, Minecraft.getInstance())
                .exceptionally(e -> {
                    Overpressure.LOGGER.warn("Could not make the sound of an explosion", e);
                    return null;
                });
    }

    /** Clears bridged arrival listeners on world disconnect (Acoustics clears its own buffers). */
    public static void clear() {
        for (AcousticPropagationManager.ArrivalListener bridge : BRIDGED_LISTENERS.values()) {
            AcousticPropagationManager.removeArrivalListener(bridge);
        }
        BRIDGED_LISTENERS.clear();
    }
}
