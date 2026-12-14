package com.conasg.acoustics.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure-Java {@code O(sectors)} directional slap-back echo solver.
 *
 * <p>Given an incoming acoustic event at any range (including {@code 1,000+} blocks away in
 * unloaded chunks) and the listener's cached {@link TerrainReflectorMap}, computes prioritized
 * spatialized cliff/ridge/canyon reflections with exact round-trip path delays ({@code 0.15s -> 3.5s}),
 * darkened low-pass cutoffs, and angular diversity so reflections surround the listener naturally.
 */
public final class SlapBackSolver {

    /** Minimum extra round-trip delay (seconds) for an echo to separate perceptually as a slap-back. */
    public static final double MIN_EXTRA_DELAY_SEC = 0.15;

    /** Maximum extra round-trip delay (seconds) tracked for outdoor terrain slap-back echoes. */
    public static final double MAX_EXTRA_DELAY_SEC = 3.50;

    /** Minimum angular separation (degrees) between selected reflection taps around the listener. */
    public static final double MIN_ANGULAR_SEPARATION_DEG = 35.0;

    /** Minimum reflection gain worth allocating a voice for. */
    private static final double MIN_TAP_GAIN = 0.04;

    private SlapBackSolver() {}

    /**
     * Solves up to {@code maxTaps} prioritized directional slap-back reflections for {@code event}
     * heard at {@code (listenerX, listenerY, listenerZ)}.
     */
    public static List<ReflectionTap> solve(
            AcousticEventSpec event,
            double listenerX,
            double listenerY,
            double listenerZ,
            TerrainReflectorMap map,
            int maxTaps) {

        if (maxTaps <= 0 || map == null || map.reflectors().isEmpty()) {
            return List.of();
        }

        double sx = event.x();
        double sy = event.y();
        double sz = event.z();

        double dDirect = Math.max(1.0, event.distanceTo(listenerX, listenerY, listenerZ));
        double directCutoffHz = AcousticPhysics.atmosphericCutoffHz(dDirect);

        List<ReflectionTap> candidates = new ArrayList<>();

        for (TerrainReflectorMap.Reflector r : map.reflectors()) {
            double rx = r.x();
            double ry = r.y();
            double rz = r.z();

            double dSrcToR = dist3(sx, sy, sz, rx, ry, rz);
            double dRToL = dist3(rx, ry, rz, listenerX, listenerY, listenerZ);
            if (dSrcToR < 1.0 || dRToL < 1.0) {
                continue;
            }

            double totalPath = dSrcToR + dRToL;
            double extraPath = totalPath - dDirect;
            double extraDelaySec = extraPath / AcousticPhysics.SPEED_OF_SOUND;
            if (extraDelaySec < MIN_EXTRA_DELAY_SEC || extraDelaySec > MAX_EXTRA_DELAY_SEC) {
                continue;
            }

            // Unit direction vectors from the reflector face to the source and to the listener
            double toSx = (sx - rx) / dSrcToR;
            double toSy = (sy - ry) / dSrcToR;
            double toSz = (sz - rz) / dSrcToR;

            double toLx = (listenerX - rx) / dRToL;
            double toLy = (listenerY - ry) / dRToL;
            double toLz = (listenerZ - rz) / dRToL;

            double dotIn = r.normalX() * toSx + r.normalY() * toSy + r.normalZ() * toSz;
            double dotOut = r.normalX() * toLx + r.normalY() * toLy + r.normalZ() * toLz;

            // Only faces illuminated by the incoming wavefront and facing the listener can slap back
            if (dotIn <= 0.08 || dotOut <= 0.15) {
                continue;
            }

            // Back-scatter geometry: a cliff behind the listener facing the incoming blast gets max energy
            double facingFactor = 0.30 * dotOut + 0.70 * (dotIn * dotOut);
            double prominenceFactor = clamp(r.prominence() / 16.0, 0.35, 1.0);
            double pathSpreadFactor = (dDirect + 18.0) / (totalPath + 18.0);
            double subtenseFactor = 1.0 / (1.0 + dRToL / 145.0);
            double extraAirAtten = Math.pow(10.0, -AcousticPhysics.broadbandAirLossDb(extraPath) / 20.0);

            double gain = clamp(
                    r.reflectivity()
                            * prominenceFactor
                            * facingFactor
                            * pathSpreadFactor
                            * subtenseFactor
                            * extraAirAtten
                            * 1.35,
                    0.0,
                    0.85);

            if (gain < MIN_TAP_GAIN) {
                continue;
            }

            // Reflections are strictly darker than the direct arrival (longer path + surface absorption)
            double pathAirCutoff = AcousticPhysics.atmosphericCutoffHz(totalPath);
            double surfaceDarken = 0.42 + 0.38 * r.reflectivity();
            double cutoffHz = clamp(
                    Math.min(directCutoffHz * 0.85, pathAirCutoff * surfaceDarken),
                    AcousticPhysics.MIN_CUTOFF_HZ,
                    AcousticPhysics.MAX_CUTOFF_HZ * 0.65);

            // Compass bearing from listener to reflector: 0 deg = North (-Z), 90 deg = East (+X)
            double bearingDeg = (Math.toDegrees(Math.atan2(rx - listenerX, -(rz - listenerZ))) + 360.0) % 360.0;

            // Favor strong, well-separated slap-back echoes
            double delaySweetSpot = (extraDelaySec >= 0.25 && extraDelaySec <= 1.8) ? 1.15 : 0.95;
            double score = gain * delaySweetSpot * (0.7 + 0.3 * dotIn);

            candidates.add(new ReflectionTap(
                    rx, ry, rz,
                    extraDelaySec,
                    totalPath,
                    gain,
                    cutoffHz,
                    bearingDeg,
                    score));
        }

        if (candidates.isEmpty()) {
            return List.of();
        }

        candidates.sort(Comparator.comparingDouble(ReflectionTap::score).reversed());

        List<ReflectionTap> selected = new ArrayList<>(Math.min(maxTaps, candidates.size()));
        for (ReflectionTap candidate : candidates) {
            if (selected.size() >= maxTaps) {
                break;
            }
            if (isAngularlyDistinct(candidate, selected)) {
                selected.add(candidate);
            }
        }
        return selected;
    }

    private static boolean isAngularlyDistinct(ReflectionTap candidate, List<ReflectionTap> chosen) {
        for (ReflectionTap existing : chosen) {
            double diff = Math.abs(candidate.bearingDeg() - existing.bearingDeg());
            if (diff > 180.0) {
                diff = 360.0 - diff;
            }
            if (diff < MIN_ANGULAR_SEPARATION_DEG) {
                return false;
            }
        }
        return true;
    }

    private static double dist3(double x0, double y0, double z0, double x1, double y1, double z1) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
