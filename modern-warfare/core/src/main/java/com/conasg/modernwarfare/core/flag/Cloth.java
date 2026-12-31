package com.conasg.modernwarfare.core.flag;

/**
 * The shape of a piece of cloth in the wind at one moment: waves that run away from where it is fastened. It never
 * stretches along the way they run, however it bends.
 *
 * <p>Places are x along it, y upwards and z to the side, from its upper corner at the pole. Row 0 is the top, column 0 is
 * the side at the pole.
 */
public final class Cloth {
    private static final double WAVES = 1.25;
    /** How fast waves run along it, in blocks a second. */
    private static final double RUN = 1.35;
    /** How far a flag droops without any wind. */
    private static final double DROOP = 1.25;

    private final int columns;
    private final int rows;
    private final float[] places;
    private final float[] normals;

    private Cloth(int columns, int rows) {
        this.columns = columns;
        this.rows = rows;
        this.places = new float[(columns + 1) * (rows + 1) * 3];
        this.normals = new float[places.length];
    }

    /** How far it bends to and fro: hardly in fair weather, and wildly in a thunderstorm. */
    private static double swing(double strength) {
        return 0.05 + 0.75 * strength * strength * strength;
    }

    /**
     * A flag that is fastened to its pole along one side, and flies toward +x.
     *
     * @param seconds a clock that runs faster the more haste the wind has
     */
    public static Cloth flying(double wide, double tall, int columns, int rows, double strength, double seconds, double shift) {
        Cloth cloth = new Cloth(columns, rows);
        double k = Math.TAU * WAVES / wide;
        double w = k * RUN;
        double slack = 1 - strength;
        double droop = DROOP * Math.pow(slack, 2.6);
        double swing = swing(strength);
        double step = wide / columns;
        for (int row = 0; row <= rows; row++) {
            double x = 0;
            double y = -tall * row / rows;
            double z = 0;
            double late = shift - 0.7 * row / rows;
            cloth.put(0, row, x, y, z);
            for (int column = 1; column <= columns; column++) {
                double s = (column - 0.5) * step;
                double out = Math.sqrt(s / wide);
                double turn = swing * out * (Math.sin(k * s - w * seconds + late) + 0.32 * Math.sin(1.9 * k * s - 1.63 * w * seconds + 2 * late));
                double down = droop * (0.75 + 0.25 * out) + 0.06 * out * Math.sin(w * seconds * 0.41 + late);
                x += Math.cos(down) * Math.cos(turn) * step;
                y -= Math.sin(down) * step;
                z += Math.cos(down) * Math.sin(turn) * step;
                cloth.put(column, row, x, y, z);
            }
        }
        cloth.findNormals();
        return cloth;
    }

    /** A banner that hangs from its upper edge. It only ever swings away from what is behind it, toward +z. */
    public static Cloth hanging(double wide, double tall, int rows, double strength, double seconds, double shift) {
        Cloth cloth = new Cloth(1, rows);
        double k = Math.TAU * 0.8 / tall;
        double w = k * RUN * 0.6;
        double swing = 0.75 * swing(strength);
        double step = tall / rows;
        double y = 0;
        double z = 0;
        cloth.put(0, 0, 0, 0, 0);
        cloth.put(1, 0, wide, 0, 0);
        for (int row = 1; row <= rows; row++) {
            double s = (row - 0.5) * step;
            double out = swing * (0.55 + 0.45 * Math.sin(k * s - w * seconds + shift)) * Math.sqrt(s / tall);
            y -= Math.cos(out) * step;
            z += Math.sin(out) * step;
            cloth.put(0, row, 0, y, z);
            cloth.put(1, row, wide, y, z);
        }
        cloth.findNormals();
        return cloth;
    }

    public int columns() {
        return columns;
    }

    public int rows() {
        return rows;
    }

    public float x(int column, int row) {
        return places[at(column, row)];
    }

    public float y(int column, int row) {
        return places[at(column, row) + 1];
    }

    public float z(int column, int row) {
        return places[at(column, row) + 2];
    }

    /** Which way the front of the cloth looks there: x, y or z of it. The front is toward +z while it lies flat. */
    public float normal(int column, int row, int axis) {
        return normals[at(column, row) + axis];
    }

    private int at(int column, int row) {
        return (row * (columns + 1) + column) * 3;
    }

    private void put(int column, int row, double x, double y, double z) {
        int at = at(column, row);
        places[at] = (float) x;
        places[at + 1] = (float) y;
        places[at + 2] = (float) z;
    }

    private void findNormals() {
        for (int row = 0; row <= rows; row++) {
            for (int column = 0; column <= columns; column++) {
                int left = at(Math.max(0, column - 1), row);
                int right = at(Math.min(columns, column + 1), row);
                int above = at(column, Math.max(0, row - 1));
                int below = at(column, Math.min(rows, row + 1));
                float ax = places[right] - places[left];
                float ay = places[right + 1] - places[left + 1];
                float az = places[right + 2] - places[left + 2];
                float bx = places[above] - places[below];
                float by = places[above + 1] - places[below + 1];
                float bz = places[above + 2] - places[below + 2];
                float x = ay * bz - az * by;
                float y = az * bx - ax * bz;
                float z = ax * by - ay * bx;
                float length = Math.max(1e-6f, (float) Math.sqrt(x * x + y * y + z * z));
                int at = at(column, row);
                normals[at] = x / length;
                normals[at + 1] = y / length;
                normals[at + 2] = z / length;
            }
        }
    }
}
