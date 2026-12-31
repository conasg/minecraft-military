package com.conasg.modernwarfare.core.emblem;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static com.conasg.modernwarfare.core.emblem.EmblemKind.FLAG;
import static com.conasg.modernwarfare.core.emblem.EmblemKind.SYMBOL;

/**
 * Designs to choose from, each in three colours of the team's choice. All are made up: none is the flag of a country or the
 * marking of an air force, and none may be added that is.
 */
public enum EmblemDesign {
    ARROWHEAD(FLAG, "Arrowhead", (x, y) -> x < 0.1 - Math.abs(y) * 1.1 ? 2 : x < 0.45 - Math.abs(y) * 1.1 ? 3 : 1),
    PEAKS(FLAG, "Peaks", (x, y) -> {
        double near = -0.25 + 0.95 * Math.abs(x + 0.35);
        double far = 0.05 + 0.95 * Math.abs(x - 0.6);
        double top = Math.min(near, far);
        return y < top ? 1 : y < top + 0.28 + 0.07 * Math.signum(Math.sin(x * 16)) && y < 0.45 ? 3 : 2;
    }),
    BOLT(FLAG, "Bolt", (x, y) -> bolt(x * 1.15, y * 1.15) ? 3 : x < -y * 0.35 ? 1 : 2),
    COMPASS(FLAG, "Compass", (x, y) -> star(x, y, 0.82) ? 3
            : Math.abs(y) < 0.3 && Math.abs(x) + Math.abs(y) > 0.72 ? 2 : 1),
    WAVES(FLAG, "Waves", (x, y) -> {
        double band = (y + 0.09 * Math.sin(x * 4.2) + 1) * 3.5;
        return band < 2.6 ? 1 : (int) (band - 2.6) % 2 == 0 ? 2 : 3;
    }),
    SHIELD(FLAG, "Shield", (x, y) -> shield(x, y, 0.56) ? (Math.abs(y - Math.abs(x) * 0.7 + 0.12) < 0.13 ? 3 : 2)
            : shield(x, y, 0.68) ? 3 : 1),
    SLASH(FLAG, "Slash", (x, y) -> {
        double across = (x * 2 + y * 1.5) / 2.5;
        return Math.abs(across - 0.05) < 0.13 || Math.abs(across - 0.42) < 0.06 ? 3 : across < 0.05 ? 1 : 2;
    }),
    GATE(FLAG, "Gate", (x, y) -> {
        double diamond = Math.abs(x) + Math.abs(y);
        return diamond < 0.3 ? 3 : diamond > 0.46 && diamond < 0.72 ? 3 : Math.abs(x) > 0.95 ? 2 : 1;
    }),

    WINGS(SYMBOL, "Wings", (x, y) -> {
        double a = Math.abs(x);
        if (Math.hypot(x, y + 0.02) < 0.24) {
            return Math.hypot(x, y + 0.02) < 0.13 ? 3 : 1;
        }
        double top = -0.32 + 0.16 * a;
        double feather = (y - top) / 0.19;
        return a > 0.3 && a < 0.98 - 0.2 * Math.floor(feather) && feather >= 0 && feather < 3 && feather % 1 < 0.78 ? 2 : 0;
    }),
    DELTA(SYMBOL, "Delta", (x, y) -> {
        double edge = delta(x, y);
        return edge > 0.2 ? (edge > 0.36 ? 3 : 2) : edge > 0 ? 1 : 0;
    }),
    HEX_BOLT(SYMBOL, "Hexagon", (x, y) -> {
        double r = Math.max(Math.abs(y), Math.abs(x) * 0.866 + Math.abs(y) * 0.5);
        return bolt(x * 1.45, y * 1.45) && r < 0.68 ? 3 : r < 0.68 ? 1 : r < 0.84 ? 2 : 0;
    }),
    TALON(SYMBOL, "Talon", (x, y) -> {
        for (int i = -1; i <= 1; i++) {
            double middle = i * 0.5 + 0.22 * y - 0.18 * y * y;
            double wide = 0.17 * (1 - Math.pow((y + 0.1) / 0.95, 2));
            if (Math.abs(x - middle) < wide) {
                return i + 2;
            }
        }
        return 0;
    }),
    DART(SYMBOL, "Dart", (x, y) -> {
        double a = Math.abs(x);
        return y > -0.9 + a * 2.1 && y < 0.8 - a * 0.1 - Math.max(0, 0.3 - a) * 1.3 ? (a < 0.09 ? 3 : x < 0 ? 1 : 2) : 0;
    }),
    BEACON(SYMBOL, "Beacon", (x, y) -> {
        double diamond = Math.abs(x) + Math.abs(y);
        return star(x, y, 0.7) ? 3 : diamond < 0.8 ? 1 : diamond < 0.96 ? 2 : 0;
    }),
    CREST(SYMBOL, "Crest", (x, y) -> shield(x, y, 0.74) ? (Math.abs(Math.abs(x) - 0.28) < 0.09 ? 3 : 1) : shield(x, y, 0.88) ? 2 : 0),
    SWIFT(SYMBOL, "Swift", (x, y) -> {
        double a = Math.abs(x);
        boolean wing = y > -0.45 + 0.75 * a * a && y < -0.18 + 0.62 * a * a - 0.22 * a && a < 0.96;
        boolean body = a < 0.13 * (1 - Math.pow((y + 0.05) / 0.62, 2));
        boolean tail = y > 0.3 && y < 0.8 && Math.abs(a - (y - 0.3) * 0.5) < 0.06;
        return body ? 2 : wing ? 1 : tail ? 3 : 0;
    });

    /** Says which colour is where: 1 to 3, or 0 for none. A flag is 3 wide and 2 high, a symbol 2 by 2, with 0 in the middle. */
    @FunctionalInterface
    private interface Shape {
        int at(double x, double y);
    }

    private final EmblemKind kind;
    private final String title;
    private final Shape shape;

    EmblemDesign(EmblemKind kind, String title, Shape shape) {
        this.kind = kind;
        this.title = title;
        this.shape = shape;
    }

    public EmblemKind kind() {
        return kind;
    }

    public String title() {
        return title;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** @param colours three, each {@code 0xRRGGBB} */
    public Picture paint(int[] colours) {
        return paint(colours, kind.width(), kind.height(), (double) kind.width() / kind.height());
    }

    /** In another shape, that shows so much of it to each side of the middle. */
    Picture paint(int[] colours, int width, int height, double halfWide) {
        int[] dots = new int[width * height];
        double scale = halfWide * 2 / width;
        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                int colour = shape.at((col + 0.5 - width / 2.0) * scale, (row + 0.5 - height / 2.0) * scale);
                dots[row * width + col] = colour == 0 ? 0 : 0xFF000000 | colours[colour - 1];
            }
        }
        return new Picture(width, height, dots);
    }

    public static List<EmblemDesign> of(EmblemKind kind) {
        return Arrays.stream(values()).filter(design -> design.kind == kind).toList();
    }

    /** Null if there is none of that name. */
    public static EmblemDesign byId(String id) {
        return Arrays.stream(values()).filter(design -> design.id().equals(id)).findFirst().orElse(null);
    }

    private static boolean bolt(double x, double y) {
        double lean = x + y * 0.45;
        return (y > -0.85 && y < 0.12 && lean > -0.24 && lean < 0.2)
                || (y > -0.12 && y < 0.88 && lean < 0.34 - Math.max(0, y) * 0.3 && lean > 0.02);
    }

    /** With four points. */
    private static boolean star(double x, double y, double size) {
        return Math.sqrt(Math.abs(x)) + Math.sqrt(Math.abs(y)) < Math.sqrt(size);
    }

    private static boolean shield(double x, double y, double size) {
        double down = y / size;
        double wide = down < 0.1 ? 0.8 : 0.8 * Math.sqrt(Math.max(0, 1 - Math.pow((down - 0.1) / 0.95, 2)));
        return down > -0.95 && Math.abs(x) / size < wide;
    }

    /** How far inside a triangle that stands on its base. */
    private static double delta(double x, double y) {
        return Math.min(0.78 - y, (y + 0.95) * 0.48 - Math.abs(x) * 0.88);
    }
}
