package com.conasg.modernengineering.core;

/**
 * Pure-Java radio &amp; SATCOM propagation solver for two-part wireless data bridges and
 * ground-to-UAV datalinks.
 *
 * <ul>
 *   <li>{@link AntennaTier#SHORT}: 150 m direct RF line-of-sight ({@code 4 E/t})</li>
 *   <li>{@link AntennaTier#LONG}: 850 m elevated horizon RF mast ({@code 16 E/t})</li>
 *   <li>{@link AntennaTier#SATELLITE}: unlimited global orbital uplink ({@code 56 E/t}),
 *       requires 100% unobstructed sky directly overhead and resists ~70% of EW jamming</li>
 * </ul>
 */
public final class RadioPropagation {

    public static final double SHORT_RANGE_MAX = 150.0;
    public static final double LONG_RANGE_MAX = 850.0;
    public static final double LONG_RANGE_HORIZON_CHECK = 48.0;
    public static final double SATCOM_JAM_RESISTANCE = 0.70;
    private static final int OVERHEAD_CHECK_HEIGHT = 24;
    private static final int SKY_CLEARANCE_HEIGHT = 128;
    private static final int BURIED_SOLID_THRESHOLD = 4;
    private static final int MIN_LINK_SIGNAL = 15;

    private RadioPropagation() {
    }

    public enum AntennaTier {
        NONE(0.0, 0L, 0.0),
        SHORT(SHORT_RANGE_MAX, 4L, 0.0),
        LONG(LONG_RANGE_MAX, 16L, 0.0),
        SATELLITE(Double.POSITIVE_INFINITY, 56L, SATCOM_JAM_RESISTANCE);

        private final double maxRange;
        private final long powerDrawPerTick;
        private final double jamResistance;

        AntennaTier(double maxRange, long powerDrawPerTick, double jamResistance) {
            this.maxRange = maxRange;
            this.powerDrawPerTick = powerDrawPerTick;
            this.jamResistance = jamResistance;
        }

        public double maxRange() {
            return maxRange;
        }

        public long powerDrawPerTick() {
            return powerDrawPerTick;
        }

        public double jamResistance() {
            return jamResistance;
        }

        public boolean isHigherThan(AntennaTier other) {
            return this.ordinal() > other.ordinal();
        }
    }

    /** Abstracts world solidity &amp; chunk-load status so propagation is 100% unit-testable in `:core`. */
    public interface TerrainSampler {
        boolean isLoaded(int bx, int bz);
        boolean isSolid(int bx, int by, int bz);
    }

    /** Result of evaluating a radio or satellite link. */
    public record LinkQuality(boolean linked, int signalPercent, String reason) {
    }

    /** Counts solid blocks directly above an antenna tip to detect indoor/buried placement. */
    public static int countOverheadSolids(BlockCoord antennaTip, TerrainSampler terrain) {
        if (!terrain.isLoaded(antennaTip.x(), antennaTip.z())) {
            return 0;
        }
        int solids = 0;
        for (int dy = 1; dy <= OVERHEAD_CHECK_HEIGHT; dy++) {
            if (terrain.isSolid(antennaTip.x(), antennaTip.y() + dy, antennaTip.z())) {
                solids++;
            }
        }
        return solids;
    }

    /**
     * Checks strict sky clearance overhead for a Satellite Uplink Dish: ANY solid block directly
     * above the dish (within {@value #SKY_CLEARANCE_HEIGHT} blocks) breaks orbital lock.
     */
    public static boolean hasClearSky(BlockCoord dishPos, TerrainSampler terrain) {
        if (!terrain.isLoaded(dishPos.x(), dishPos.z())) {
            return true;
        }
        for (int dy = 1; dy <= SKY_CLEARANCE_HEIGHT; dy++) {
            if (terrain.isSolid(dishPos.x(), dishPos.y() + dy, dishPos.z())) {
                return false;
            }
        }
        return true;
    }

    /** Evaluates whether two ground antennas can establish a wireless bridge link (0..100%). */
    public static LinkQuality evaluate(
            AntennaTier tierA, BlockCoord tipA,
            AntennaTier tierB, BlockCoord tipB,
            TerrainSampler terrain
    ) {
        if (tierA == AntennaTier.NONE || tierB == AntennaTier.NONE) {
            return new LinkQuality(false, 0, "NO ANTENNA");
        }

        // Orbital SATCOM <-> SATCOM link: unlimited range, ignores mountains, requires strict clear sky at both ends.
        if (tierA == AntennaTier.SATELLITE && tierB == AntennaTier.SATELLITE) {
            if (!hasClearSky(tipA, terrain) || !hasClearSky(tipB, terrain)) {
                return new LinkQuality(false, 0, "SKY OBSTRUCTED");
            }
            return new LinkQuality(true, 100, "SATCOM LOCK");
        }

        Vec3d pA = tipA.center();
        Vec3d pB = tipB.center();
        double dist = pA.distanceTo(pB);
        double maxRange = Math.min(tierA.maxRange(), tierB.maxRange());
        if (dist > maxRange) {
            return new LinkQuality(false, 0, "OUT OF RANGE");
        }

        // 1. Check overhead obstruction (strict sky for SATCOM dish, buried threshold for RF masts)
        if (tierA == AntennaTier.SATELLITE && !hasClearSky(tipA, terrain)) {
            return new LinkQuality(false, 0, "SKY OBSTRUCTED");
        }
        if (tierB == AntennaTier.SATELLITE && !hasClearSky(tipB, terrain)) {
            return new LinkQuality(false, 0, "SKY OBSTRUCTED");
        }

        int overA = countOverheadSolids(tipA, terrain);
        int overB = countOverheadSolids(tipB, terrain);
        if (overA >= BURIED_SOLID_THRESHOLD || overB >= BURIED_SOLID_THRESHOLD) {
            return new LinkQuality(false, 0, "ANTENNA BURIED");
        }

        double signal = 100.0;
        signal -= (overA + overB) * 22.0;

        // 2. Distance falloff near outer 35% of defined RF range
        if (Double.isFinite(maxRange) && dist > maxRange * 0.65) {
            double frac = (dist - maxRange * 0.65) / (maxRange * 0.35);
            signal -= frac * 25.0;
        }

        // 3. 3D Terrain Line-of-Sight check
        if (dist > 3.0) {
            boolean longMastLink = tierA.ordinal() >= AntennaTier.LONG.ordinal()
                    && tierB.ordinal() >= AntennaTier.LONG.ordinal()
                    && dist > SHORT_RANGE_MAX;
            if (longMastLink) {
                int obsA = countPathObstructions(pA, pB, 2.0, Math.min(LONG_RANGE_HORIZON_CHECK, dist * 0.45), 1.5, terrain);
                int obsB = countPathObstructions(pB, pA, 2.0, Math.min(LONG_RANGE_HORIZON_CHECK, dist * 0.45), 1.5, terrain);
                signal -= (obsA + obsB) * 11.0;
            } else {
                int obs = countPathObstructions(pA, pB, 1.8, dist - 1.8, 1.25, terrain);
                signal -= obs * 14.0;
            }
        }

        int pct = (int) Math.max(0, Math.min(100, Math.round(signal)));
        if (pct < MIN_LINK_SIGNAL) {
            return new LinkQuality(false, pct, "TERRAIN BLOCKED");
        }
        String label = pct >= 85 ? "CLEAR" : (pct >= 50 ? "DEGRADED" : "WEAK");
        return new LinkQuality(true, pct, label);
    }

    /**
     * Evaluates a ground-to-air UAV datalink from a ground antenna (or handheld controller when
     * {@code groundTier == NONE}, capped at {@value #SHORT_RANGE_MAX} m) to an airborne UAV carrying
     * {@code uavTier}.
     */
    public static LinkQuality evaluateAirLink(
            AntennaTier groundTier, BlockCoord groundTip,
            AntennaTier uavTier, BlockCoord uavPos,
            TerrainSampler terrain
    ) {
        AntennaTier effectiveGround = groundTier == AntennaTier.NONE ? AntennaTier.SHORT : groundTier;
        AntennaTier effectiveUav = uavTier == AntennaTier.NONE ? AntennaTier.SHORT : uavTier;
        AntennaTier activeTier = effectiveGround.ordinal() <= effectiveUav.ordinal() ? effectiveGround : effectiveUav;

        if (activeTier == AntennaTier.SATELLITE) {
            if (!hasClearSky(groundTip, terrain)) {
                return new LinkQuality(false, 0, "SKY OBSTRUCTED");
            }
            if (countOverheadSolids(uavPos, terrain) >= BURIED_SOLID_THRESHOLD) {
                return new LinkQuality(false, 0, "UAV UNDERGROUND");
            }
            return new LinkQuality(true, 100, "SATCOM");
        }

        Vec3d pGround = groundTip.center();
        Vec3d pUav = uavPos.center();
        double dist = pGround.distanceTo(pUav);
        double maxRange = activeTier.maxRange();
        if (dist > maxRange) {
            return new LinkQuality(false, 0, "OUT OF RANGE");
        }

        // Fixed ground antennas must not be buried; handheld controller tolerates light indoor cover
        if (groundTier != AntennaTier.NONE && countOverheadSolids(groundTip, terrain) >= BURIED_SOLID_THRESHOLD) {
            return new LinkQuality(false, 0, "ANTENNA BURIED");
        }

        double signal = 100.0;
        if (dist > maxRange * 0.65) {
            double frac = (dist - maxRange * 0.65) / (maxRange * 0.35);
            signal -= frac * 35.0;
        }

        // Terrain LOS attenuation for RF UAV links
        if (dist > 4.0) {
            int obs = activeTier == AntennaTier.LONG && dist > SHORT_RANGE_MAX
                    ? countPathObstructions(pGround, pUav, 2.0, Math.min(LONG_RANGE_HORIZON_CHECK, dist * 0.45), 1.5, terrain)
                    : countPathObstructions(pGround, pUav, 2.0, dist - 2.0, 1.5, terrain);
            signal -= obs * 10.0;
        }

        int pct = (int) Math.max(0, Math.min(100, Math.round(signal)));
        if (pct < MIN_LINK_SIGNAL) {
            return new LinkQuality(false, pct, "TERRAIN BLOCKED");
        }
        String label = activeTier == AntennaTier.LONG ? "RF-LONG" : "RF-SHORT";
        return new LinkQuality(true, pct, label);
    }

    private static int countPathObstructions(
            Vec3d from, Vec3d to, double startDist, double endDist, double step, TerrainSampler terrain
    ) {
        if (endDist <= startDist) {
            return 0;
        }
        Vec3d dir = to.sub(from).normalized();
        int count = 0;
        int lastBx = Integer.MIN_VALUE, lastBy = Integer.MIN_VALUE, lastBz = Integer.MIN_VALUE;

        for (double d = startDist; d <= endDist; d += step) {
            Vec3d p = from.add(dir.scale(d));
            int bx = p.floorX();
            int by = p.floorY();
            int bz = p.floorZ();
            if (bx == lastBx && by == lastBy && bz == lastBz) {
                continue;
            }
            lastBx = bx;
            lastBy = by;
            lastBz = bz;
            if (!terrain.isLoaded(bx, bz)) {
                continue;
            }
            if (terrain.isSolid(bx, by, bz)) {
                count++;
                if (count >= 12) {
                    return count; // early exit once completely blocked
                }
            }
        }
        return count;
    }
}
