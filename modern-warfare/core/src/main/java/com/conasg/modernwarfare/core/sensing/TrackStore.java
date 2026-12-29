package com.conasg.modernwarfare.core.sensing;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Turns the stream of raw {@link Detection}s into maintained {@link Track}s: a detection refreshes
 * (or creates) a track at full confidence; tracks not refreshed this update fade, and drop once
 * they're too old or fully faded. This is what makes an intermittently-swept contact persist on the
 * plot between beam passes and then disappear if the beam stops finding it.
 *
 * <p>Not thread-safe.
 */
public final class TrackStore {

    private final Map<Long, Track> tracks = new LinkedHashMap<>();
    private final double maxAgeSeconds;
    private final double confidenceDecayPerSecond;

    /**
     * @param maxAgeSeconds            drop a track this long after its last detection
     * @param confidenceDecayPerSecond confidence lost per second while unrefreshed (drop at ≤ 0)
     */
    public TrackStore(double maxAgeSeconds, double confidenceDecayPerSecond) {
        this.maxAgeSeconds = maxAgeSeconds;
        this.confidenceDecayPerSecond = confidenceDecayPerSecond;
    }

    public void update(Collection<Detection> detections, double now, double dt) {
        Set<Long> refreshed = new HashSet<>();
        for (Detection d : detections) {
            tracks.put(d.id(), new Track(d.id(), d.position(), d.velocity(), now, 1.0));
            refreshed.add(d.id());
        }
        tracks.entrySet().removeIf(entry -> {
            if (refreshed.contains(entry.getKey())) {
                return false;
            }
            Track t = entry.getValue();
            if (now - t.lastSeenTime() > maxAgeSeconds) {
                return true;
            }
            double confidence = t.confidence() - confidenceDecayPerSecond * dt;
            if (confidence <= 0.0) {
                return true;
            }
            entry.setValue(new Track(t.id(), t.position().add(t.velocity().scale(dt)), t.velocity(), t.lastSeenTime(), confidence));
            return false;
        });
    }

    public Collection<Track> tracks() {
        return Collections.unmodifiableCollection(tracks.values());
    }

    public Optional<Track> get(long id) {
        return Optional.ofNullable(tracks.get(id));
    }

    public int size() {
        return tracks.size();
    }

    public void clear() {
        tracks.clear();
    }
}
