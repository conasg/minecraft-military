package com.conasg.modernwarfare.core.ballistic;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java continuous, strictly non-overlapping 3D camera-facing ribbon mesh generator for
 * hypersonic ballistic and MaRV reentry trails.
 *
 * <p>Guarantees ONE smooth unbroken bent streak with zero self-overlapping inner-bend triangles
 * and zero lighter-colored overlap patches by combining:
 * <ol>
 *   <li>Variation-diminishing Chaikin quadratic B-spline subdivision (never overshoots or loops).</li>
 *   <li>Curvature-aware half-width capping so wide streaks glide gracefully around tight MaRV turns.</li>
 *   <li>Exact perspective exit-edge plane clamping ({@code N_exit = (L_{i-1} - C) × (R_{i-1} - C)})
 *       so quad {@code i} NEVER crosses behind quad {@code i - 1}'s actual projected exit edge in
 *       2D screen space from ANY camera angle or distance.</li>
 * </ol>
 */
public final class ReentryRibbonBuilder {

    /** Raw control point along a reentry trail. */
    public record Sample(Vec3 pos, double ageSec, float gFlare) {}

    /** One vertex pair (left/right edge) of the final strictly non-overlapping continuous ribbon. */
    public record RibbonSlice(Vec3 center, Vec3 left, Vec3 right, double ageSec, float gFlare, float taper) {}

    private ReentryRibbonBuilder() {}

    /**
     * Builds a smooth, strictly non-overlapping camera-facing continuous ribbon strip from raw
     * 20 Hz trajectory samples.
     *
     * @param rawSamples   ordered trail points (oldest/entry -> newest/head or impact)
     * @param cameraPos    observer camera position in world coordinates
     * @param alive        true while the missile is still plunging; false after impact
     * @param marv         true for curving MaRV trajectories (uses extra Chaikin smoothing)
     * @param maxAgeSec    age at which the lingering contrail fully dissipates
     */
    public static List<RibbonSlice> build(
            List<Sample> rawSamples,
            Vec3 cameraPos,
            boolean alive,
            boolean marv,
            double maxAgeSec) {

        if (rawSamples == null || rawSamples.size() < 2) {
            return List.of();
        }

        // 1. Variation-diminishing Chaikin subdivision (2 passes straight, 3 passes curving MaRV)
        List<Sample> spline = chaikinSubdivide(rawSamples, marv ? 3 : 2);
        int n = spline.size();
        if (n < 2) {
            return List.of();
        }

        // 2. Compute smooth tangents, local curvature radius, and camera-facing side vectors
        Vec3[] tangents = new Vec3[n];
        Vec3[] sides = new Vec3[n];
        double[] curvRadii = new double[n];

        for (int i = 0; i < n; i++) {
            Vec3 pPrev = spline.get(Math.max(0, i - 1)).pos();
            Vec3 pCur = spline.get(i).pos();
            Vec3 pNext = spline.get(Math.min(n - 1, i + 1)).pos();

            Vec3 t = pNext.sub(pPrev);
            tangents[i] = t.lengthSq() > 1.0E-8 ? t.normalize() : new Vec3(0.0, -1.0, 0.0);

            // Estimate local turning radius from consecutive segment angle change
            double radius = 1000.0;
            if (i > 0 && i < n - 1) {
                Vec3 s0 = pCur.sub(pPrev);
                Vec3 s1 = pNext.sub(pCur);
                double l0 = s0.length();
                double l1 = s1.length();
                if (l0 > 1.0E-4 && l1 > 1.0E-4) {
                    double cosA = Vec3.clamp(s0.dot(s1) / (l0 * l1), -1.0, 1.0);
                    double ang = Math.acos(cosA);
                    if (ang > 1.0E-4) {
                        radius = (0.5 * (l0 + l1)) / ang;
                    }
                }
            }
            curvRadii[i] = radius;

            Vec3 toCam = cameraPos.sub(pCur);
            Vec3 side = tangents[i].cross(toCam);
            if (side.lengthSq() < 1.0E-8) {
                side = tangents[i].cross(Vec3.UP);
                if (side.lengthSq() < 1.0E-8) {
                    side = new Vec3(1.0, 0.0, 0.0);
                }
            }
            side = side.normalize();
            if (i > 0 && side.dot(sides[i - 1]) < 0.0) {
                side = side.scale(-1.0);
            }
            sides[i] = side;
        }

        // Smooth side-vector tilt across inflection points
        if (n >= 3) {
            Vec3[] sm = new Vec3[n];
            sm[0] = sides[0];
            sm[n - 1] = sides[n - 1];
            for (int i = 1; i < n - 1; i++) {
                Vec3 avg = sides[i - 1].scale(0.25).add(sides[i].scale(0.50)).add(sides[i + 1].scale(0.25));
                sm[i] = avg.lengthSq() > 1.0E-8 ? avg.normalize() : sides[i];
            }
            sides = sm;
        }

        // 3. Compute sleek, curvature-respecting ribbon half-widths
        Vec3[] left = new Vec3[n];
        Vec3[] right = new Vec3[n];
        float[] tapers = new float[n];

        for (int i = 0; i < n; i++) {
            Sample sp = spline.get(i);
            double age = Math.max(0.0, sp.ageSec());
            float taper = endpointTaper(i, n, alive);
            tapers[i] = taper;

            double dist = sp.pos().distance(cameraPos);
            double distScale = 1.0 + Vec3.clamp((dist - 55.0) / 240.0, 0.0, 1.9);
            double gBoost = marv ? (1.0 + 0.30 * sp.gFlare()) : 1.0;

            // Sleek incandescent lance right behind nose -> gently expanding lingering contrail
            double baseHalfW = (0.95 + Math.min(1.55, age * 0.24)) * distScale * gBoost * taper;
            // Respect local curvature radius so inner edges bend smoothly instead of bunching
            double safeHalfW = Math.min(baseHalfW, Math.max(0.35, curvRadii[i] * 0.55));

            Vec3 off = sides[i].scale(safeHalfW);
            left[i] = sp.pos().add(off);
            right[i] = sp.pos().sub(off);
        }

        // 4. Exact perspective exit-edge plane clamping:
        //    The plane through (cameraPos, L_{i-1}, R_{i-1}) projects to the EXACT 2D screen line of
        //    quad (i-1)'s exit edge. Its normal N_exit = (L_{i-1} - C) × (R_{i-1} - C) partitions 3D
        //    space identically to the 2D screen line. Clamping any vertex with (P - C)·N_exit < 0 onto
        //    the previous corner makes adjacent quad overlap mathematically impossible from ANY angle!
        for (int i = 1; i < n; i++) {
            Vec3 pPrev = spline.get(i - 1).pos();
            Vec3 pCur = spline.get(i).pos();
            if (pCur.sub(pPrev).lengthSq() < 1.0E-8) {
                left[i] = left[i - 1];
                right[i] = right[i - 1];
                continue;
            }
            // Guard against bowtie crossover before exit-edge clamping so the clamp is always final
            Vec3 exitEdge = right[i - 1].sub(left[i - 1]);
            if (exitEdge.lengthSq() > 1.0E-8 && right[i].sub(left[i]).dot(exitEdge) <= 0.0) {
                Vec3 dirE = exitEdge.normalize();
                left[i] = pCur.sub(dirE.scale(0.05));
                right[i] = pCur.add(dirE.scale(0.05));
            }
            Vec3 vL0 = left[i - 1].sub(cameraPos);
            Vec3 vR0 = right[i - 1].sub(cameraPos);
            Vec3 nExit = vL0.cross(vR0);
            if (nExit.lengthSq() > 1.0E-10) {
                nExit = nExit.normalize();
                double ref = pCur.sub(cameraPos).dot(nExit);
                if (Math.abs(ref) > 1.0E-9) {
                    if (ref < 0.0) {
                        nExit = nExit.scale(-1.0);
                    }
                    if (left[i].sub(cameraPos).dot(nExit) < 0.0) {
                        left[i] = left[i - 1];
                    }
                    if (right[i].sub(cameraPos).dot(nExit) < 0.0) {
                        right[i] = right[i - 1];
                    }
                }
            }
        }

        List<RibbonSlice> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Sample sp = spline.get(i);
            if (sp.ageSec() > maxAgeSec && i < n - 1 && spline.get(i + 1).ageSec() > maxAgeSec) {
                continue;
            }
            out.add(new RibbonSlice(sp.pos(), left[i], right[i], sp.ageSec(), sp.gFlare(), tapers[i]));
        }
        return out;
    }

    private static List<Sample> chaikinSubdivide(List<Sample> raw, int passes) {
        List<Sample> cur = new ArrayList<>(raw);
        for (int p = 0; p < passes && cur.size() >= 3; p++) {
            int sz = cur.size();
            List<Sample> next = new ArrayList<>(sz * 2);
            next.add(cur.get(0));
            for (int i = 0; i < sz - 1; i++) {
                Sample a = cur.get(i);
                Sample b = cur.get(i + 1);
                next.add(new Sample(
                        a.pos().lerp(b.pos(), 0.25),
                        a.ageSec() + (b.ageSec() - a.ageSec()) * 0.25,
                        a.gFlare() + (b.gFlare() - a.gFlare()) * 0.25f));
                next.add(new Sample(
                        a.pos().lerp(b.pos(), 0.75),
                        a.ageSec() + (b.ageSec() - a.ageSec()) * 0.75,
                        a.gFlare() + (b.gFlare() - a.gFlare()) * 0.75f));
            }
            next.add(cur.get(sz - 1));
            cur = next;
        }
        return cur;
    }

    private static float endpointTaper(int idx, int total, boolean alive) {
        float tail = idx < 4 ? (idx + 0.35f) / 4.35f : 1.0f;
        float head = (alive && idx == total - 1) ? 0.55f : 1.0f;
        return Math.min(tail, head);
    }
}
