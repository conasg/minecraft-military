package com.conasg.modernwarfare.core.emblem;

/**
 * Which part of somebody's picture becomes their flag or symbol. They move and zoom it with the mouse.
 *
 * @param x where in the picture the middle is, 0 to 1
 */
public record Framing(Picture source, EmblemKind kind, double zoom, double x, double y) {
    private static final double CLOSEST = 16;
    private static final double PER_NOTCH = 1.12;

    public Framing {
        zoom = Math.clamp(zoom, whole(source, kind), CLOSEST);
        double step = source.step(kind, zoom);
        x = within(x, step * kind.width() / source.width());
        y = within(y, step * kind.height() / source.height());
    }

    /** Keeps the edge of the picture out of sight, or all of the picture in sight if it does not fill the flag. */
    private static double within(double middle, double shown) {
        double low = Math.min(shown / 2, 1 - shown / 2);
        return Math.clamp(middle, low, 1 - low);
    }

    /** A flag starts out filled, a symbol with nothing cut off. */
    public static Framing of(Picture source, EmblemKind kind) {
        return new Framing(source, kind, kind == EmblemKind.FLAG ? 1 : whole(source, kind), 0.5, 0.5);
    }

    /** How far out one has to zoom to see all of it. */
    private static double whole(Picture source, EmblemKind kind) {
        double across = (double) source.width() / kind.width();
        double down = (double) source.height() / kind.height();
        return Math.min(across, down) / Math.max(across, down);
    }

    /** Pulled along by so many dots of the flag. */
    public Framing moved(double across, double down) {
        double step = source.step(kind, zoom);
        return new Framing(source, kind, zoom, x - across * step / source.width(), y - down * step / source.height());
    }

    /** What is at the given place, in dots of the flag, stays there. */
    public Framing zoomed(double notches, double atX, double atY) {
        double closer = new Framing(source, kind, zoom * Math.pow(PER_NOTCH, notches), x, y).zoom;
        double change = source.step(kind, zoom) - source.step(kind, closer);
        return new Framing(source, kind, closer, x + (atX - kind.width() / 2.0) * change / source.width(),
                y + (atY - kind.height() / 2.0) * change / source.height());
    }

    public Picture picture() {
        return source.fit(kind, zoom, x, y);
    }
}
