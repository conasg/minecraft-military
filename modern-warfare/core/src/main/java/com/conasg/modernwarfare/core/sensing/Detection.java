package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A single raw observation a {@link Sensor} produces this update: it saw target {@code id} at
 * {@code position} moving at {@code velocity}. The {@link TrackStore} turns the stream of detections
 * into maintained {@link Track}s.
 */
public record Detection(long id, Vec3 position, Vec3 velocity) {
}
