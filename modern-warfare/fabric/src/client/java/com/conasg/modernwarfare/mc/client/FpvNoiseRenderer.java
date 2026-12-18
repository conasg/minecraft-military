package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Random;

/** Lazily creates and blits the full-screen analog snow texture used near FPV link loss. */
final class FpvNoiseRenderer {
    private static final int FRAME_COUNT = 4;
    private static final int FRAME_SIZE = 128;
    private static Identifier[] frames;

    private FpvNoiseRenderer() {
    }

    static void draw(GuiGraphicsExtractor graphics, int width, int height, float alpha) {
        Identifier frame = frames()[(int) (System.nanoTime() / 50_000_000L) % FRAME_COUNT];
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        int argb = (a << 24) | 0xFFFFFF;
        for (int x = 0; x < width; x += FRAME_SIZE) {
            for (int y = 0; y < height; y += FRAME_SIZE) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, frame, x, y, 0f, 0f,
                        FRAME_SIZE, FRAME_SIZE, FRAME_SIZE, FRAME_SIZE, argb);
            }
        }
    }

    private static Identifier[] frames() {
        Identifier[] cached = frames;
        if (cached != null) {
            return cached;
        }
        Random random = new Random(0x5747A71C);
        Identifier[] built = new Identifier[FRAME_COUNT];
        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            NativeImage image = new NativeImage(FRAME_SIZE, FRAME_SIZE, false);
            for (int y = 0; y < FRAME_SIZE; y++) {
                for (int x = 0; x < FRAME_SIZE; x++) {
                    int value = random.nextInt(256);
                    image.setPixelABGR(x, y, 0xFF000000 | (value << 16) | (value << 8) | value);
                }
            }
            String name = "fpv_noise_" + frame;
            Identifier id = ModernWarfare.id(name);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> name, image));
            built[frame] = id;
        }
        frames = built;
        return built;
    }
}
