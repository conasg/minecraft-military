package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The seam between a sensor and the world's occlusion: "can {@code from} see {@code to}?" Keeps the
 * sensing core free of any Minecraft import. In-game this wraps {@code Level.clip(ClipContext)} (the
 * same raycast block selection uses); in tests it's a synthetic function (e.g. always clear, or a
 * wall at some x). A sensor that doesn't need line of sight simply isn't given one.
 */
@FunctionalInterface
public interface LineOfSight {

    boolean isClear(Vec3 from, Vec3 to);

    /** A line of sight that is never blocked — useful for tests and for non-occluded sensors. */
    LineOfSight ALWAYS_CLEAR = (from, to) -> true;
}
