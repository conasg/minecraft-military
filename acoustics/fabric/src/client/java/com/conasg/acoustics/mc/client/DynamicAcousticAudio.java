package com.conasg.acoustics.mc.client;

import com.conasg.acoustics.core.AcousticEventSpec;
import com.conasg.acoustics.core.AcousticPhysics;
import com.conasg.acoustics.core.ExplosionAudioSynthesizer;
import com.conasg.acoustics.core.ReflectionTap;
import com.conasg.acoustics.mc.Acoustics;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.util.valueproviders.ConstantFloat;
import org.jetbrains.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Bridges {@link ExplosionAudioSynthesizer}'s pure-Java mono 44.1 kHz PCM waveforms (and optional
 * custom {@link net.minecraft.sounds.SoundEvent}s) into Minecraft's {@link net.minecraft.client.sounds.SoundEngine}
 * with bounded OpenAL buffer lifecycle management and opt-in EFX tagging.
 */
public final class DynamicAcousticAudio {

    private static final AudioFormat MONO_16_44K =
            new AudioFormat(ExplosionAudioSynthesizer.SAMPLE_RATE, 16, 1, true, false);

    private static final int MAX_CACHED_BUFFERS = 96;
    private static final long BUFFER_EXPIRE_MARGIN_TICKS = 100L; // 5 seconds after playback finishes (pauses with game!)
    private static final AtomicInteger NEXT_SEQ = new AtomicInteger(1);

    private record CachedBuffer(SoundBuffer buffer, long expireAtTick) {}

    private static final Map<Identifier, CachedBuffer> BUFFERS = new LinkedHashMap<>();

    private DynamicAcousticAudio() {}

    /**
     * Plays a direct acoustic arrival (procedural explosion PCM or custom sound event) positioned
     * at the event's true world origin {@code (spec.x, spec.y, spec.z)}.
     *
     * @return approximate playback duration in seconds ({@code 0} if not played)
     */
    public static double playDirect(
            AcousticEventSpec spec,
            Supplier<short[]> waveform,
            double distBlocks,
            double receivedSplDb,
            OpenAlEfxManager.EfxParams efxParams) {

        Minecraft mc = Minecraft.getInstance();
        SoundManager soundManager = mc.getSoundManager();
        if (soundManager == null) {
            return 0.0;
        }

        float gain = AcousticPhysics.receivedSplToGain(receivedSplDb);
        if (gain <= 0.005f) {
            return 0.0;
        }

        // Set attenuationDistance generously above the event's distance so OpenAL preserves true
        // 3D HRTF/stereo spatialization at 1,000+ blocks while our physical SPL gain controls level.
        double maxRange = Math.max(AcousticPhysics.maxAudibleRangeBlocks(spec), distBlocks * 2.5);
        int attenDist = Math.max(96, (int) Math.ceil(maxRange * 1.6));

        if (!spec.usesProceduralSynthesis()) {
            Identifier customId = Identifier.tryParse(spec.soundEventId());
            if (customId != null) {
                WeighedSoundEvents resolved = soundManager.getSoundEvent(customId);
                if (resolved != null) {
                    Sound picked = resolved.getSound(SoundInstance.createUnseededRandom());
                    if (!java.util.Objects.equals(picked, SoundManager.EMPTY_SOUND)) {
                        Sound wideSound = new Sound(
                                picked.getLocation(),
                                ConstantFloat.of(1.0f),
                                ConstantFloat.of(1.0f),
                                1,
                                picked.getType(),
                                picked.shouldStream(),
                                picked.shouldPreload(),
                                attenDist);
                        ManagedAcousticSoundInstance instance = new ManagedAcousticSoundInstance(
                                customId, wideSound, SoundSource.BLOCKS, gain, 1.0f,
                                spec.x(), spec.y(), spec.z(), efxParams);
                        soundManager.play(instance);
                        return 2.5;
                    }
                }
            }
        }

        short[] pcm = waveform.get();
        double durSec = (double) pcm.length / ExplosionAudioSynthesizer.SAMPLE_RATE;

        playProceduralBuffer(
                soundManager,
                pcm,
                "dynamic_direct/",
                SoundSource.BLOCKS,
                gain,
                attenDist,
                spec.x(), spec.y(), spec.z(),
                efxParams);
        return durSec;
    }

    /**
     * Plays a caller-supplied mono 44.1 kHz 16-bit PCM waveform (e.g. specialized Overpressure
     * Napalm, Magnesium Thermite, underground seismic thump, or high-altitude EMP bursts) through
     * Acoustics' managed OpenAL buffer pool and hardware EFX pipeline.
     */
    public static double playCustomDirect(
            double x, double y, double z,
            short[] pcm,
            double distBlocks,
            double receivedSplDb,
            double maxAudibleRange,
            OpenAlEfxManager.EfxParams efxParams,
            SoundSource soundSource) {

        Minecraft mc = Minecraft.getInstance();
        SoundManager soundManager = mc.getSoundManager();
        if (soundManager == null || pcm == null || pcm.length == 0) {
            return 0.0;
        }
        float gain = AcousticPhysics.receivedSplToGain(receivedSplDb);
        if (gain <= 0.005f) {
            return 0.0;
        }
        double durSec = (double) pcm.length / ExplosionAudioSynthesizer.SAMPLE_RATE;
        double range = Math.max(maxAudibleRange, distBlocks * 2.5);
        int attenDist = Math.max(96, (int) Math.ceil(range * 1.6));

        playProceduralBuffer(
                soundManager,
                pcm,
                "dynamic_direct/",
                soundSource != null ? soundSource : SoundSource.BLOCKS,
                gain,
                attenDist,
                x, y, z,
                efxParams);
        return durSec;
    }

    /**
     * Plays a softened, darkened directional slap-back echo positioned at the terrain reflector's
     * real world coordinates {@code (tap.reflectionX, tap.reflectionY, tap.reflectionZ)}.
     *
     * @return approximate playback duration in seconds ({@code 0} if not played)
     */
    public static double playReflection(
            AcousticEventSpec spec,
            short[] pcm,
            ReflectionTap tap,
            double directReceivedSplDb,
            double listenerToReflectorDist,
            OpenAlEfxManager.EfxParams efxParams) {

        Minecraft mc = Minecraft.getInstance();
        SoundManager soundManager = mc.getSoundManager();
        if (soundManager == null) {
            return 0.0;
        }

        float directGain = AcousticPhysics.receivedSplToGain(directReceivedSplDb);
        float reflGain = (float) Math.max(0.0, Math.min(0.48, directGain * tap.gain() * 1.05));
        if (reflGain <= 0.012f) {
            return 0.0;
        }

        double durSec = (double) pcm.length / ExplosionAudioSynthesizer.SAMPLE_RATE;

        int attenDist = Math.max(256, (int) Math.ceil(listenerToReflectorDist * 6.0));

        playProceduralBuffer(
                soundManager,
                pcm,
                "dynamic_reflection/",
                SoundSource.BLOCKS,
                reflGain,
                attenDist,
                tap.reflectionX(), tap.reflectionY(), tap.reflectionZ(),
                efxParams);
        return durSec;
    }

    /** Works out the sound of an explosion on another thread, as that takes longer than a frame may. */
    static CompletableFuture<short[]> prepareDirect(AcousticEventSpec spec, double distBlocks) {
        return CompletableFuture.supplyAsync(() -> synthesize(spec, distBlocks), Util.backgroundExecutor());
    }

    static short[] synthesize(AcousticEventSpec spec, double distBlocks) {
        return spec.isKineticSlam()
                ? ExplosionAudioSynthesizer.synthesizeKineticSlam(spec.energyMJ(), distBlocks, spec.seed())
                : ExplosionAudioSynthesizer.synthesizeDirect(spec.energyMJ(), distBlocks, spec.seed());
    }

    static CompletableFuture<short[]> prepareReflection(AcousticEventSpec spec, ReflectionTap tap) {
        long reflSeed = spec.seed() ^ Double.doubleToLongBits(tap.bearingDeg()) ^ 0x517C_C1B7_2722_0A95L;
        return CompletableFuture.supplyAsync(() -> ExplosionAudioSynthesizer.synthesizeReflection(
                spec.energyMJ(), tap.totalPathBlocks(), tap.lowPassCutoffHz(), reflSeed), Util.backgroundExecutor());
    }

    private static void playProceduralBuffer(
            SoundManager soundManager,
            short[] pcm,
            String pathPrefix,
            SoundSource source,
            float volume,
            int attenDist,
            double x, double y, double z,
            OpenAlEfxManager.EfxParams efxParams) {

        ByteBuffer direct = ByteBuffer.allocateDirect(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (short s : pcm) {
            direct.putShort(s);
        }
        direct.flip();
        SoundBuffer buffer = new SoundBuffer(direct, MONO_16_44K);

        int seq = NEXT_SEQ.getAndIncrement();
        Identifier soundLocation = Acoustics.id(pathPrefix + seq);
        Sound sound = new Sound(
                soundLocation,
                ConstantFloat.of(1.0f),
                ConstantFloat.of(1.0f),
                1,
                Sound.Type.FILE,
                false,
                false,
                attenDist);
        Identifier bufferPath = sound.getPath();

        long nowTick = AcousticPropagationManager.currentClientTick();
        long durTicks = (long) Math.ceil(((double) pcm.length / ExplosionAudioSynthesizer.SAMPLE_RATE) * AcousticPhysics.TICKS_PER_SECOND);
        long expireAtTick = nowTick + durTicks + BUFFER_EXPIRE_MARGIN_TICKS;

        synchronized (BUFFERS) {
            BUFFERS.put(bufferPath, new CachedBuffer(buffer, expireAtTick));
            sweepExpiredLocked(nowTick);
            // Only force-evict oldest unbound entries above the high-water mark, deferring AL delete to audio thread
            if (BUFFERS.size() > MAX_CACHED_BUFFERS) {
                Iterator<Map.Entry<Identifier, CachedBuffer>> it = BUFFERS.entrySet().iterator();
                while (it.hasNext() && BUFFERS.size() > MAX_CACHED_BUFFERS) {
                    Map.Entry<Identifier, CachedBuffer> oldest = it.next();
                    if (!OpenAlEfxManager.isBufferBound(oldest.getValue().buffer())) {
                        it.remove();
                        OpenAlEfxManager.enqueueBufferDiscard(oldest.getValue().buffer());
                    }
                }
            }
        }

        ManagedAcousticSoundInstance instance = new ManagedAcousticSoundInstance(
                soundLocation, sound, source, volume, 1.0f, x, y, z, efxParams);
        soundManager.play(instance);
    }

    /** Moves finished procedural buffers to the audio-thread OpenAL discard queue (pause-safe; never deletes mid-playback). */
    public static void sweepExpiredBuffers() {
        long nowTick = AcousticPropagationManager.currentClientTick();
        synchronized (BUFFERS) {
            sweepExpiredLocked(nowTick);
        }
    }

    private static void sweepExpiredLocked(long nowTick) {
        Iterator<Map.Entry<Identifier, CachedBuffer>> it = BUFFERS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Identifier, CachedBuffer> e = it.next();
            if (nowTick >= e.getValue().expireAtTick()
                    && !OpenAlEfxManager.isBufferBound(e.getValue().buffer())) {
                it.remove();
                OpenAlEfxManager.enqueueBufferDiscard(e.getValue().buffer());
            }
        }
    }

    /** Called by {@code SoundBufferLibraryMixin} to supply Acoustics' synthesized OpenAL buffers. */
    @Nullable
    public static SoundBuffer lookup(Identifier path) {
        if (!Acoustics.MOD_ID.equals(path.getNamespace())) {
            return null;
        }
        String p = path.getPath();
        if (!p.startsWith("sounds/dynamic_direct/") && !p.startsWith("sounds/dynamic_reflection/")) {
            return null;
        }
        synchronized (BUFFERS) {
            CachedBuffer entry = BUFFERS.get(path);
            return entry != null ? entry.buffer() : null;
        }
    }

    /** Queues all cached OpenAL SoundBuffers for safe audio-thread cleanup on disconnect or reload. */
    public static void clear() {
        synchronized (BUFFERS) {
            for (CachedBuffer entry : BUFFERS.values()) {
                OpenAlEfxManager.enqueueBufferDiscard(entry.buffer());
            }
            BUFFERS.clear();
        }
    }

    private static final class ManagedAcousticSoundInstance implements AcousticManagedSound {

        private final Identifier id;
        private final Sound sound;
        private final WeighedSoundEvents weighted;
        private final SoundSource source;
        private final float volume;
        private final float pitch;
        private final double x, y, z;
        private final OpenAlEfxManager.EfxParams efxParams;

        ManagedAcousticSoundInstance(
                Identifier id, Sound sound, SoundSource source,
                float volume, float pitch,
                double x, double y, double z,
                OpenAlEfxManager.EfxParams efxParams) {
            this.id = id;
            this.sound = sound;
            this.weighted = new WeighedSoundEvents(id, null);
            this.weighted.addSound(sound);
            this.source = source;
            this.volume = volume;
            this.pitch = pitch;
            this.x = x;
            this.y = y;
            this.z = z;
            this.efxParams = efxParams;
        }

        @Override
        public OpenAlEfxManager.EfxParams acousticsEfxParams() {
            return efxParams;
        }

        @Override
        public Identifier getIdentifier() {
            return id;
        }

        @Override
        public WeighedSoundEvents getOrResolve(SoundManager soundManager) {
            return weighted;
        }

        @Override
        public Sound getSound() {
            return sound;
        }

        @Override
        public WeighedSoundEvents getSoundEvent() {
            return weighted;
        }

        @Override
        public SoundSource getSource() {
            return source;
        }

        @Override
        public boolean isLooping() {
            return false;
        }

        @Override
        public boolean isRelative() {
            return false;
        }

        @Override
        public int getDelay() {
            return 0;
        }

        @Override
        public float getVolume() {
            return volume;
        }

        @Override
        public float getPitch() {
            return pitch;
        }

        @Override
        public double getX() {
            return x;
        }

        @Override
        public double getY() {
            return y;
        }

        @Override
        public double getZ() {
            return z;
        }

        @Override
        public Attenuation getAttenuation() {
            return Attenuation.LINEAR;
        }
    }
}
