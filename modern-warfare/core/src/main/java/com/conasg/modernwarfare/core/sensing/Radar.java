package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Collection;
import java.util.List;

/**
 * Convenience pairing of a {@link Sensor} with a {@link TrackStore} and a clock: tick it each step
 * with the world's candidate targets, then read the maintained {@link #tracks()}. This is the unit
 * the integration layer (a radar block) and {@code FireControl} will consume.
 */
public final class Radar {

    private final Sensor sensor;
    private final TrackStore trackStore;
    private double clock;

    public Radar(Sensor sensor, TrackStore trackStore) {
        this.sensor = sensor;
        this.trackStore = trackStore;
    }

    /** Advance the radar by {@code dt} seconds against the current world picture. */
    public void tick(Vec3 sensorPos, List<DetectableTarget> world, LineOfSight los, double dt) {
        clock += dt;
        List<Detection> detections = sensor.update(sensorPos, world, los, dt);
        trackStore.update(detections, clock, dt);
    }

    public Collection<Track> tracks() {
        return trackStore.tracks();
    }

    /** Immediately discard every maintained track (for EMCON and classification-policy changes). */
    public void clearTracks() {
        trackStore.clear();
    }

    public Sensor sensor() {
        return sensor;
    }

    public double clock() {
        return clock;
    }
}
