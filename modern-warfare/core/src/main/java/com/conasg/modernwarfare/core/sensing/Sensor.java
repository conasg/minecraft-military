package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;

/**
 * A device that detects targets — parameterised by range, field of view, update behaviour, and
 * whether line of sight is required. The key insight from the spec: a hilltop early-warning radar
 * and a missile's nose seeker are the <b>same interface</b> with different numbers. Implementations
 * may be stateful (a sweeping radar carries its beam azimuth between updates).
 */
public interface Sensor {

    /**
     * Advance the sensor by {@code dt} seconds and report what it detected this step.
     *
     * @param sensorPos the sensor's own position
     * @param world     candidate targets (ground truth the integration layer supplies)
     * @param los       line-of-sight oracle (ignored by sensors that don't require LOS)
     * @param dt        elapsed time this step (seconds)
     * @return the detections made this step (may be empty)
     */
    List<Detection> update(Vec3 sensorPos, List<DetectableTarget> world, LineOfSight los, double dt);
}
