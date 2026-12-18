package com.conasg.acoustics.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Listener-centric polar heightmap cache of real nearby terrain reflectors (cliffs, ridges,
 * canyon walls, hills, and tall structures) scanned strictly within already-loaded chunks.
 *
 * <p>Updating only when the listener moves significantly (e.g. {@code > 8} blocks) or every ~20
 * ticks keeps scanning cost negligible, while allowing {@link SlapBackSolver} to compute
 * directional reflections for arbitrarily distant sounds ({@code 1,000+} blocks away in unloaded
 * chunks) in {@code O(sectors)} microseconds.
 */
public final class TerrainReflectorMap {

    /** Number of polar azimuth sectors around the listener (11.25 degree resolution). */
    public static final int DEFAULT_SECTORS = 32;

    /** Radial sampling rings in blocks from the listener. */
    private static final double[] DEFAULT_RINGS = {
            26.0, 42.0, 62.0, 86.0, 114.0, 146.0, 182.0
    };

    /** Returns a copy of the default radial sampling rings (in blocks). */
    public static double[] defaultRings() {
        return DEFAULT_RINGS.clone();
    }

    /** Minimum elevation rise above listener ears (blocks) to count as a clear reflector. */
    private static final double MIN_PROMINENCE_BLOCKS = 4.0;

    /**
     * One detected terrain or structural reflector face in a polar sector around the listener.
     */
    public record Reflector(
            int sectorIndex,
            double x,
            double y,
            double z,
            double distance,
            double prominence,
            double normalX,
            double normalY,
            double normalZ,
            double reflectivity,
            double azimuthRad) {
    }

    private final double listenerX;
    private final double listenerY;
    private final double listenerZ;
    private final List<Reflector> reflectors;
    private final int loadedSamples;
    private final int skippedUnloadedSamples;

    private TerrainReflectorMap(
            double listenerX,
            double listenerY,
            double listenerZ,
            List<Reflector> reflectors,
            int loadedSamples,
            int skippedUnloadedSamples) {
        this.listenerX = listenerX;
        this.listenerY = listenerY;
        this.listenerZ = listenerZ;
        this.reflectors = Collections.unmodifiableList(reflectors);
        this.loadedSamples = loadedSamples;
        this.skippedUnloadedSamples = skippedUnloadedSamples;
    }

    /** Empty reflector map before the first listener scan. */
    public static TerrainReflectorMap empty() {
        return new TerrainReflectorMap(0.0, 0.0, 0.0, List.of(), 0, 0);
    }

    /**
     * Scans polar rings around {@code (listenerX, listenerY, listenerZ)} using the default
     * 32 sectors and prominence-based rock/terrain reflectivity.
     */
    public static TerrainReflectorMap scan(
            double listenerX, double listenerY, double listenerZ, HeightQuery heightQuery) {
        return scan(listenerX, listenerY, listenerZ, heightQuery, null, DEFAULT_SECTORS, DEFAULT_RINGS);
    }

    /**
     * Scans polar rings around the listener strictly inside loaded chunks. Any ray that hits
     * {@link HeightQuery#UNLOADED} immediately stops advancing outward on that azimuth so unloaded
     * regions are never probed further and chunks are never forced to load.
     */
    public static TerrainReflectorMap scan(
            double listenerX,
            double listenerY,
            double listenerZ,
            HeightQuery heightQuery,
            HeightQuery.ReflectivityQuery reflectivityQuery,
            int sectorCount,
            double[] rings) {

        int sectors = Math.max(8, Math.min(64, sectorCount));
        List<Reflector> found = new ArrayList<>();
        int loaded = 0;
        int unloaded = 0;

        for (int s = 0; s < sectors; s++) {
            double azimuth = (2.0 * Math.PI * s) / sectors;
            double cosA = Math.cos(azimuth);
            double sinA = Math.sin(azimuth);

            Reflector bestInSector = null;
            double bestMetric = 0.0;
            double prevDist = 0.0;
            int prevH = HeightQuery.UNLOADED;

            for (double r : rings) {
                int sx = (int) Math.floor(listenerX + cosA * r);
                int sz = (int) Math.floor(listenerZ + sinA * r);
                int h = heightQuery.sampleHeight(sx, sz);
                if (h == HeightQuery.UNLOADED) {
                    unloaded++;
                    // Stop extending outward along this sector once we reach the unloaded boundary.
                    break;
                }
                loaded++;

                double rise = h - listenerY;
                double dr = Math.max(1.0, r - prevDist);
                double stepRise = (prevH == HeightQuery.UNLOADED) ? rise : (h - prevH);
                double slope = stepRise / dr;

                if (rise >= MIN_PROMINENCE_BLOCKS || (rise >= 3.5 && slope >= 0.32)) {
                    double steepness = Math.max(0.0, Math.min(1.0, Math.max(slope / 0.75, rise / 24.0)));
                    // Inward-facing normal pointing from the cliff/hill face back toward the listener
                    double ny = 0.30 * (1.0 - steepness) + 0.05;
                    double horizLen = Math.sqrt(Math.max(1e-6, 1.0 - ny * ny));
                    double nx = -cosA * horizLen;
                    double nz = -sinA * horizLen;

                    double bounceY = listenerY + Math.min(rise, Math.max(2.0, rise * 0.55));
                    double refl;
                    if (reflectivityQuery != null) {
                        refl = clamp(reflectivityQuery.sampleReflectivity(sx, (int) Math.floor(bounceY), sz), 0.15, 0.98);
                    } else {
                        // Sheer cliffs/walls default to stone-like reflectivity; gentle slopes lower
                        refl = 0.48 + 0.38 * steepness;
                    }

                    double metric = rise * refl * (0.65 + 0.35 * steepness) / (1.0 + r / 115.0);
                    if (metric > bestMetric) {
                        bestMetric = metric;
                        // Offset the reflection origin 2.5 blocks into open air along the inward cliff normal
                        // so third-party occlusion raytracers (e.g. Sound Physics Remastered) never see the
                        // slap-back voice buried inside solid cliff stone and self-occlude it to silence.
                        double openAirOffset = 2.5;
                        bestInSector = new Reflector(
                                s,
                                sx + 0.5 + nx * openAirOffset,
                                bounceY + ny * openAirOffset,
                                sz + 0.5 + nz * openAirOffset,
                                r,
                                rise,
                                nx,
                                ny,
                                nz,
                                refl,
                                azimuth);
                    }
                }

                prevDist = r;
                prevH = h;
            }

            if (bestInSector != null) {
                found.add(bestInSector);
            }
        }

        return new TerrainReflectorMap(listenerX, listenerY, listenerZ, found, loaded, unloaded);
    }

    /** Returns true if the listener moved more than {@code moveThresholdBlocks} since this scan. */
    public boolean needsRebuild(double x, double y, double z, double moveThresholdBlocks) {
        double dx = x - listenerX;
        double dy = y - listenerY;
        double dz = z - listenerZ;
        return dx * dx + dy * dy + dz * dz > moveThresholdBlocks * moveThresholdBlocks;
    }

    public double listenerX() {
        return listenerX;
    }

    public double listenerY() {
        return listenerY;
    }

    public double listenerZ() {
        return listenerZ;
    }

    public List<Reflector> reflectors() {
        return reflectors;
    }

    public int reflectorCount() {
        return reflectors.size();
    }

    public int loadedSamples() {
        return loadedSamples;
    }

    public int skippedUnloadedSamples() {
        return skippedUnloadedSamples;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
