package com.conasg.modernengineering.mc.client.display;

import com.conasg.modernengineering.core.ui.PixelSurface;
import com.mojang.blaze3d.platform.NativeImage;

/**
 * Minecraft {@link NativeImage}-backed extension of the pure-Java {@link PixelSurface} framebuffer
 * shared across all Modern Engineering and Modern Warfare displays (wall monitors, radar scopes,
 * handheld tactical radio/EUD tablet, minimap HUD, and machine LCDs).
 */
public final class CrtCanvas extends PixelSurface {

    private final NativeImage image;

    public CrtCanvas(NativeImage image) {
        super(image.getWidth(), image.getHeight());
        this.image = image;
    }

    public void flushToImage() {
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                image.setPixel(x, y, pixels[row + x]);
            }
        }
    }
}
