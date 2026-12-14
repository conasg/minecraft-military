package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * An early-warning radar modelled as a sweeping azimuth beam. Each update the beam rotates a little;
 * a target is detected this step only if the beam swept across its bearing, it's within range and
 * above the altitude floor, and (if required) line of sight is clear. This gives realistic
 * intermittent updates — a contact blinks on each time the beam passes it — and naturally
 * rate-limits the expensive line-of-sight tests to the narrow sector the beam currently covers
 * (spec §7; design note D6).
 *
 * <p>Coverage uses the swept arc (from {@code prevCenter − halfWidth} to {@code newCenter +
 * halfWidth}) rather than the instantaneous beam, so a fast sweep or coarse tick can't skip over a
 * target between updates. Sweep rate is assumed non-negative (one rotation direction).
 *
 * <p>Stateful: it carries its beam azimuth between updates. Not thread-safe.
 */
public final class RadarSensor implements Sensor {

    private static final double TWO_PI = Math.PI * 2.0;

    private final double range;
    private final double beamHalfWidthRad;
    private final double sweepRateRadPerSec;
    private final double minDetectableY;
    private final boolean losRequired;

    private double azimuth; // current beam-center bearing, [0, 2π)

    /**
     * @param range              max detection range (blocks)
     * @param beamHalfWidthRad   half the beam's azimuth width (radians)
     * @param sweepRateRadPerSec beam rotation speed (radians/second, ≥ 0)
     * @param minDetectableY     altitude floor — targets below this y are invisible (ground clutter)
     * @param losRequired        whether a clear line of sight is needed to detect
     */
    public RadarSensor(double range, double beamHalfWidthRad, double sweepRateRadPerSec,
                       double minDetectableY, boolean losRequired) {
        this(range, beamHalfWidthRad, sweepRateRadPerSec, minDetectableY, losRequired, 0.0);
    }

    /**
     * As above, with a chosen starting beam bearing. With {@code sweepRateRadPerSec == 0} this is
     * a <b>staring sensor</b>: a fixed sector {@code ±beamHalfWidthRad} around
     * {@code initialAzimuthRad}, evaluated every update — the phased-array model (no sweep, no
     * intermittent revisit, but blind outside its face).
     */
    public RadarSensor(double range, double beamHalfWidthRad, double sweepRateRadPerSec,
                       double minDetectableY, boolean losRequired, double initialAzimuthRad) {
        this.range = range;
        this.beamHalfWidthRad = beamHalfWidthRad;
        this.sweepRateRadPerSec = sweepRateRadPerSec;
        this.minDetectableY = minDetectableY;
        this.losRequired = losRequired;
        this.azimuth = wrap(initialAzimuthRad);
    }

    public double azimuth() {
        return azimuth;
    }

    public double range() {
        return range;
    }

    @Override
    public List<Detection> update(Vec3 sensorPos, List<DetectableTarget> world, LineOfSight los, double dt) {
        double prevCenter = azimuth;
        azimuth = wrap(azimuth + sweepRateRadPerSec * dt);

        // Arc swept this step, from the trailing edge at the old center to the leading edge at the
        // new center. Use the raw (unwrapped) delta so multi-rotation steps still cover everything.
        double span = Math.min(TWO_PI, sweepRateRadPerSec * dt + 2.0 * beamHalfWidthRad);
        double arcStart = wrap(prevCenter - beamHalfWidthRad);

        List<Detection> detections = new ArrayList<>();
        for (DetectableTarget target : world) {
            Vec3 rel = target.position().sub(sensorPos);
            // Signature scales detection range: a boosting missile's plume is seen far beyond
            // the nominal envelope (launch detection), a signature-1 airframe at exactly `range`.
            if (rel.length() > range * target.signature()) {
                continue;
            }
            if (target.position().y() < minDetectableY) {
                continue;
            }
            double bearing = wrap(Math.atan2(rel.x(), rel.z()));
            if (wrap(bearing - arcStart) > span) {
                continue; // the beam didn't sweep across this bearing this step
            }
            if (losRequired && !los.isClear(sensorPos, target.position())) {
                continue;
            }
            detections.add(new Detection(target.id(), target.position(), target.velocity()));
        }
        return detections;
    }

    private static double wrap(double angle) {
        double m = angle % TWO_PI;
        return m < 0 ? m + TWO_PI : m;
    }
}
