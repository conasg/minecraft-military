package com.conasg.modernwarfare.core.emblem;

/**
 * A flag hung up by the side that is else at its pole: turned a quarter, so that this side is on top. A banner is longer
 * than a flag. A design is painted on to that length, and a picture keeps its shape, with its two ends going on from there.
 */
public final class BannerCloth {
    public static final int WIDTH = 48;
    public static final int HEIGHT = 96;

    /** The same cloth while the flag still lies on its long side. */
    private static final int LONG = HEIGHT;
    private static final int SHORT = WIDTH;

    private BannerCloth() {
    }

    public static Picture of(Emblem.Design design) {
        return turned(design.design().paint(design.colours().stream().mapToInt(Integer::intValue).toArray(),
                LONG, SHORT, (double) LONG / SHORT));
    }

    public static Picture of(Picture flag) {
        Picture small = flag.scaled(flag.width() * SHORT / flag.height());
        int[] dots = new int[LONG * SHORT];
        int before = (LONG - small.width()) / 2;
        for (int row = 0; row < SHORT; row++) {
            for (int col = 0; col < LONG; col++) {
                int from = Math.clamp(col - before, 0, small.width() - 1);
                dots[row * LONG + col] = small.dots()[row * small.width() + from];
            }
        }
        return turned(new Picture(LONG, SHORT, dots));
    }

    /** Its left side goes to the top, and its top to the right. */
    private static Picture turned(Picture lying) {
        int[] dots = new int[WIDTH * HEIGHT];
        for (int row = 0; row < HEIGHT; row++) {
            for (int col = 0; col < WIDTH; col++) {
                dots[row * WIDTH + col] = lying.dots()[(SHORT - 1 - col) * LONG + row];
            }
        }
        return new Picture(WIDTH, HEIGHT, dots);
    }
}
