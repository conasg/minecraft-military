package com.conasg.modernwarfare.mc.client.vehicle;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;

/**
 * The land around a vehicle for the map in its cockpit, from what this computer has loaded. The squares lie still in the
 * world, so that the map can slide and turn over them.
 *
 * @param west    the first square along each row, counted in squares from the middle of the world
 * @param north   the first row
 * @param colours a row at a time from the north west. 0 is land that is not loaded
 */
record GroundPicture(ClientLevel level, long taken, int west, int north, int[] colours) {

    /** Squares that the map shows along each side, and how many blocks each one stands for. */
    static final int SHOWN = 32;
    static final int BLOCKS = 5;
    /** Enough for the map's corners whichever way it is turned, and to move on a little before it has to be taken anew. */
    static final int CELLS = 54;
    private static final int SPARE = (CELLS - (int) Math.ceil(SHOWN * Math.sqrt(2))) / 2 - 1;
    private static final long REFRESH = 20;
    private static final long FORGET = 200;
    private static final double DIM = 0.55;

    private static final Map<Integer, GroundPicture> TAKEN = new HashMap<>();

    static GroundPicture around(ClientLevel level, int id, double x, double z) {
        int west = (int) Math.floor(x / BLOCKS) - CELLS / 2;
        int north = (int) Math.floor(z / BLOCKS) - CELLS / 2;
        long now = level.getGameTime();
        GroundPicture last = TAKEN.get(id);
        if (last == null || last.level != level || Math.abs(now - last.taken) >= REFRESH || Math.abs(west - last.west) > SPARE || Math.abs(north - last.north) > SPARE) {
            TAKEN.values().removeIf(p -> p.level != level || Math.abs(now - p.taken) > FORGET);
            last = new GroundPicture(level, now, west, north, look(level, west, north));
            TAKEN.put(id, last);
        }
        return last;
    }

    private static int[] look(ClientLevel level, int west, int north) {
        int[] colours = new int[CELLS * CELLS];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int[] above = new int[CELLS];
        for (int row = 0; row < CELLS; row++) {
            for (int i = 0; i < CELLS; i++) {
                int bx = (west + i) * BLOCKS + BLOCKS / 2;
                int bz = (north + row) * BLOCKS + BLOCKS / 2;
                if (level.hasChunk(bx >> 4, bz >> 4)) {
                    int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz) - 1;
                    at.set(bx, y, bz);
                    int step = row == 0 ? 0 : Integer.signum(y - above[i]);
                    colours[row * CELLS + i] = shade(level.getBlockState(at).getMapColor(level, at).col, DIM * (1 + 0.22 * step));
                    above[i] = y;
                }
            }
        }
        return colours;
    }

    private static int shade(int rgb, double by) {
        int r = (int) Math.min(255, (rgb >> 16 & 0xFF) * by);
        int g = (int) Math.min(255, (rgb >> 8 & 0xFF) * by);
        int b = (int) Math.min(255, (rgb & 0xFF) * by);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
