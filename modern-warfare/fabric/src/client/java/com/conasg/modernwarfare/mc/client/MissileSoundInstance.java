package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.GravityBombEntity;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.mc.client.DynamicBlastAudio;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Entity-attached missile flight audio with:
 * <ul>
 *   <li><b>Retarded-time speed-of-sound propagation</b> ({@code 343 blocks/s}) using a 64-tick
 *       acoustic history ring buffer: audio arrives from where the missile was when it emitted the
 *       wave, and after impact the final moments of engine roar / dive shriek keep arriving until
 *       the exact tick the explosion shockwave hits the listener (zero silent gap).</li>
 *   <li><b>Doppler pitch shift</b>, smooth close/distant jet crossfade + horizon fade-out, Shahed
 *       terminal dive overspeed shriek, and ballistic plunge layer.</li>
 * </ul>
 */
public class MissileSoundInstance extends AbstractTickableSoundInstance {

    private static final double FULL_VOLUME_SPEED = 10.0;

    /** Acoustic propagation speed in blocks/tick (343 blocks/s / 20 ticks/s = 17.15 blocks/tick). */
    private static final double SOUND_BLOCKS_PER_TICK = BlastPhysics.SPEED_OF_SOUND_M_S / 20.0;

    /** Ring-buffer size (64 ticks = 3.2 s = ~1,100 blocks of acoustic propagation delay). */
    private static final int HISTORY_SIZE = 64;
    private static final int HISTORY_MASK = HISTORY_SIZE - 1;

    /** Radius (blocks) within which an arriving Overpressure blast immediately takes over from a dead missile's engine. */
    private static final double BLAST_HANDOFF_RADIUS_SQ = 22.0 * 22.0;

    // Cruise missile close/distant dual-layer distances (entity tracking is 24 chunks = 384 blocks,
    // distant attenuation_distance is 280 blocks, so fading smoothly to 0 by 265 blocks eliminates
    // any abrupt entity-despawn or OpenAL range cut-off).
    private static final double CRUISE_CLOSE_FULL_DIST = 32.0;
    private static final double CRUISE_CLOSE_FADE_END = 135.0;
    private static final double CRUISE_DISTANT_NEAR_START = 18.0;
    private static final double CRUISE_DISTANT_NEAR_FULL = 75.0;
    private static final double CRUISE_DISTANT_FAR_START = 145.0;
    private static final double CRUISE_DISTANT_FAR_END = 265.0;

    // Shahed-136 (OWA drone) horizon fade & terminal dive overspeed detection.
    private static final double OWA_FAR_START = 105.0;
    private static final double OWA_FAR_END = 175.0;
    private static final double OWA_CRUISE_SPEED = 20.5;
    private static final double OWA_MAX_DIVE_SPEED = 36.0;

    private enum Layer {
        PRIMARY,
        CRUISE_DISTANT,
        OWA_DIVE,
        BALLISTIC_INCOMING
    }

    private record AcousticSample(
            double x, double y, double z,
            double vx, double vy, double vz,
            float ballisticDive, float owaDive, float engine) {
        Vec3 pos() {
            return new Vec3(x, y, z);
        }

        Vec3 vel() {
            return new Vec3(vx, vy, vz);
        }
    }

    private final CruiseMissileEntity missile;
    private final Layer layer;
    private final AcousticSample[] history = new AcousticSample[HISTORY_SIZE];
    private float liveBallisticDive;
    private float liveOwaDive;
    private int nowTick;
    private int lastRecordedTick;
    private int deathTick = -1;
    private int motorTick = -1;
    private Vec3 deathPos;
    private volatile boolean blastHandoffTriggered;
    private DynamicBlastAudio.ArrivalListener blastListener;

    public MissileSoundInstance(CruiseMissileEntity missile) {
        this(missile, Layer.PRIMARY, missile.isInterceptor()
                ? ModernWarfareSounds.INTERCEPTOR_FLIGHT
                : missile instanceof BallisticMissileEntity
                        ? ModernWarfareSounds.BALLISTIC_FLIGHT
                        : missile instanceof OwaDroneEntity
                                ? ModernWarfareSounds.OWA_FLIGHT
                                : ModernWarfareSounds.MISSILE_FLIGHT);
    }

    public static MissileSoundInstance cruiseDistant(CruiseMissileEntity missile) {
        return new MissileSoundInstance(missile, Layer.CRUISE_DISTANT, ModernWarfareSounds.MISSILE_FLIGHT_DISTANT);
    }

    public static MissileSoundInstance owaDive(OwaDroneEntity missile) {
        return new MissileSoundInstance(missile, Layer.OWA_DIVE, ModernWarfareSounds.OWA_DIVE);
    }

    public static MissileSoundInstance incoming(CruiseMissileEntity missile) {
        return new MissileSoundInstance(missile, Layer.BALLISTIC_INCOMING, ModernWarfareSounds.BALLISTIC_INCOMING);
    }

    private MissileSoundInstance(CruiseMissileEntity missile, Layer layer, SoundEvent sound) {
        super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.missile = missile;
        this.layer = layer;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;
        this.x = missile.getX();
        this.y = missile.getY();
        this.z = missile.getZ();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            stopAndCleanup();
            return;
        }
        if (layer == Layer.PRIMARY && missile instanceof BallisticMissileEntity shot && shot.isClientShell()) {
            stopAndCleanup(); // a shell has no motor to hear, only its whistle as it comes down
            return;
        }
        Vec3 listener = mc.gameRenderer.mainCamera().position();
        ++nowTick;

        if (missile.isAlive()) {
            if (motorTick < 0 && missile.isMotorBurning()) {
                motorTick = nowTick;
            }
            recordLiveSample();
        } else if (deathTick < 0) {
            if (lastRecordedTick == 0) {
                stopAndCleanup();
                return;
            }
            AcousticSample last = history[lastRecordedTick & HISTORY_MASK];
            // Stationary inspect entities or out-of-range tracking despawns (>310 b) stop immediately;
            // moving missiles within audible range drain their retarded-time buffer right up to impact/blast.
            if (last.vel().lengthSqr() < 1.0 || listener.distanceTo(last.pos()) > 310.0) {
                stopAndCleanup();
                return;
            }
            deathTick = lastRecordedTick;
            deathPos = last.pos();
            // Register a one-shot blast handoff listener so if an Overpressure shockwave (which starts slightly
            // supersonic near the fireball) arrives from this impact point, engine audio yields on that exact tick.
            blastListener = (bx, by, bz) -> {
                double dx = bx - deathPos.x;
                double dy = by - deathPos.y;
                double dz = bz - deathPos.z;
                if (dx * dx + dy * dy + dz * dz <= BLAST_HANDOFF_RADIUS_SQ) {
                    blastHandoffTriggered = true;
                }
            };
            DynamicBlastAudio.addArrivalListener(blastListener);
        }

        if (blastHandoffTriggered || lastRecordedTick == 0) {
            stopAndCleanup();
            return;
        }

        // Solve retarded emission time: nowTick - tEmit = |listener - pos(tEmit)| / SOUND_BLOCKS_PER_TICK
        AcousticSample latest = history[lastRecordedTick & HISTORY_MASK];
        double tEmit = nowTick - listener.distanceTo(latest.pos()) / SOUND_BLOCKS_PER_TICK;
        AcousticSample firstGuess = sampleInterpolated(tEmit);
        tEmit = nowTick - listener.distanceTo(firstGuess.pos()) / SOUND_BLOCKS_PER_TICK;

        // Once the acoustic wave from the missile's final pre-impact tick reaches the listener, cut cleanly.
        if (deathTick >= 0 && tEmit >= deathTick) {
            stopAndCleanup();
            return;
        }

        // Sound wave from initial spawn/launch hasn't reached the listener yet -> stay silent until arrival.
        if (tEmit < 1.0) {
            this.volume = 0.0f;
            return;
        }

        AcousticSample s = sampleInterpolated(tEmit);
        this.x = s.x;
        this.y = s.y;
        this.z = s.z;

        Vec3 velocity = s.vel();
        double speed = velocity.length();
        float speedFactor = (float) Mth.clamp(speed / FULL_VOLUME_SPEED, 0.0, 1.0);
        int fadeTicks = missile.isInterceptor() || missile instanceof BallisticMissileEntity
                ? ModernWarfareSounds.ROCKET_FADE_IN_TICKS : ModernWarfareSounds.FLIGHT_FADE_IN_TICKS;
        float fadeIn = motorTick < 0 ? 0.0f : Mth.clamp((float) ((tEmit - motorTick) / fadeTicks), 0.0f, 1.0f);

        Vec3 toListener = listener.subtract(s.pos());
        double distance = toListener.length();
        double closing = distance > 1.0e-3 ? velocity.dot(toListener.scale(1.0 / distance)) : 0.0;
        double vs = ModernWarfareSounds.DOPPLER_SPEED_OF_SOUND;
        closing = Mth.clamp(closing, -0.8 * vs, 0.8 * vs);
        double doppler = vs / (vs - closing);

        float ballisticDive = s.ballisticDive;
        float owaDive = s.owaDive;

        boolean isCruise = !(missile instanceof BallisticMissileEntity)
                && !(missile instanceof OwaDroneEntity)
                && !missile.isInterceptor();

        double pitchScale = 1.0;
        switch (layer) {
            case BALLISTIC_INCOMING -> {
                this.volume = ModernWarfareSounds.INCOMING_VOLUME * ballisticDive * speedFactor;
            }
            case CRUISE_DISTANT -> {
                // Warm distant atmospheric jet rush: rises gently from the horizon (265 -> 145 blocks)
                // and recedes partially up close (75 -> 18 blocks) so the sharp close jet dominates overhead.
                float nearBlend = 0.24f + 0.76f * smoothstep(CRUISE_DISTANT_NEAR_START, CRUISE_DISTANT_NEAR_FULL, distance);
                float horizonFade = smoothstep(CRUISE_DISTANT_FAR_END, CRUISE_DISTANT_FAR_START, distance);
                this.volume = 0.56f * fadeIn * speedFactor * nearBlend * horizonFade;
            }
            case OWA_DIVE -> {
                // Chilling aerodynamic delta-wing dive howl & wind rush layered onto the overspeed engine.
                float horizonFade = smoothstep(OWA_FAR_END, OWA_FAR_START, distance);
                this.volume = 0.56f * owaDive * speedFactor * horizonFade;
                pitchScale = 0.85 + 0.65 * owaDive;
            }
            case PRIMARY -> {
                if (isCruise) {
                    // Close tearing jet roar + turbine whine: full up close, crossfades smoothly into distant layer.
                    float closeFade = smoothstep(CRUISE_CLOSE_FADE_END, CRUISE_CLOSE_FULL_DIST, distance);
                    this.volume = 0.58f * fadeIn * speedFactor * closeFade;
                } else if (missile instanceof OwaDroneEntity) {
                    // Two-stroke boxer + pusher prop: steady moped buzz in cruise, surging in RPM & loudness in dive.
                    float horizonFade = smoothstep(OWA_FAR_END, OWA_FAR_START, distance);
                    float diveGain = 0.50f + 0.14f * owaDive;
                    float running = Math.max(fadeIn * speedFactor, 0.8f * s.engine);
                    this.volume = diveGain * running * horizonFade;
                    pitchScale = (0.65 + 0.35 * s.engine) * (1.0 + 0.62 * owaDive);
                } else {
                    // Interceptors & ballistic boost phase (vanilla event attenuation).
                    this.volume = ModernWarfareSounds.FLIGHT_VOLUME * fadeIn * (1.0f - ballisticDive) * speedFactor;
                }
            }
        }

        this.pitch = (float) Mth.clamp(doppler * pitchScale, 0.5, 2.0);
    }

    private void recordLiveSample() {
        Vec3 velocity = missile.getDeltaMovement().scale(20.0);
        double speed = velocity.length();

        boolean ballisticPlunging = (missile instanceof BallisticMissileEntity || missile instanceof GravityBombEntity)
                && speed > ModernWarfareSounds.INCOMING_MIN_SPEED
                && -velocity.y > ModernWarfareSounds.INCOMING_DIVE_FRACTION * speed;
        liveBallisticDive += ((ballisticPlunging ? 1.0f : 0.0f) - liveBallisticDive) * 0.25f;

        float targetOwaDive = 0.0f;
        if (missile instanceof OwaDroneEntity && speed > 6.0) {
            double descentFrac = -velocity.y / speed;
            float angleFactor = smoothstep(0.16, 0.52, descentFrac);
            float speedBoost = smoothstep(OWA_CRUISE_SPEED, OWA_MAX_DIVE_SPEED, speed);
            targetOwaDive = angleFactor * (0.35f + 0.65f * speedBoost);
        }
        liveOwaDive += (targetOwaDive - liveOwaDive) * 0.18f;

        history[nowTick & HISTORY_MASK] = new AcousticSample(
                missile.getX(), missile.getY(), missile.getZ(),
                velocity.x, velocity.y, velocity.z,
                liveBallisticDive, liveOwaDive,
                missile instanceof OwaDroneEntity drone ? drone.engineSpool() : 1.0f);
        lastRecordedTick = nowTick;
    }

    private AcousticSample sampleInterpolated(double tick) {
        int oldest = Math.max(1, lastRecordedTick - (HISTORY_SIZE - 1));
        double clamped = Mth.clamp(tick, oldest, lastRecordedTick);
        int t0 = (int) Math.floor(clamped);
        int t1 = Math.min(lastRecordedTick, t0 + 1);
        double frac = clamped - t0;
        AcousticSample a = history[t0 & HISTORY_MASK];
        AcousticSample b = history[t1 & HISTORY_MASK];
        if (a == null) {
            return b;
        }
        if (b == null || t0 == t1) {
            return a;
        }
        return new AcousticSample(
                Mth.lerp(frac, a.x, b.x),
                Mth.lerp(frac, a.y, b.y),
                Mth.lerp(frac, a.z, b.z),
                Mth.lerp(frac, a.vx, b.vx),
                Mth.lerp(frac, a.vy, b.vy),
                Mth.lerp(frac, a.vz, b.vz),
                Mth.lerp((float) frac, a.ballisticDive, b.ballisticDive),
                Mth.lerp((float) frac, a.owaDive, b.owaDive),
                Mth.lerp((float) frac, a.engine, b.engine));
    }

    private void stopAndCleanup() {
        if (blastListener != null) {
            DynamicBlastAudio.removeArrivalListener(blastListener);
            blastListener = null;
        }
        stop();
    }

    /** Cubic Hermite smoothstep supporting both ascending (edge0 < edge1) and descending (edge0 > edge1) edges. */
    private static float smoothstep(double edge0, double edge1, double x) {
        double t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
        return (float) (t * t * (3.0 - 2.0 * t));
    }
}
