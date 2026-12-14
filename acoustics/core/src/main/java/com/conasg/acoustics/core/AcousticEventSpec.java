package com.conasg.acoustics.core;

import java.util.Objects;

/**
 * Immutable specification for an energetic acoustic event (explosion, thunderclap, cannon shot,
 * sonic boom, or custom long-range sound event).
 *
 * <p>Driven primarily by physical acoustic energy in megajoules ({@code energyMJ}), with optional
 * custom reference SPL at 1 m ({@code customSourceSplDb > 0}) and optional custom Minecraft sound
 * event identifier ({@code soundEventId}). When {@code soundEventId} is empty, clients synthesize
 * a physically grounded explosion waveform via {@link ExplosionAudioSynthesizer}.
 */
public record AcousticEventSpec(
        double x,
        double y,
        double z,
        double energyMJ,
        double customSourceSplDb,
        boolean supersonicNearField,
        String soundEventId,
        long seed) {

    /** Sentinel {@code soundEventId} requesting procedural bassy seismic kinetic-slam synthesis. */
    public static final String PROCEDURAL_KINETIC_SLAM = "acoustics:procedural/kinetic_slam";

    public AcousticEventSpec {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("Acoustic origin coordinates must be finite");
        }
        if (!Double.isFinite(energyMJ) || energyMJ <= 0.0) {
            throw new IllegalArgumentException("energyMJ must be finite and > 0, got " + energyMJ);
        }
        if (Double.isNaN(customSourceSplDb) || Double.isInfinite(customSourceSplDb)) {
            customSourceSplDb = 0.0;
        }
        soundEventId = soundEventId == null ? "" : soundEventId.trim();
    }

    /** Creates an explosion impulse driven purely by {@code energyMJ} with supersonic near-field shock enabled. */
    public static AcousticEventSpec explosion(double x, double y, double z, double energyMJ, long seed) {
        return new AcousticEventSpec(x, y, z, energyMJ, 0.0, true, "", seed);
    }

    /** Creates a bassy earth-shaking kinetic/seismic ground-slam impulse driven by {@code energyMJ}. */
    public static AcousticEventSpec kineticSlam(double x, double y, double z, double energyMJ, long seed) {
        return new AcousticEventSpec(x, y, z, energyMJ, 0.0, true, PROCEDURAL_KINETIC_SLAM, seed);
    }

    /** Creates a custom sound-event acoustic impulse with optional explicit source SPL @ 1 m. */
    public static AcousticEventSpec customSound(
            double x, double y, double z,
            double energyMJ, double customSourceSplDb,
            String soundEventId, boolean supersonicNearField, long seed) {
        return new AcousticEventSpec(
                x, y, z, energyMJ, customSourceSplDb, supersonicNearField,
                Objects.requireNonNullElse(soundEventId, ""), seed);
    }

    /** True when the client should synthesize a procedural waveform instead of playing a resource sound. */
    public boolean usesProceduralSynthesis() {
        return soundEventId.isEmpty() || PROCEDURAL_KINETIC_SLAM.equals(soundEventId);
    }

    /** True when this impulse requests the dedicated bassy earth-shaking kinetic ground-slam waveform. */
    public boolean isKineticSlam() {
        return PROCEDURAL_KINETIC_SLAM.equals(soundEventId);
    }

    /** Euclidean 3D distance from this event's origin to listener coordinates. */
    public double distanceTo(double lx, double ly, double lz) {
        double dx = lx - x;
        double dy = ly - y;
        double dz = lz - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static Builder builder(double x, double y, double z) {
        return new Builder(x, y, z);
    }

    public static final class Builder {
        private final double x, y, z;
        private double energyMJ = 100.0;
        private double customSourceSplDb = 0.0;
        private boolean supersonicNearField = true;
        private String soundEventId = "";
        private long seed = 0L;

        private Builder(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public Builder energyMJ(double energyMJ) {
            this.energyMJ = energyMJ;
            return this;
        }

        public Builder customSourceSplDb(double splDb) {
            this.customSourceSplDb = splDb;
            return this;
        }

        public Builder supersonicNearField(boolean enabled) {
            this.supersonicNearField = enabled;
            return this;
        }

        public Builder soundEventId(String soundEventId) {
            this.soundEventId = soundEventId == null ? "" : soundEventId;
            return this;
        }

        public Builder seed(long seed) {
            this.seed = seed;
            return this;
        }

        public AcousticEventSpec build() {
            return new AcousticEventSpec(
                    x, y, z, energyMJ, customSourceSplDb, supersonicNearField, soundEventId, seed);
        }
    }
}
