package com.conasg.modernwarfare.core.cctv;

/**
 * How a screen is split into cells, and which part of a picture fills a cell of a different shape.
 * Positions are fractions of the whole, from the top left.
 */
public record ScreenGrid(int columns, int rows) {

    /** Shape of the pictures cameras take. */
    public static final double PICTURE_ASPECT = 16.0 / 9.0;

    public record Area(double x0, double y0, double x1, double y1) {
    }

    /** The split that crops pictures least on a screen of this shape. */
    public static ScreenGrid of(int cells, double screenAspect) {
        ScreenGrid best = new ScreenGrid(cells, 1);
        double bestMisfit = Double.MAX_VALUE;
        for (int columns = 1; columns <= cells; columns++) {
            if (cells % columns == 0) {
                int rows = cells / columns;
                double misfit = Math.abs(Math.log(screenAspect * rows / columns / PICTURE_ASPECT));
                if (misfit < bestMisfit - 1e-9) {
                    bestMisfit = misfit;
                    best = new ScreenGrid(columns, rows);
                }
            }
        }
        return best;
    }

    /** Cells run left to right, then down. */
    public Area cell(int index) {
        int column = index % columns;
        int row = index / columns;
        return new Area((double) column / columns, (double) row / rows,
                (column + 1.0) / columns, (row + 1.0) / rows);
    }

    /** The cell at a point, or -1 outside the screen. */
    public int cellAt(double x, double y) {
        if (x < 0 || x >= 1 || y < 0 || y >= 1) {
            return -1;
        }
        int row = (int) (y * rows);
        int column = (int) (x * columns);
        return row * columns + column;
    }

    /** The middle part of a picture that fills a cell without stretching. */
    public static Area crop(double cellAspect) {
        if (cellAspect >= PICTURE_ASPECT) {
            double cut = (1.0 - PICTURE_ASPECT / cellAspect) / 2.0;
            return new Area(0, cut, 1, 1 - cut);
        }
        double cut = (1.0 - cellAspect / PICTURE_ASPECT) / 2.0;
        return new Area(cut, 0, 1 - cut, 1);
    }
}
