package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.visual.CloudNoiseVolume;
import com.conasg.overpressure.mc.Overpressure;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.concurrent.CompletableFuture;

/**
 * Generates crisp, stylized procedural textures on client startup so Overpressure renders organic,
 * modern Minecraft-appropriate clouds and glows with zero external asset fragility:
 * <ul>
 *   <li>{@link #CLOUD_PUFF}: multi-lobe FBM billowing cloud puff with soft feathered edges and
 *       subtle top-lit stylized shading (neither blocky nor photorealistic).</li>
 *   <li>{@link #RADIAL_GLOW}: smooth Gaussian incandescent core + corona for fireballs, thermite heads,
 *       and sky flashes.</li>
 * </ul>
 */
public final class BlastTextures {

    public static final Identifier CLOUD_PUFF = Overpressure.id("dynamic/cloud_puff");
    public static final Identifier RADIAL_GLOW = Overpressure.id("dynamic/radial_glow");

    /** Voxels per axis of the tileable cloud/fireball noise volume (see {@link CloudNoiseVolume}). */
    public static final int NOISE_SIZE = 64;
    /** Slice tile edge in the atlas: 64 voxels + 1-texel wrapped gutter each side for seamless bilinear. */
    public static final int NOISE_TILE = NOISE_SIZE + 2;
    /** Slices laid out as an 8x8 grid. */
    public static final int NOISE_GRID = 8;
    public static final int NOISE_ATLAS = NOISE_TILE * NOISE_GRID; // 528
    private static final long NOISE_SEED = 0x0E9_C10D_5EEDL;

    private static boolean registered = false;
    private static volatile CompletableFuture<int[]> noiseAtlasBake;

    private BlastTextures() {}

    /**
     * Starts baking and tile-packing the 64^3 noise volume off-thread on client startup so the
     * very first detonation only copies ready-packed pixels to the GPU with zero CPU hitch.
     */
    public static void prewarmNoise() {
        if (noiseAtlasBake == null) {
            noiseAtlasBake = CompletableFuture.supplyAsync(() -> {
                byte[] vol = CloudNoiseVolume.bake(NOISE_SIZE, NOISE_SEED);
                int n = NOISE_SIZE;
                int[] packed = new int[NOISE_ATLAS * NOISE_ATLAS];
                for (int z = 0; z < n; z++) {
                    int tileX = (z % NOISE_GRID) * NOISE_TILE;
                    int tileY = (z / NOISE_GRID) * NOISE_TILE;
                    for (int j = 0; j < NOISE_TILE; j++) {
                        int y = Math.floorMod(j - 1, n);
                        int rowOff = (tileY + j) * NOISE_ATLAS + tileX;
                        for (int i = 0; i < NOISE_TILE; i++) {
                            int x = Math.floorMod(i - 1, n);
                            int idx = ((z * n + y) * n + x) * CloudNoiseVolume.CHANNELS;
                            int r = vol[idx] & 0xFF;
                            int g = vol[idx + 1] & 0xFF;
                            int b = vol[idx + 2] & 0xFF;
                            int a = vol[idx + 3] & 0xFF;
                            packed[rowOff + i] = packAbgr(a, r, g, b);
                        }
                    }
                }
                return packed;
            });
        }
    }

    /**
     * Copies the pre-packed 528x528 2D noise slice atlas into a {@link NativeImage}. Each 66x66 tile
     * carries a wrapped 1-texel gutter so hardware bilinear filtering stays seamless at tile borders;
     * {@code blast.fsh} reconstructs trilinear filtering by blending adjacent Z slices.
     */
    public static NativeImage buildNoiseAtlas() {
        prewarmNoise();
        int[] packed = noiseAtlasBake.join();
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, NOISE_ATLAS, NOISE_ATLAS, false);
        for (int y = 0; y < NOISE_ATLAS; y++) {
            int rowOff = y * NOISE_ATLAS;
            for (int x = 0; x < NOISE_ATLAS; x++) {
                img.setPixel(x, y, packed[rowOff + x]);
            }
        }
        return img;
    }

    public static void ensureRegistered() {
        if (registered) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getTextureManager() == null) {
            return;
        }
        registered = true;
        mc.getTextureManager().register(CLOUD_PUFF, new DynamicTexture(() -> "overpressure_cloud_puff", buildCloudPuff(128)));
        mc.getTextureManager().register(RADIAL_GLOW, new DynamicTexture(() -> "overpressure_radial_glow", buildRadialGlow(128)));
    }

    private static NativeImage buildCloudPuff(int size) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, size, size, false);
        float half = size * 0.5f;

        // 7 overlapping organic billow lobes arranged around the center for a crisp painterly silhouette
        float[][] lobes = {
                {0.00f,  0.02f, 0.54f},
                {-0.26f,  0.10f, 0.36f},
                { 0.25f,  0.12f, 0.35f},
                {-0.18f, -0.20f, 0.34f},
                { 0.20f, -0.18f, 0.36f},
                { 0.02f,  0.26f, 0.34f},
                {-0.04f, -0.26f, 0.30f}
        };

        for (int y = 0; y < size; y++) {
            float ny = (y + 0.5f - half) / half; // -1 (top) .. +1 (bottom)
            for (int x = 0; x < size; x++) {
                float nx = (x + 0.5f - half) / half;

                float density = 0.0f;
                for (float[] lobe : lobes) {
                    float dx = nx - lobe[0];
                    float dy = ny - lobe[1];
                    float d = (float) Math.sqrt(dx * dx + dy * dy) / lobe[2];
                    float contrib = Math.max(0.0f, 1.0f - d * d);
                    density = Math.max(density, contrib * contrib);
                }

                // Subtle FBM organic edge breakup
                float noise = fbm(nx * 3.8f + 1.7f, ny * 3.8f + 4.3f);
                float shaped = clamp01((density - 0.06f) * 1.35f + (noise - 0.5f) * 0.28f);

                // Smooth outer circular vignette so quad borders NEVER clip visibly
                float r = (float) Math.sqrt(nx * nx + ny * ny);
                float edgeMask = 1.0f - smoothstep(0.68f, 0.98f, r);
                float alpha = clamp01(shaped * edgeMask);

                // Softly stylized top-down billow shading (bright top crown, deeper warm underside)
                float topLight = clamp01(0.80f - ny * 0.22f + (noise - 0.5f) * 0.14f + density * 0.10f);
                // Gentle posterized softness (keeps modern stylized Minecraft feel)
                float shade = 0.65f * topLight + 0.35f * (Math.round(topLight * 5.0f) / 5.0f);

                int c = Math.max(0, Math.min(255, Math.round(shade * 255.0f)));
                int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0f)));
                img.setPixel(x, y, packAbgr(a, c, c, c));
            }
        }
        return img;
    }

    private static NativeImage buildRadialGlow(int size) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, size, size, false);
        float half = size * 0.5f;
        for (int y = 0; y < size; y++) {
            float ny = (y + 0.5f - half) / half;
            for (int x = 0; x < size; x++) {
                float nx = (x + 0.5f - half) / half;
                float r = (float) Math.sqrt(nx * nx + ny * ny);
                float core = (float) Math.exp(-r * r * 6.5f);
                float halo = (float) Math.exp(-r * r * 2.2f) * 0.45f;
                float mask = 1.0f - smoothstep(0.75f, 1.0f, r);
                float alpha = clamp01((core + halo) * mask);

                int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0f)));
                img.setPixel(x, y, packAbgr(a, 255, 255, 255));
            }
        }
        return img;
    }

    private static float fbm(float x, float y) {
        float sum = 0.0f;
        float amp = 0.5f;
        float freq = 1.0f;
        for (int i = 0; i < 3; i++) {
            sum += amp * valueNoise(x * freq, y * freq);
            freq *= 2.05f;
            amp *= 0.5f;
        }
        return sum;
    }

    private static float valueNoise(float x, float y) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        float fx = x - ix;
        float fy = y - iy;
        float ux = fx * fx * (3.0f - 2.0f * fx);
        float uy = fy * fy * (3.0f - 2.0f * fy);

        float a = hash(ix, iy);
        float b = hash(ix + 1, iy);
        float c = hash(ix, iy + 1);
        float d = hash(ix + 1, iy + 1);
        return lerp(lerp(a, b, ux), lerp(c, d, ux), uy);
    }

    private static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0f;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3.0f - 2.0f * t);
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    /** NativeImage pixel order in MC 26.3 is ARGB (setPixel expects ARGB int). */
    private static int packAbgr(int a, int r, int g, int b) {
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }
}
