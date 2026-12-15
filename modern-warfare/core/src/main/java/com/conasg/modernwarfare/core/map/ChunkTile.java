package com.conasg.modernwarfare.core.map;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * Immutable 16&times;16 surface-only snapshot of a single Minecraft chunk for one team's recon map.
 *
 * <p>Stores only minimal tactical surface data: 256 {@code MapColor} IDs ({@code byte}) and 256
 * surface heights ({@code short}), plus the play-time tick when last surveyed. No cave data is
 * ever captured or transmitted.
 */
public final class ChunkTile {

    public static final int SIZE = 16;
    public static final int PIXELS = SIZE * SIZE;
    public static final long TICKS_PER_MINUTE = 1200L;

    private final int chunkX;
    private final int chunkZ;
    private final long surveyedAtTick;
    private final byte[] colorIds;
    private final short[] heights;

    public ChunkTile(int chunkX, int chunkZ, long surveyedAtTick, byte[] colorIds, short[] heights) {
        if (colorIds == null || colorIds.length != PIXELS) {
            throw new IllegalArgumentException("colorIds must have length " + PIXELS);
        }
        if (heights == null || heights.length != PIXELS) {
            throw new IllegalArgumentException("heights must have length " + PIXELS);
        }
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.surveyedAtTick = surveyedAtTick;
        this.colorIds = Arrays.copyOf(colorIds, PIXELS);
        this.heights = Arrays.copyOf(heights, PIXELS);
    }

    public int chunkX() {
        return chunkX;
    }

    public int chunkZ() {
        return chunkZ;
    }

    public long chunkKey() {
        return packChunkKey(chunkX, chunkZ);
    }

    public long surveyedAtTick() {
        return surveyedAtTick;
    }

    public int colorId(int dx, int dz) {
        return colorIds[(dz << 4) | dx] & 0xFF;
    }

    public short height(int dx, int dz) {
        return heights[(dz << 4) | dx];
    }

    public byte[] copyColorIds() {
        return Arrays.copyOf(colorIds, PIXELS);
    }

    public short[] copyHeights() {
        return Arrays.copyOf(heights, PIXELS);
    }

    /** Elapsed real-world play-time minutes since this chunk was last surveyed. */
    public long ageMinutes(long currentGameTick) {
        long delta = Math.max(0L, currentGameTick - surveyedAtTick);
        return delta / TICKS_PER_MINUTE;
    }

    /** Compact top-left chunk badge format: {@code "0"}, {@code "4m"}, {@code "35m"}, {@code "2h"}, {@code "1d"}. */
    public String formatAgeCompact(long currentGameTick) {
        return formatMinutesCompact(ageMinutes(currentGameTick));
    }

    public static String formatMinutesCompact(long mins) {
        if (mins <= 0L) {
            return "0";
        }
        if (mins < 60L) {
            return mins + "m";
        }
        long hours = mins / 60L;
        if (hours < 24L) {
            return hours + "h";
        }
        long days = Math.min(99L, hours / 24L);
        return days + "d";
    }

    public void writeTo(DataOutputStream out) throws IOException {
        out.writeInt(chunkX);
        out.writeInt(chunkZ);
        out.writeLong(surveyedAtTick);
        out.write(colorIds);
        for (int i = 0; i < PIXELS; i++) {
            out.writeShort(heights[i]);
        }
    }

    public static ChunkTile readFrom(DataInputStream in) throws IOException {
        int cx = in.readInt();
        int cz = in.readInt();
        long tick = in.readLong();
        byte[] colors = new byte[PIXELS];
        in.readFully(colors);
        short[] hs = new short[PIXELS];
        for (int i = 0; i < PIXELS; i++) {
            hs[i] = in.readShort();
        }
        return new ChunkTile(cx, cz, tick, colors, hs);
    }

    public static long packChunkKey(int cx, int cz) {
        return (((long) cx) << 32) | (cz & 0xFFFFFFFFL);
    }

    public static int unpackChunkX(long key) {
        return (int) (key >> 32);
    }

    public static int unpackChunkZ(long key) {
        return (int) key;
    }
}
