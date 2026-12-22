package com.conasg.modernwarfare.core.cctv;

/**
 * The motors of a camera that can pan, tilt and zoom. The operator either holds a direction, or picks a
 * spot and the camera turns to it. Turning slows down as the camera zooms in, so a distant subject stays
 * as easy to follow as a near one.
 */
public final class CameraDrive {

    /** Vertical field of view fully zoomed out, in degrees. */
    public static final double WIDE_FOV = 50.0;
    public static final double MAX_ZOOM = 10.0;
    /** Straight up would put the lens inside its own bracket. */
    public static final double HIGHEST_PITCH = -75.0;
    public static final double LOWEST_PITCH = 90.0;

    private static final double WIDE_RANGE = 96.0;
    private static final double LONGEST_RANGE = 256.0;

    private static final double PAN_SPEED = 70.0;
    private static final double TILT_SPEED = 45.0;
    /** Zooming all the way in takes about two seconds. */
    private static final double ZOOM_SPEED = 1.2;
    private static final double SEEK_SPEED = 130.0;
    private static final double SEEK_EASE = 6.0;
    private static final double SPIN_UP = 9.0;
    private static final double SLOWEST_SHARE = 0.10;
    private static final double STILL = 0.02;

    /**
     * Where a camera points.
     *
     * @param yaw   compass heading, 0 = south, 90 = west
     * @param pitch tilt, positive looking down
     * @param fov   vertical field of view
     */
    public record Aim(double yaw, double pitch, double fov) {

        public Aim {
            yaw = wrap(yaw);
            pitch = Math.clamp(pitch, HIGHEST_PITCH, LOWEST_PITCH);
            fov = Math.clamp(fov, WIDE_FOV / MAX_ZOOM, WIDE_FOV);
        }

        public double zoom() {
            return zoomOf(fov);
        }

        /** Part of the way to another aim, the short way round: none at 0, nearly all by 5. */
        public Aim easedTo(Aim to, double amount) {
            double part = 1.0 - Math.exp(-Math.max(0.0, amount));
            return new Aim(yaw + wrap(to.yaw - yaw) * part, pitch + (to.pitch - pitch) * part,
                    fov + (to.fov - fov) * part);
        }
    }

    private double panHeld;
    private double tiltHeld;
    private double zoomHeld;
    private double panRate;
    private double tiltRate;
    private double zoomRate;
    private boolean seeking;
    private double seekYaw;
    private double seekPitch;
    private double seekFov = Double.NaN;

    /** Magnification compared with fully zoomed out. */
    public static double zoomOf(double fov) {
        return WIDE_FOV / fov;
    }

    /** A narrower picture reaches further for the same amount of land. */
    public static double rangeAt(double fov) {
        double wide = acrossAngle(WIDE_FOV);
        return Math.min(LONGEST_RANGE, WIDE_RANGE * Math.sqrt(wide / acrossAngle(fov)));
    }

    private static double acrossAngle(double fov) {
        return 2.0 * Math.atan(Math.tan(Math.toRadians(fov) / 2.0) * ScreenGrid.PICTURE_ASPECT);
    }

    /**
     * Holds the controls over. Each is from -1 to 1 and stays until changed.
     *
     * @param pan  positive turns right
     * @param tilt positive looks down
     * @param zoom positive zooms in
     */
    public void hold(double pan, double tilt, double zoom) {
        panHeld = unit(pan);
        tiltHeld = unit(tilt);
        zoomHeld = unit(zoom);
        if (panHeld != 0.0 || tiltHeld != 0.0) {
            seeking = false;
        }
        if (zoomHeld != 0.0) {
            seekFov = Double.NaN;
        }
    }

    /** Turns to a direction and stops there. */
    public void seek(double yaw, double pitch) {
        if (Double.isFinite(yaw) && Double.isFinite(pitch)) {
            seeking = true;
            seekYaw = wrap(yaw);
            seekPitch = Math.clamp(pitch, HIGHEST_PITCH, LOWEST_PITCH);
        }
    }

    public void seekFov(double fov) {
        if (Double.isFinite(fov)) {
            seekFov = Math.clamp(fov, WIDE_FOV / MAX_ZOOM, WIDE_FOV);
        }
    }

    /** Where the camera points {@code dt} seconds after {@code from}. Equal to {@code from} at rest. */
    public Aim step(Aim from, double dt) {
        double share = Math.max(SLOWEST_SHARE, from.fov / WIDE_FOV);
        double spin = Math.min(1.0, dt * SPIN_UP);
        panRate = settle(panRate + (panHeld * PAN_SPEED * share - panRate) * spin, panHeld);
        tiltRate = settle(tiltRate + (tiltHeld * TILT_SPEED * share - tiltRate) * spin, tiltHeld);
        zoomRate = settle(zoomRate + (zoomHeld * ZOOM_SPEED - zoomRate) * spin, zoomHeld);

        double yaw = from.yaw + panRate * dt;
        double pitch = from.pitch + tiltRate * dt;
        double fov = from.fov * Math.exp(-zoomRate * dt);
        if (seeking) {
            double across = wrap(seekYaw - from.yaw);
            double down = seekPitch - from.pitch;
            double left = Math.hypot(across, down);
            double move = Math.min(SEEK_SPEED, left * SEEK_EASE) * dt;
            if (left <= STILL * share + 1e-4 || move >= left) {
                yaw = seekYaw;
                pitch = seekPitch;
                seeking = false;
            } else {
                yaw = from.yaw + across * move / left;
                pitch = from.pitch + down * move / left;
            }
        }
        if (!Double.isNaN(seekFov)) {
            double left = Math.log(seekFov / from.fov);
            if (Math.abs(left) < 0.004) {
                fov = seekFov;
                seekFov = Double.NaN;
            } else {
                fov = from.fov * Math.exp(left * Math.min(1.0, dt * SEEK_EASE * 1.5));
            }
        }
        return new Aim(yaw, pitch, fov);
    }

    private static double settle(double rate, double held) {
        return held == 0.0 && Math.abs(rate) < STILL ? 0.0 : rate;
    }

    private static double unit(double v) {
        return Double.isFinite(v) ? Math.clamp(v, -1.0, 1.0) : 0.0;
    }

    /** To -180 inclusive up to 180. */
    private static double wrap(double degrees) {
        double d = (degrees + 180.0) % 360.0;
        return (d < 0 ? d + 360.0 : d) - 180.0;
    }
}
