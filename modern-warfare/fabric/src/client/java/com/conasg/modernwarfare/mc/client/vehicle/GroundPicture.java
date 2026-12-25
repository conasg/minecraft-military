package com.conasg.modernwarfare.mc.client.vehicle;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;

/** A small map of the land around a vehicle, from what this computer has loaded. North is at the top, as on the tablet. */
final class GroundPicture {

    /** Squares along each side, and how many blocks each one stands for. */
    static final int CELLS = 32;
    static final int BLOCKS = 5;
    private static final long REFRESH = 20;
    private static final double DIM = 0.55;

    private static final int[] COLOURS = new int[CELLS * CELLS];
    private static int vehicle = -1;
    private static long taken;

    private GroundPicture() {
    }

    /** The colour of each square, a row at a time from the north west. 0 is land that is not loaded. */
    static int[] around(int id, double x, double z) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || (id == vehicle && Math.abs(level.getGameTime() - taken) < REFRESH)) {
            return COLOURS;
        }
        vehicle = id;
        taken = level.getGameTime();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int[] above = new int[CELLS];
        for (int row = 0; row < CELLS; row++) {
            for (int i = 0; i < CELLS; i++) {
                int bx = (int) Math.floor(x + (i - CELLS / 2.0 + 0.5) * BLOCKS);
                int bz = (int) Math.floor(z + (row - CELLS / 2.0 + 0.5) * BLOCKS);
                int colour = 0;
                if (level.hasChunk(bx >> 4, bz >> 4)) {
                    int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz) - 1;
                    at.set(bx, y, bz);
                    int step = row == 0 ? 0 : Integer.signum(y - above[i]);
                    colour = shade(level.getBlockState(at).getMapColor(level, at).col, DIM * (1 + 0.22 * step));
                    above[i] = y;
                }
                COLOURS[row * CELLS + i] = colour;
            }
        }
        return COLOURS;
    }

    private static int shade(int rgb, double by) {
        int r = (int) Math.min(255, (rgb >> 16 & 0xFF) * by);
        int g = (int) Math.min(255, (rgb >> 8 & 0xFF) * by);
        int b = (int) Math.min(255, (rgb & 0xFF) * by);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
