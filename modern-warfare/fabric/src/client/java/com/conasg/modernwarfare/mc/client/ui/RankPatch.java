package com.conasg.modernwarfare.mc.client.ui;

import com.conasg.modernengineering.core.ui.PixelSurface;
import com.conasg.modernwarfare.core.team.TeamRank;

/** Draws the symbol of a rank on its upright patch, as it is worn on the chest. */
public final class RankPatch {
    public static final int WIDTH = TeamRank.SYMBOL_WIDTH + 2;
    public static final int HEIGHT = TeamRank.SYMBOL_HEIGHT + 2;

    private static final int CLOTH = 0xFF3B4431;
    private static final int THREAD = 0xFFF0E3AE;

    private RankPatch() {
    }

    public static void draw(PixelSurface c, int x, int y, TeamRank rank, int scale) {
        c.fillRect(x, y, WIDTH * scale, HEIGHT * scale, CLOTH);
        for (int row = 0; row < TeamRank.SYMBOL_HEIGHT; row++) {
            for (int col = 0; col < TeamRank.SYMBOL_WIDTH; col++) {
                if (rank.hasDot(col, row)) {
                    c.fillRect(x + (col + 1) * scale, y + (row + 1) * scale, scale, scale, THREAD);
                }
            }
        }
    }
}
