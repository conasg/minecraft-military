package com.conasg.modernwarfare.core.emblem;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Coloured dots, row by row from the top, each {@code 0xAARRGGBB}. Nothing else of a player's picture ever leaves their
 * computer: no file, no name, and nothing hidden in it.
 */
public record Picture(int width, int height, int[] dots) {

    public Picture {
        if (width <= 0 || height <= 0 || dots.length != width * height) {
            throw new IllegalArgumentException(width + "x" + height + " is not " + dots.length);
        }
    }

    /**
     * Cuts out a part with the shape of a flag or symbol and shrinks it, each dot being the mean of what it covers.
     *
     * @param zoom 1 shows as much as fills it, more goes closer, and less leaves an edge around the picture
     * @param x    where in the picture the middle is, 0 to 1
     */
    public Picture fit(EmblemKind kind, double zoom, double x, double y) {
        double step = step(kind, zoom);
        double left = x * width - step * kind.width() / 2;
        double top = y * height - step * kind.height() / 2;
        int[] out = new int[kind.dots()];
        for (int row = 0; row < kind.height(); row++) {
            for (int col = 0; col < kind.width(); col++) {
                out[row * kind.width() + col] = settle(kind, mean(left + col * step, top + row * step, step));
            }
        }
        return new Picture(kind.width(), kind.height(), out);
    }

    /** How many of its own dots lie under one dot of the flag or symbol. */
    public double step(EmblemKind kind, double zoom) {
        return Math.min((double) width / kind.width(), (double) height / kind.height()) / zoom;
    }

    /** The same picture so many dots wide. */
    public Picture scaled(int wide) {
        double step = (double) width / wide;
        int tall = Math.max(1, (int) Math.round(height / step));
        int[] out = new int[wide * tall];
        for (int i = 0; i < out.length; i++) {
            int row = i / wide;
            out[i] = mean(i % wide * step, row * step, step);
        }
        return new Picture(wide, tall, out);
    }

    private int mean(double left, double top, double size) {
        double alpha = 0;
        double red = 0;
        double green = 0;
        double blue = 0;
        for (int y = Math.max(0, (int) Math.floor(top)); y < Math.min(height, top + size); y++) {
            double tall = Math.min(y + 1, top + size) - Math.max(y, top);
            for (int x = Math.max(0, (int) Math.floor(left)); x < Math.min(width, left + size); x++) {
                int dot = dots[y * width + x];
                double part = tall * (Math.min(x + 1, left + size) - Math.max(x, left)) * (dot >>> 24) / 255;
                alpha += part;
                red += part * (dot >> 16 & 0xFF);
                green += part * (dot >> 8 & 0xFF);
                blue += part * (dot & 0xFF);
            }
        }
        if (alpha <= 0) {
            return 0;
        }
        return (int) Math.round(Math.min(1, alpha / (size * size)) * 255) << 24
                | (int) Math.round(red / alpha) << 16 | (int) Math.round(green / alpha) << 8 | (int) Math.round(blue / alpha);
    }

    /** A flag has white where the picture had nothing. A dot of a symbol is either there or not, so it has a clean edge. */
    private static int settle(EmblemKind kind, int dot) {
        int alpha = dot >>> 24;
        if (kind == EmblemKind.SYMBOL) {
            return alpha < 128 ? 0 : dot | 0xFF000000;
        }
        int out = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            out = out << 8 | (((dot >> shift & 0xFF) * alpha + 255 * (255 - alpha)) / 255);
        }
        return out;
    }

    public byte[] toBytes() {
        ByteBuffer out = ByteBuffer.allocate(dots.length * 4);
        out.asIntBuffer().put(dots);
        return out.array();
    }

    /**
     * What somebody sent, made safe to show: never of another size, and settled like one made here.
     *
     * @return null if that is no picture of this kind
     */
    public static Picture of(EmblemKind kind, byte[] bytes) {
        if (bytes == null || bytes.length != kind.bytes()) {
            return null;
        }
        int[] dots = new int[kind.dots()];
        ByteBuffer.wrap(bytes).asIntBuffer().get(dots);
        for (int i = 0; i < dots.length; i++) {
            dots[i] = settle(kind, dots[i]);
        }
        return new Picture(kind.width(), kind.height(), dots);
    }

    /** The same for the same picture, on every computer. */
    public String fingerprint() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(toBytes()), 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // Every Java has it
        }
    }
}
