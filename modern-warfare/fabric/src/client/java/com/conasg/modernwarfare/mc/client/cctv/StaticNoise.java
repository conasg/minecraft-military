package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;

/**
 * The snow on a screen with no signal. One sheet of noise is made once; every few hundredths of a second
 * each cell shows a different part of it.
 */
public final class StaticNoise {

    private static final Identifier SHEET = ModernWarfare.id("dynamic/cctv_static");
    private static final int SIZE = 256;
    private static final int ACROSS = 112;
    private static final long CHANGE_MILLIS = 55L;

    private static boolean made;

    /** A part of the sheet, as fractions of it. */
    public record Patch(float u0, float v0, float u1, float v1) {
    }

    private StaticNoise() {
    }

    public static Identifier sheet() {
        if (!made) {
            made = true;
            NativeImage image = new NativeImage(SIZE, SIZE, false);
            RandomSource random = RandomSource.create(7);
            for (int y = 0; y < SIZE; y++) {
                int line = random.nextInt(34);
                for (int x = 0; x < SIZE; x++) {
                    double grain = random.nextDouble();
                    int shade = 14 + line + (int) (grain * grain * 175);
                    image.setPixel(x, y, 0xFF000000 | shade << 16 | shade << 8 | shade);
                }
            }
            Minecraft.getInstance().getTextureManager().register(SHEET,
                    new DynamicTexture(() -> "ModernWarfare CCTV Static", image));
        }
        return SHEET;
    }

    public static Patch patch(int cell, double cellAspect) {
        long step = System.currentTimeMillis() / CHANGE_MILLIS;
        RandomSource random = RandomSource.create(step * 31 + cell * 7919L);
        int down = Math.clamp(Math.round(ACROSS / cellAspect), 8, SIZE);
        int x = random.nextInt(SIZE - ACROSS + 1);
        int y = random.nextInt(SIZE - down + 1);
        return new Patch((float) x / SIZE, (float) y / SIZE, (float) (x + ACROSS) / SIZE, (float) (y + down) / SIZE);
    }
}
