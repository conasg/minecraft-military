package com.conasg.overpressure.core.spec;

import com.conasg.overpressure.core.math.Vec3;

import java.util.List;
import java.util.Objects;

/**
 * Parametric specification for non-explosive battlefield gas and smoke releases
 * (chemical artillery shells, smoke grenades/mortars, tear gas canisters, reactor leaks).
 *
 * <p>Unlike HE detonations, plume releases produce zero cratering, zero fireball, and only a
 * muted canister-rupture pop, venting a 3D door-seeping volumetric cloud over {@code emitterTicks}
 * that persists for {@code durationTicks}.
 */
public record PlumeSpec(
        Vec3 origin,
        Kind kind,
        int radiusBlocks,
        int durationTicks,
        int emitterTicks,
        float gravityBias,
        int colorRgb,
        float damagePerSecond,
        float windX,
        float windZ,
        long seed,
        List<Vec3> mouths) {

    public enum Kind {
        /** Harmless dense tactical screening smoke (blocks visual sightlines & optical/laser targeting). */
        SMOKE("smoke"),
        /** Heavy-than-air lethal chemical agent (chlorine/mustard/nerve: sinks into bunkers & trenches). */
        TOXIC_GAS("toxic_gas"),
        /** Non-lethal riot/area-denial irritant (blindness, nausea, slowness, minimal HP damage). */
        TEAR_GAS("tear_gas");

        private final String id;
        Kind(String id) { this.id = id; }
        public String id() { return id; }
    }

    public PlumeSpec {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(kind, "kind");
        mouths = List.copyOf(mouths);
        radiusBlocks = Math.max(4, Math.min(36, radiusBlocks));
        durationTicks = Math.max(40, durationTicks);
        emitterTicks = Math.max(0, Math.min(durationTicks, emitterTicks));
    }

    public static Builder builder(Vec3 origin, Kind kind) {
        return new Builder(origin, kind);
    }

    public static Builder builder(double x, double y, double z, Kind kind) {
        return new Builder(new Vec3(x, y, z), kind);
    }

    public static PlumeSpec tacticalSmoke(Vec3 origin, int radiusBlocks, int durationTicks, int colorRgb) {
        return builder(origin, Kind.SMOKE)
                .radiusBlocks(radiusBlocks)
                .durationTicks(durationTicks)
                .emitterTicks(Math.min(200, durationTicks / 3))
                .gravityBias(0.02f)
                .colorRgb(colorRgb)
                .damagePerSecond(0.0f)
                .build();
    }

    public static PlumeSpec toxicGas(Vec3 origin, int radiusBlocks, int durationTicks) {
        return builder(origin, Kind.TOXIC_GAS)
                .radiusBlocks(radiusBlocks)
                .durationTicks(durationTicks)
                .emitterTicks(Math.min(240, durationTicks / 3))
                .gravityBias(0.36f)
                .colorRgb(0x94BD3D)
                .damagePerSecond(2.5f)
                .build();
    }

    public static final class Builder {
        private final Vec3 origin;
        private final Kind kind;
        private int radiusBlocks;
        private int durationTicks;
        private int emitterTicks;
        private float gravityBias;
        private int colorRgb;
        private float damagePerSecond;
        private float windX = 0.0f;
        private float windZ = 0.0f;
        private long seed = 0x6A5C_100DL;
        private List<Vec3> mouths = List.of();

        private Builder(Vec3 origin, Kind kind) {
            this.origin = Objects.requireNonNull(origin, "origin");
            this.kind = Objects.requireNonNull(kind, "kind");
            switch (kind) {
                case SMOKE -> {
                    this.radiusBlocks = 14;
                    this.durationTicks = 500; // 25s default cover
                    this.emitterTicks = 160;
                    this.gravityBias = 0.02f;
                    this.colorRgb = 0xE6ECEF;
                    this.damagePerSecond = 0.0f;
                }
                case TOXIC_GAS -> {
                    this.radiusBlocks = 16;
                    this.durationTicks = 900; // 45s default area denial
                    this.emitterTicks = 220;
                    this.gravityBias = 0.36f;
                    this.colorRgb = 0x94BD3D;
                    this.damagePerSecond = 2.5f;
                }
                case TEAR_GAS -> {
                    this.radiusBlocks = 12;
                    this.durationTicks = 600; // 30s default
                    this.emitterTicks = 160;
                    this.gravityBias = 0.22f;
                    this.colorRgb = 0xD2DEC8;
                    this.damagePerSecond = 0.0f;
                }
            }
        }

        public Builder radiusBlocks(int radiusBlocks) { this.radiusBlocks = radiusBlocks; return this; }
        public Builder durationTicks(int durationTicks) { this.durationTicks = durationTicks; return this; }
        public Builder emitterTicks(int emitterTicks) { this.emitterTicks = emitterTicks; return this; }
        public Builder gravityBias(float gravityBias) { this.gravityBias = gravityBias; return this; }
        public Builder colorRgb(int colorRgb) { this.colorRgb = colorRgb; return this; }
        public Builder damagePerSecond(float damagePerSecond) { this.damagePerSecond = damagePerSecond; return this; }
        public Builder wind(float windX, float windZ) { this.windX = windX; this.windZ = windZ; return this; }
        public Builder seed(long seed) { this.seed = seed; return this; }
        /** Several canisters that make one cloud together. Without any, it comes from the middle. */
        public Builder mouths(List<Vec3> mouths) { this.mouths = List.copyOf(mouths); return this; }

        public PlumeSpec build() {
            return new PlumeSpec(origin, kind, radiusBlocks, durationTicks, emitterTicks,
                    gravityBias, colorRgb, damagePerSecond, windX, windZ, seed, mouths);
        }
    }
}
