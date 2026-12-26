package com.conasg.modernwarfare.core.map;

/**
 * Which way up a map lies. On the screen x goes to the right and y down, in the world x goes east and z south.
 *
 * @param degrees clockwise from north: the direction that is at the top
 */
public record MapTurn(double degrees, double cos, double sin) {

    public static final MapTurn NORTH_UP = up(0);

    /** The map with this direction at the top, in degrees clockwise from north. */
    public static MapTurn up(double degrees) {
        double turn = ((degrees % 360) + 360) % 360;
        // Quarter turns come out exact, so that straight lines stay straight
        if (turn % 90 == 0) {
            int quarter = (int) (turn / 90);
            return new MapTurn(turn, quarter == 0 ? 1 : quarter == 2 ? -1 : 0, quarter == 1 ? 1 : quarter == 3 ? -1 : 0);
        }
        return new MapTurn(turn, Math.cos(Math.toRadians(turn)), Math.sin(Math.toRadians(turn)));
    }

    /** The map with whatever somebody looks at on top. In the game an angle of 0 is south. */
    public static MapTurn ahead(double yaw) {
        return up(yaw + 180);
    }

    /** Whether north, east, south or west is exactly at the top. */
    public boolean isSquare() {
        return cos == 0 || sin == 0;
    }

    public double right(double dx, double dz) {
        return dx * cos + dz * sin;
    }

    public double down(double dx, double dz) {
        return dz * cos - dx * sin;
    }

    /** The way back: how far east something on the screen is. */
    public double east(double right, double down) {
        return right * cos - down * sin;
    }

    public double south(double right, double down) {
        return right * sin + down * cos;
    }
}
