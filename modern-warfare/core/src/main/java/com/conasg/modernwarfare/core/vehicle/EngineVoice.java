package com.conasg.modernwarfare.core.vehicle;

import java.util.List;

/**
 * How one kind of engine sounds as it is driven. The same numbers are in {@code blender/engines}, where the recordings
 * are made from them, and were chosen by ear in {@code blender/engine_tuner.html}.
 *
 * @param recordings  what its sound loops are called. Vehicles with the same engine share them
 * @param idleSpeed   bangs per second, ticking over
 * @param topSpeed    bangs per second, flat out
 * @param flywheel    how quickly the revs follow: low is a heavy engine
 * @param pullAway    how far it revs on the pedal alone
 * @param gears       forward gears that can be heard
 * @param shiftDrop   the revs fall to this share when it changes up
 * @param shiftTime   seconds without power during a change
 * @param shiftGap    how much later it changes down than up
 * @param pedalEase   how quickly the power follows the pedal, up to 1 for at once
 * @param revVolume   how much of the loudness comes with revs
 * @param pedalVolume how much of the loudness comes with the pedal
 */
public record EngineVoice(String recordings, int cylinders, double idleSpeed, double topSpeed, double flywheel, double pullAway, int gears,
                          double shiftDrop, double shiftTime, double shiftGap, double pedalEase, double revVolume,
                          double pedalVolume) {

    /** The length of a recording, in samples, and samples per second. */
    private static final double LENGTH = 131072;
    private static final double RATE = 44100;

    /** The idling, pulling and flat out recordings. Each was made at a speed that lets a whole number of turns fit. */
    public List<EngineLayer> layers() {
        double top = topSpeed * 0.978;
        double idle = fitted(idleSpeed);
        double middle = fitted(Math.sqrt(idleSpeed * top));
        double high = fitted(top);
        return List.of(new EngineLayer(0, idle, middle), new EngineLayer(idle, middle, high), new EngineLayer(middle, high, 0));
    }

    private double fitted(double speed) {
        return Math.max(1, Math.round(LENGTH * speed / RATE / cylinders)) * cylinders * RATE / LENGTH;
    }
}
