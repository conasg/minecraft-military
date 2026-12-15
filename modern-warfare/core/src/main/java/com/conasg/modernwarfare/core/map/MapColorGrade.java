package com.conasg.modernwarfare.core.map;

/**
 * Tactical military color grading, north/south topographic slope relief, and 5-level mipmap builder
 * ({@code 16×16 → 8×8 → 4×4 → 2×2 → 1×1}) for fast CRT map rendering at any zoom level.
 */
public final class MapColorGrade {

    /** Unsurveyed fog-of-war fill color (matte dark slate). */
    public static final int FOG_BASE = 0xFF0E1411;
    public static final int FOG_HATCH = 0xFF131B17;

    /** Vanilla Minecraft MapColor IDs (0..61) -> approximate RGB24 base palette (zero MC imports). */
    private static final int[] MAP_COLOR_RGB = new int[64];

    static {
        MAP_COLOR_RGB[0]  = 0x000000; // NONE
        MAP_COLOR_RGB[1]  = 0x7FB238; // GRASS
        MAP_COLOR_RGB[2]  = 0xF7E9A3; // SAND
        MAP_COLOR_RGB[3]  = 0xC7C7C7; // WOOL
        MAP_COLOR_RGB[4]  = 0xFF0000; // FIRE
        MAP_COLOR_RGB[5]  = 0xA0A0FF; // ICE
        MAP_COLOR_RGB[6]  = 0xA7A7A7; // METAL
        MAP_COLOR_RGB[7]  = 0x007C00; // PLANT / FOREST
        MAP_COLOR_RGB[8]  = 0xFFFFFF; // SNOW
        MAP_COLOR_RGB[9]  = 0xA4A8B8; // CLAY
        MAP_COLOR_RGB[10] = 0x976D4D; // DIRT
        MAP_COLOR_RGB[11] = 0x707070; // STONE
        MAP_COLOR_RGB[12] = 0x4040FF; // WATER
        MAP_COLOR_RGB[13] = 0x8F7748; // WOOD
        MAP_COLOR_RGB[14] = 0xFFFCF5; // QUARTZ
        MAP_COLOR_RGB[15] = 0xD87F33; // COLOR_ORANGE
        MAP_COLOR_RGB[16] = 0xB24CD8; // COLOR_MAGENTA
        MAP_COLOR_RGB[17] = 0x6699D8; // COLOR_LIGHT_BLUE
        MAP_COLOR_RGB[18] = 0xE5E533; // COLOR_YELLOW
        MAP_COLOR_RGB[19] = 0x7FCC19; // COLOR_LIGHT_GREEN
        MAP_COLOR_RGB[20] = 0xF27FA5; // COLOR_PINK
        MAP_COLOR_RGB[21] = 0x4C4C4C; // COLOR_GRAY
        MAP_COLOR_RGB[22] = 0x999999; // COLOR_LIGHT_GRAY
        MAP_COLOR_RGB[23] = 0x4C7F99; // COLOR_CYAN
        MAP_COLOR_RGB[24] = 0x7F3FB2; // COLOR_PURPLE
        MAP_COLOR_RGB[25] = 0x334CB2; // COLOR_BLUE
        MAP_COLOR_RGB[26] = 0x664C33; // COLOR_BROWN
        MAP_COLOR_RGB[27] = 0x667F33; // COLOR_GREEN
        MAP_COLOR_RGB[28] = 0x993333; // COLOR_RED
        MAP_COLOR_RGB[29] = 0x191919; // COLOR_BLACK
        MAP_COLOR_RGB[30] = 0xFAEE4D; // GOLD
        MAP_COLOR_RGB[31] = 0x5CDBD5; // DIAMOND
        MAP_COLOR_RGB[32] = 0x4A80FF; // LAPIS
        MAP_COLOR_RGB[33] = 0x00D93A; // EMERALD
        MAP_COLOR_RGB[34] = 0x815631; // PODZOL
        MAP_COLOR_RGB[35] = 0x700200; // NETHER
        MAP_COLOR_RGB[36] = 0xD1B1A1; // TERRACOTTA_WHITE
        MAP_COLOR_RGB[37] = 0x9F5224; // TERRACOTTA_ORANGE
        MAP_COLOR_RGB[38] = 0x95576C; // TERRACOTTA_MAGENTA
        MAP_COLOR_RGB[39] = 0x706C8A; // TERRACOTTA_LIGHT_BLUE
        MAP_COLOR_RGB[40] = 0xBA8524; // TERRACOTTA_YELLOW
        MAP_COLOR_RGB[41] = 0x677535; // TERRACOTTA_LIGHT_GREEN
        MAP_COLOR_RGB[42] = 0xA04D4E; // TERRACOTTA_PINK
        MAP_COLOR_RGB[43] = 0x392923; // TERRACOTTA_GRAY
        MAP_COLOR_RGB[44] = 0x876B62; // TERRACOTTA_LIGHT_GRAY
        MAP_COLOR_RGB[45] = 0x575C5C; // TERRACOTTA_CYAN
        MAP_COLOR_RGB[46] = 0x7A4958; // TERRACOTTA_PURPLE
        MAP_COLOR_RGB[47] = 0x4C3E5C; // TERRACOTTA_BLUE
        MAP_COLOR_RGB[48] = 0x4C3223; // TERRACOTTA_BROWN
        MAP_COLOR_RGB[49] = 0x4C522A; // TERRACOTTA_GREEN
        MAP_COLOR_RGB[50] = 0x8E3C2E; // TERRACOTTA_RED
        MAP_COLOR_RGB[51] = 0x251610; // TERRACOTTA_BLACK
        MAP_COLOR_RGB[52] = 0xBD3031; // CRIMSON_NYLIUM
        MAP_COLOR_RGB[53] = 0x943F61; // CRIMSON_STEM
        MAP_COLOR_RGB[54] = 0x5C191D; // CRIMSON_HYPHAE
        MAP_COLOR_RGB[55] = 0x167E86; // WARPED_NYLIUM
        MAP_COLOR_RGB[56] = 0x3A8E8C; // WARPED_STEM
        MAP_COLOR_RGB[57] = 0x562C3E; // WARPED_HYPHAE
        MAP_COLOR_RGB[58] = 0x14B485; // WARPED_WART_BLOCK
        MAP_COLOR_RGB[59] = 0x646464; // DEEPSLATE
        MAP_COLOR_RGB[60] = 0xD8AF93; // RAW_IRON
        MAP_COLOR_RGB[61] = 0x7FA796; // GLOW_LICHEN
    }

    private MapColorGrade() {
    }

    /** Pre-rendered client mip pyramid for a single {@link ChunkTile}. */
    public record TileMips(
            long surveyedAtTick,
            boolean localUnsynced,
            int[] mip16, // 16x16
            int[] mip8,  // 8x8
            int[] mip4,  // 4x4
            int[] mip2,  // 2x2
            int mip1     // 1x1 average color
    ) {
        /** Samples the optimal mip level for a given screen pixel size of one chunk. */
        public int sample(int dx, int dz, double chunkPixelsOnScreen) {
            if (chunkPixelsOnScreen < 2.5) {
                return mip1;
            }
            if (chunkPixelsOnScreen < 5.0) {
                return mip2[((dz >> 3) << 1) | (dx >> 3)];
            }
            if (chunkPixelsOnScreen < 9.5) {
                return mip4[((dz >> 2) << 2) | (dx >> 2)];
            }
            if (chunkPixelsOnScreen < 17.0) {
                return mip8[((dz >> 1) << 3) | (dx >> 1)];
            }
            return mip16[(dz << 4) | dx];
        }
    }

    /** Builds tactical desaturated + slope-shaded pixel buffer and mip pyramid for {@code tile}. */
    public static TileMips buildMips(ChunkTile tile, boolean localUnsynced) {
        int[] m16 = new int[256];
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int cid = tile.colorId(dx, dz);
                int yHere = tile.height(dx, dz);
                int yNorth = dz > 0 ? tile.height(dx, dz - 1) : yHere;
                boolean water = (cid == 12);
                boolean shoreline = water && isAdjacentLand(tile, dx, dz);
                m16[(dz << 4) | dx] = gradePixel(cid, yHere, yNorth, water, shoreline, localUnsynced);
            }
        }
        int[] m8 = downsample(m16, 16);
        int[] m4 = downsample(m8, 8);
        int[] m2 = downsample(m4, 4);
        int m1 = downsample(m2, 2)[0];
        return new TileMips(tile.surveyedAtTick(), localUnsynced, m16, m8, m4, m2, m1);
    }

    public static int gradePixel(int colorId, int yHere, int yNorth,
                                 boolean water, boolean shoreline, boolean localUnsynced) {
        if (colorId <= 0 || colorId >= MAP_COLOR_RGB.length) {
            return 0xFF101814;
        }
        if (water) {
            return shoreline ? 0xFF1E3E48 : 0xFF11262E;
        }
        int rgb = MAP_COLOR_RGB[colorId];
        double r = ((rgb >> 16) & 255) / 255.0;
        double g = ((rgb >> 8) & 255) / 255.0;
        double b = (rgb & 255) / 255.0;

        // Desaturate ~55% toward luminance for clean military tactical readability
        double lum = 0.299 * r + 0.587 * g + 0.114 * b;
        double sat = 0.45;
        r = lum + (r - lum) * sat;
        g = lum + (g - lum) * sat;
        b = lum + (b - lum) * sat;

        // Darken & subtle cool-olive CRT shift so amber/red/cyan symbology pops cleanly
        double brightness = 0.50;
        // Subtle altitude tint (+10% on high ridges, -8% in deep valleys)
        double elevFactor = 1.0 + Math.max(-0.08, Math.min(0.14, (yHere - 64) / 520.0));
        // Gentle north/south slope relief (avoids harsh horizontal striping)
        int dy = yHere - yNorth;
        double slope = dy > 0 ? 1.13 : dy < 0 ? 0.87 : 1.0;

        double scale = brightness * elevFactor * slope;
        r = clamp01(r * scale * 0.92 + (localUnsynced ? 0.04 : 0.0));
        g = clamp01(g * scale * 1.06 + (localUnsynced ? 0.02 : 0.0));
        b = clamp01(b * scale * 0.94);

        int ri = (int) Math.round(r * 255.0);
        int gi = (int) Math.round(g * 255.0);
        int bi = (int) Math.round(b * 255.0);
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }

    private static boolean isAdjacentLand(ChunkTile tile, int dx, int dz) {
        if (dx > 0 && tile.colorId(dx - 1, dz) != 12) return true;
        if (dx < 15 && tile.colorId(dx + 1, dz) != 12) return true;
        if (dz > 0 && tile.colorId(dx, dz - 1) != 12) return true;
        return dz < 15 && tile.colorId(dx, dz + 1) != 12;
    }

    private static int[] downsample(int[] src, int srcSize) {
        int dstSize = srcSize >> 1;
        int[] dst = new int[dstSize * dstSize];
        for (int y = 0; y < dstSize; y++) {
            int sy = y << 1;
            for (int x = 0; x < dstSize; x++) {
                int sx = x << 1;
                int c0 = src[sy * srcSize + sx];
                int c1 = src[sy * srcSize + sx + 1];
                int c2 = src[(sy + 1) * srcSize + sx];
                int c3 = src[(sy + 1) * srcSize + sx + 1];
                int r = (((c0 >> 16) & 255) + ((c1 >> 16) & 255) + ((c2 >> 16) & 255) + ((c3 >> 16) & 255)) >> 2;
                int g = (((c0 >> 8) & 255) + ((c1 >> 8) & 255) + ((c2 >> 8) & 255) + ((c3 >> 8) & 255)) >> 2;
                int b = ((c0 & 255) + (c1 & 255) + (c2 & 255) + (c3 & 255)) >> 2;
                dst[y * dstSize + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return dst;
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
