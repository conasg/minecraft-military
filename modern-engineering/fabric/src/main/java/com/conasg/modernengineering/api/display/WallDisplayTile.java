package com.conasg.modernengineering.api.display;

import net.minecraft.core.BlockPos;

/**
 * Contract for any {@code BlockEntity} participating in an auto-merging multi-block wall display
 * ({@code 1×1} up to {@code 6×4}) managed by {@link WallDisplayMultiblock}.
 */
public interface WallDisplayTile {

    boolean isMaster();

    BlockPos masterPos();

    int displayWidth();

    int displayHeight();

    boolean isIsolated();

    void setIsolated(boolean isolated);

    void assignMultiblock(BlockPos masterPos, int width, int height);

    /**
     * Copies presentation/configuration state from {@code donor} when a multi-block display expands
     * or shifts its master tile. Default no-op.
     */
    default void inheritDisplayState(WallDisplayTile donor) {
    }
}
