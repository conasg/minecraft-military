package com.conasg.modernengineering.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Extension hook allowing external mods (such as Modern Warfare's electronic warfare Jammer) to jam
 * Modern Engineering wireless radio &amp; SATCOM transceivers within their jamming zone.
 */
@FunctionalInterface
public interface JammingSource {

    /** Returns {@code true} if wireless radio links passing through or terminating at {@code pos} are jammed. */
    boolean isJammed(ServerLevel level, BlockPos pos);

    /**
     * Continuous jamming intensity in {@code [0.0, 1.0]} at {@code pos} (0 = clear, 1 = point-blank).
     * SATCOM links resist intensities up to {@code 0.70} while suffering signal degradation; standard
     * RF links drop at any non-zero jamming intensity.
     */
    default double jammingIntensity(ServerLevel level, BlockPos pos) {
        return isJammed(level, pos) ? 1.0 : 0.0;
    }
}
