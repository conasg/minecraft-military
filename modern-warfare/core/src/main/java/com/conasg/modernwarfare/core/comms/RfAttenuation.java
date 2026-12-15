package com.conasg.modernwarfare.core.comms;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Pure-Java physical RF attenuation solver combining three realistic degradation factors:
 * <ol>
 *   <li><b>Distance</b> (smooth knee rolloff with slight elevation advantage for elevated masts)</li>
 *   <li><b>Underground / structural overburden</b> (weighted solid blocks above/around endpoints)</li>
 *   <li><b>EW Jamming</b> (wideband noise floor from enemy jammers, mitigated by jam resistance)</li>
 * </ol>
 */
public final class RfAttenuation {

    /** Fraction of effective range where distance signal stays clean. */
    private static final double CLEAN_KNEE = 0.35;
    private static final double FALLOFF_EXP = 1.25;
    /** Weighted overburden thickness at which underground RF is completely extinguished. */
    public static final double MAX_OVERBURDEN_EXTINCTION = 28.0;
    /** Below this SNR, squelch cuts off cleanly and datalinks drop. */
    public static final double SQUELCH_CUTOFF = 0.08;

    private RfAttenuation() {
    }

    /** Detailed RF link quality breakdown for voice DSP, FPV static, and tablet telemetry. */
    public record RfSignal(
            double snr,
            double distanceQuality,
            double overburdenFactor,
            double jammingNoise,
            boolean jamDominated
    ) {
        public static final RfSignal DEAD = new RfSignal(0.0, 0.0, 0.0, 0.0, false);

        public boolean connected() {
            return snr >= SQUELCH_CUTOFF;
        }

        public int percent() {
            return (int) Math.round(Vec3.clamp(snr, 0.0, 1.0) * 100.0);
        }
    }

    /**
     * Evaluates signal quality between two RF endpoints.
     *
     * @param aPos             position of endpoint A
     * @param bPos             position of endpoint B
     * @param nominalRange     base range in blocks ({@code Double.POSITIVE_INFINITY} for SATCOM)
     * @param overburdenTotal  combined weighted overburden of both endpoints (0 = open sky)
     * @param jammingStrength  worst-case enemy jamming intensity in {@code [0, 1]} at either end
     * @param jamResistance    jam resistance in {@code [0, 1]} (e.g. 0.70 SATCOM, 0.85 ECCM)
     */
    public static RfSignal evaluate(Vec3 aPos, Vec3 bPos, double nominalRange,
                                    double overburdenTotal, double jammingStrength, double jamResistance) {
        if (nominalRange <= 0.0) {
            return RfSignal.DEAD;
        }

        double distQuality;
        if (Double.isInfinite(nominalRange)) {
            distQuality = 1.0;
        } else {
            double dist = aPos.sub(bPos).length();
            // Elevated antenna / hilltop bonus (up to +25% effective range for 64m vertical advantage).
            double elevGain = Math.min(0.25, Math.abs(aPos.y() - bPos.y()) / 256.0);
            double effectiveRange = nominalRange * (1.0 + elevGain);
            double ratio = dist / Math.max(1e-6, effectiveRange);
            if (ratio <= CLEAN_KNEE) {
                distQuality = 1.0;
            } else if (ratio >= 1.0) {
                distQuality = 0.0;
            } else {
                double t = (ratio - CLEAN_KNEE) / (1.0 - CLEAN_KNEE);
                distQuality = Vec3.clamp(Math.pow(1.0 - t, FALLOFF_EXP), 0.0, 1.0);
            }
        }

        // Exponential structural/rock penetration loss.
        double ob = Math.max(0.0, overburdenTotal);
        double overburdenFactor;
        if (ob <= 1.5) {
            overburdenFactor = 1.0; // thin roof / leaves / wood cabin barely affect VHF/UHF
        } else if (ob >= MAX_OVERBURDEN_EXTINCTION) {
            overburdenFactor = 0.0;
        } else {
            double norm = (ob - 1.5) / (MAX_OVERBURDEN_EXTINCTION - 1.5);
            overburdenFactor = Vec3.clamp(Math.pow(1.0 - norm, 1.6), 0.0, 1.0);
        }

        double rawCarrier = distQuality * overburdenFactor;
        double effectiveJam = Vec3.clamp(jammingStrength, 0.0, 1.0)
                * (1.0 - Vec3.clamp(jamResistance, 0.0, 0.95));

        double snr = Vec3.clamp(rawCarrier - effectiveJam * 0.92, 0.0, 1.0);
        double nonJamLoss = 1.0 - rawCarrier;
        boolean jamDominated = effectiveJam >= 0.15 && effectiveJam >= nonJamLoss;

        return new RfSignal(snr, distQuality, overburdenFactor, effectiveJam, jamDominated);
    }
}
