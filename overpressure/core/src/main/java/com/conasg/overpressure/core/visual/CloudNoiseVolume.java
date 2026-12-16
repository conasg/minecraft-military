package com.conasg.overpressure.core.visual;

/**
 * Bakes a seamlessly tileable 3D pyroclastic noise volume for volumetric explosion clouds and
 * fireballs, packed as RGBA bytes:
 * <ul>
 *   <li><b>R</b> — Smooth pyroclastic billow FBM: convex, rounded cauliflower domes built from
 *       soft-ridged Perlin FBM blended with smooth Worley domes (zero sharp Voronoi creases).</li>
 *   <li><b>G, B, A</b> — True 3D divergence-free <b>Curl Noise</b>
 *       ({@code curl(psi) = (dPsiZ/dy - dPsiY/dz, dPsiX/dz - dPsiZ/dx, dPsiY/dx - dPsiX/dy)},
 *       Bridson 2007), encoded symmetrically around {@code 128 = 0.0}. Used for volume-preserving
 *       domain warping that folds cloud and fireball edges into coherent fluid eddies and wisps
 *       instead of shredding them into disconnected noise bits.</li>
 * </ul>
 * Voxel order is x fastest, then y, then z: {@code index = ((z * n + y) * n + x) * 4}.
 * Every octave's lattice period divides the tile size, so both the billow scalar and the discrete
 * curl field wrap across all three axes with zero seam and zero discrete divergence.
 */
public final class CloudNoiseVolume {

    public static final int CHANNELS = 4;

    private CloudNoiseVolume() {}

    /**
     * @param size voxels per axis; must be a positive multiple of 32 so every octave tiles cleanly
     * @param seed deterministic hash seed
     */
    public static byte[] bake(int size, long seed) {
        if (size <= 0 || size % 32 != 0) {
            throw new IllegalArgumentException("size must be a positive multiple of 32: " + size);
        }
        int n = size;
        int voxels = n * n * n;
        int s = (int) (seed ^ (seed >>> 32));

        // 1. Scalar pyroclastic billow field (R) + 3-component smooth Perlin vector potential psi
        float[] billow = new float[voxels];
        float[] psiX = new float[voxels];
        float[] psiY = new float[voxels];
        float[] psiZ = new float[voxels];

        float invN = 1.0f / n;
        for (int z = 0; z < n; z++) {
            float fz = z * invN;
            int zOff = z * n * n;
            for (int y = 0; y < n; y++) {
                float fy = y * invN;
                int zyOff = zOff + y * n;
                for (int x = 0; x < n; x++) {
                    float fx = x * invN;
                    int idx = zyOff + x;

                    // Smooth rounded pyroclastic billows: soft-abs Perlin inverted gives plump, convex
                    // billowing domes with soft valleys and zero cellular Voronoi edges.
                    float b4 = smoothBillow(perlin(fx, fy, fz, 4, s + 11));
                    float b8 = smoothBillow(perlin(fx, fy, fz, 8, s + 23));
                    float b16 = smoothBillow(perlin(fx, fy, fz, 16, s + 37));
                    // Blend in a gentle low-frequency Worley pillow so big lobes read as buoyant puffs
                    float w4 = smoothPillow(worley(fx, fy, fz, 4, s + 53));
                    float bFbm = b4 * 0.56f + b8 * 0.29f + b16 * 0.15f;
                    billow[idx] = bFbm * 0.72f + w4 * 0.28f;

                    // 3-component smooth Perlin vector potential (periods 4 + 8 + 16) for curl noise
                    psiX[idx] = potentialFbm(fx, fy, fz, s + 101);
                    psiY[idx] = potentialFbm(fx, fy, fz, s + 211);
                    psiZ[idx] = potentialFbm(fx, fy, fz, s + 307);
                }
            }
        }

        // 2. Periodic central-difference curl: discrete divergence div(curl(psi)) == 0 identically!
        float[] curlX = new float[voxels];
        float[] curlY = new float[voxels];
        float[] curlZ = new float[voxels];
        float maxCurlAbs = 1e-6f;
        int mask = n - 1;
        boolean pow2 = (n & mask) == 0;

        for (int z = 0; z < n; z++) {
            int zm = pow2 ? ((z - 1) & mask) : Math.floorMod(z - 1, n);
            int zp = pow2 ? ((z + 1) & mask) : Math.floorMod(z + 1, n);
            int zOff = z * n * n;
            int zmOff = zm * n * n;
            int zpOff = zp * n * n;
            for (int y = 0; y < n; y++) {
                int ym = pow2 ? ((y - 1) & mask) : Math.floorMod(y - 1, n);
                int yp = pow2 ? ((y + 1) & mask) : Math.floorMod(y + 1, n);
                int yOff = y * n;
                int ymOff = ym * n;
                int ypOff = yp * n;
                for (int x = 0; x < n; x++) {
                    int xm = pow2 ? ((x - 1) & mask) : Math.floorMod(x - 1, n);
                    int xp = pow2 ? ((x + 1) & mask) : Math.floorMod(x + 1, n);
                    int idx = zOff + yOff + x;

                    float dPsiZ_dy = psiZ[zOff + ypOff + x] - psiZ[zOff + ymOff + x];
                    float dPsiY_dz = psiY[zpOff + yOff + x] - psiY[zmOff + yOff + x];
                    float dPsiX_dz = psiX[zpOff + yOff + x] - psiX[zmOff + yOff + x];
                    float dPsiZ_dx = psiZ[zOff + yOff + xp] - psiZ[zOff + yOff + xm];
                    float dPsiY_dx = psiY[zOff + yOff + xp] - psiY[zOff + yOff + xm];
                    float dPsiX_dy = psiX[zOff + ypOff + x] - psiX[zOff + ymOff + x];

                    float cx = dPsiZ_dy - dPsiY_dz;
                    float cy = dPsiX_dz - dPsiZ_dx;
                    float cz = dPsiY_dx - dPsiX_dy;
                    curlX[idx] = cx;
                    curlY[idx] = cy;
                    curlZ[idx] = cz;

                    float a = Math.max(Math.abs(cx), Math.max(Math.abs(cy), Math.abs(cz)));
                    if (a > maxCurlAbs) {
                        maxCurlAbs = a;
                    }
                }
            }
        }

        // 3. Pack RGBA: R normalized to [0..255], GBA normalized symmetrically around 128 (0.0)
        //    using one shared isotropic scale so curl preserves divergence-freeness after unpacking!
        float bLo = Float.MAX_VALUE;
        float bHi = -Float.MAX_VALUE;
        for (float f : billow) {
            if (f < bLo) bLo = f;
            if (f > bHi) bHi = f;
        }
        float invB = bHi > bLo ? 1.0f / (bHi - bLo) : 0.0f;
        float curlScale = 127.0f / maxCurlAbs;

        byte[] out = new byte[voxels * CHANNELS];
        for (int i = 0; i < voxels; i++) {
            int o = i * CHANNELS;
            out[o] = clampByte(Math.round((billow[i] - bLo) * invB * 255.0f));
            out[o + 1] = clampByte(Math.round(128.0f + curlX[i] * curlScale));
            out[o + 2] = clampByte(Math.round(128.0f + curlY[i] * curlScale));
            out[o + 3] = clampByte(Math.round(128.0f + curlZ[i] * curlScale));
        }
        return out;
    }

    /** Smooth C-infinity convex billow: rounds the valley of 1 - |p| so there are no sharp creases. */
    private static float smoothBillow(float p) {
        float softAbs = (float) Math.sqrt(p * p + 0.025f);
        return Math.max(0.0f, 1.0f - softAbs * 1.15f);
    }

    /** Smooth rounded dome from Worley F1 distance (zero sharp cellular ridges). */
    private static float smoothPillow(float d) {
        float t = Math.max(0.0f, 1.0f - d * d);
        return t * t;
    }

    private static float potentialFbm(float fx, float fy, float fz, int seed) {
        // 3 smooth octaves: coarse eddies (4) + mid curls (8) + wispy tendrils (16).
        // Weight decays faster than 1/f so the curl (derivative ~ f * amp) stays balanced across scales!
        return perlin(fx, fy, fz, 4, seed) * 0.68f
                + perlin(fx, fy, fz, 8, seed + 17) * 0.24f
                + perlin(fx, fy, fz, 16, seed + 31) * 0.08f;
    }

    /** Tileable Worley F1 distance (normalised to cell size, clamped to [0,1]). */
    static float worley(float fx, float fy, float fz, int cells, int seed) {
        float px = fx * cells;
        float py = fy * cells;
        float pz = fz * cells;
        int ix = (int) Math.floor(px);
        int iy = (int) Math.floor(py);
        int iz = (int) Math.floor(pz);
        float best = Float.MAX_VALUE;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int cx = ix + dx;
                    int cy = iy + dy;
                    int cz = iz + dz;
                    int wx = Math.floorMod(cx, cells);
                    int wy = Math.floorMod(cy, cells);
                    int wz = Math.floorMod(cz, cells);
                    int h = hash(wx, wy, wz, seed);
                    float ox = cx + unit(h);
                    float oy = cy + unit(h * 0x27d4eb2d + 0x165667b1);
                    float oz = cz + unit(h * 0x85ebca6b + 0x2545F491);
                    float ddx = ox - px;
                    float ddy = oy - py;
                    float ddz = oz - pz;
                    float d2 = ddx * ddx + ddy * ddy + ddz * ddz;
                    if (d2 < best) {
                        best = d2;
                    }
                }
            }
        }
        return Math.min(1.0f, (float) Math.sqrt(best));
    }

    /** Tileable 3D gradient (Perlin) noise in roughly [-1, 1]. */
    static float perlin(float fx, float fy, float fz, int period, int seed) {
        float px = fx * period;
        float py = fy * period;
        float pz = fz * period;
        int ix = (int) Math.floor(px);
        int iy = (int) Math.floor(py);
        int iz = (int) Math.floor(pz);
        float rx = px - ix;
        float ry = py - iy;
        float rz = pz - iz;
        float ux = fade(rx);
        float uy = fade(ry);
        float uz = fade(rz);

        float n000 = grad(ix, iy, iz, period, seed, rx, ry, rz);
        float n100 = grad(ix + 1, iy, iz, period, seed, rx - 1, ry, rz);
        float n010 = grad(ix, iy + 1, iz, period, seed, rx, ry - 1, rz);
        float n110 = grad(ix + 1, iy + 1, iz, period, seed, rx - 1, ry - 1, rz);
        float n001 = grad(ix, iy, iz + 1, period, seed, rx, ry, rz - 1);
        float n101 = grad(ix + 1, iy, iz + 1, period, seed, rx - 1, ry, rz - 1);
        float n011 = grad(ix, iy + 1, iz + 1, period, seed, rx, ry - 1, rz - 1);
        float n111 = grad(ix + 1, iy + 1, iz + 1, period, seed, rx - 1, ry - 1, rz - 1);

        float x00 = lerp(n000, n100, ux);
        float x10 = lerp(n010, n110, ux);
        float x01 = lerp(n001, n101, ux);
        float x11 = lerp(n011, n111, ux);
        return lerp(lerp(x00, x10, uy), lerp(x01, x11, uy), uz);
    }

    private static float grad(int ix, int iy, int iz, int period, int seed, float dx, float dy, float dz) {
        int h = hash(Math.floorMod(ix, period), Math.floorMod(iy, period), Math.floorMod(iz, period), seed) & 15;
        return switch (h) {
            case 0, 12 -> dx + dy;
            case 1, 13 -> -dx + dy;
            case 2 -> dx - dy;
            case 3 -> -dx - dy;
            case 4 -> dx + dz;
            case 5 -> -dx + dz;
            case 6 -> dx - dz;
            case 7 -> -dx - dz;
            case 8 -> dy + dz;
            case 9, 14 -> -dy + dz;
            case 10 -> dy - dz;
            default -> -dy - dz;
        };
    }

    private static int hash(int x, int y, int z, int seed) {
        int h = seed ^ 0x9E3779B9;
        h ^= x * 0x8DA6B343;
        h = Integer.rotateLeft(h, 13) * 0x5BD1E995;
        h ^= y * 0xD8163841;
        h = Integer.rotateLeft(h, 15) * 0x1B873593;
        h ^= z * 0xCB1AB31F;
        h ^= h >>> 16;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        h ^= h >>> 16;
        return h;
    }

    private static float unit(int h) {
        return ((h >>> 8) & 0xFFFF) / 65536.0f;
    }

    private static float fade(float t) {
        return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static byte clampByte(int v) {
        return (byte) Math.max(0, Math.min(255, v));
    }
}
