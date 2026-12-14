package com.conasg.modernengineering.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * High-speed Position-Based Dynamics (PBD) + Verlet cable solver using an O(1) lazy per-voxel
 * {@link VoxelCollider.SpatialCache}, velocity-preserving collision pushout (zero chaotic jiggle
 * when blocks are placed onto cables), bounded elastic detour relief with automatic retensioning
 * back to {@link CableState#nominalRestLength()} when obstructions are removed, and mid-span cutting.
 */
public final class CableSolver {

    private static final double GRAVITY = -14.0;
    private static final double TICK_DT = 0.05;
    private static final int SUBSTEPS = 4;
    private static final int CONSTRAINT_ITERS = 32;
    private static final double AIR_DRAG_PER_SUBSTEP = 0.985;
    private static final double OBSTRUCTED_DRAG_PER_SUBSTEP = 0.90;
    private static final double SETTLE_DRAG_PER_SUBSTEP = 0.80;
    private static final double MAX_TEMP_STRETCH_RATIO = 1.18;
    private static final double RETENSION_RATE_PER_TICK = 0.06;
    private static final double SLEEP_MAX_DISPLACEMENT = 0.0020;
    private static final int SLEEP_QUIET_TICKS_REQUIRED = 6;
    private static final int MAX_ACTIVE_TICKS = 160;

    private CableSolver() {
    }

    /** Result of cutting a cable mid-span (either side may be null if cut right at a tip). */
    public record CutResult(CableState left, CableState right) {
    }

    /** Wakes a sleeping cable so it re-solves smoothly after a nearby block change. */
    public static void wake(CableState state) {
        state.setSleeping(false);
        state.setQuietTicks(0);
        state.setActiveTicks(0);
        state.syncPrevToCurrent();
    }

    /**
     * Retensions an intact (both-ends-pinned) cable in place to match {@code tension}, waking it
     * so it immediately pulls tight or drops into a catenary sag without breaking/replacing it.
     */
    public static boolean retension(CableState state, CableTension tension) {
        if (!state.isIntactLink()) {
            return false;
        }
        Vec3d startPt = state.start().pinPoint();
        Vec3d endPt = state.end().pinPoint();
        double straightDist = startPt.distanceTo(endPt);
        double targetLen = straightDist * tension.effectiveSlackFactor(state.spec());
        double oldRest = state.restLength();

        state.setNominalRestLength(targetLen);
        state.setRestLength(targetLen);

        // When pulling tighter, blend interior nodes gently toward the straight chord so a sagging
        // or ground-resting cable lifts cleanly right away without artificial velocity explosions.
        if (targetLen < oldRest - 1.0e-4) {
            Vec3d[] nodes = state.nodes();
            int n = nodes.length;
            double pull = (tension == CableTension.TAUT) ? 0.55 : 0.25;
            for (int i = 1; i < n - 1; i++) {
                double t = i / (double) (n - 1);
                Vec3d chord = startPt.lerp(endPt, t);
                nodes[i] = nodes[i].lerp(chord, pull);
            }
        }
        wake(state);
        return true;
    }

    /** Synchronously settles a cable using a freshly allocated spatial cache. */
    public static void settleImmediate(CableState state, VoxelCollider collider, int maxTicks) {
        settleImmediate(state, collider.newCache(), maxTicks);
    }

    /** Synchronously settles a cable reusing an existing spatial cache. */
    public static void settleImmediate(CableState state, VoxelCollider.SpatialCache cache, int maxTicks) {
        state.setSleeping(false);
        state.setQuietTicks(0);
        state.setActiveTicks(0);
        for (int t = 0; t < maxTicks; t++) {
            double maxMove = stepInternal(state, cache, SETTLE_DRAG_PER_SUBSTEP, true);
            if (maxMove < SLEEP_MAX_DISPLACEMENT * 0.8) {
                state.setQuietTicks(state.quietTicks() + 1);
                if (state.quietTicks() >= 3) {
                    break;
                }
            } else {
                state.setQuietTicks(0);
            }
        }
        state.setSleeping(true);
        state.setQuietTicks(0);
        state.setActiveTicks(0);
    }

    /** Advances an active cable by one 20 Hz game tick. */
    public static boolean stepTick(CableState state, VoxelCollider collider) {
        return stepTick(state, collider.newCache());
    }

    /** Advances an active cable by one 20 Hz game tick using a shared per-tick spatial cache. */
    public static boolean stepTick(CableState state, VoxelCollider.SpatialCache cache) {
        if (state.isSleeping()) {
            return false;
        }
        double maxMove = stepInternal(state, cache, AIR_DRAG_PER_SUBSTEP, false);
        state.setActiveTicks(state.activeTicks() + 1);

        boolean stillRetensioning = state.restLength() > state.nominalRestLength() + 0.005;
        if (maxMove < SLEEP_MAX_DISPLACEMENT && !stillRetensioning) {
            state.setQuietTicks(state.quietTicks() + 1);
        } else if (maxMove < SLEEP_MAX_DISPLACEMENT) {
            // Allow sleep once it stops moving even if held slightly taut over a permanent obstruction
            state.setQuietTicks(state.quietTicks() + 1);
        } else {
            state.setQuietTicks(0);
        }

        if (state.quietTicks() >= SLEEP_QUIET_TICKS_REQUIRED || state.activeTicks() >= MAX_ACTIVE_TICKS) {
            state.setSleeping(true);
            state.setQuietTicks(0);
        }
        return true;
    }

    /**
     * Cuts {@code state} at {@code segmentIndex} (between node {@code segmentIndex} and
     * {@code segmentIndex + 1}), returning two active half-cables with newly freed cut tips.
     */
    public static CutResult cutAt(CableState state, int segmentIndex, UUID leftId, UUID rightId) {
        int n = state.nodeCount();
        int splitNode = Math.max(1, Math.min(n - 2, segmentIndex + 1));

        Vec3d[] orig = state.nodes();
        double totalSegments = n - 1;

        CableState left = null;
        if (splitNode >= 2) {
            Vec3d[] leftNodes = Arrays.copyOfRange(orig, 0, splitNode + 1);
            double leftNom = state.nominalRestLength() * (splitNode / totalSegments);
            double leftRest = state.restLength() * (splitNode / totalSegments);
            left = new CableState(leftId, state.type(), state.start(), CableEndpoint.free(),
                    leftNom, leftRest, leftNodes, false);
            applyCutImpulse(left, true);
        }

        CableState right = null;
        int rightCount = n - splitNode;
        if (rightCount >= 3) {
            Vec3d[] rightNodes = Arrays.copyOfRange(orig, splitNode, n);
            double rightNom = state.nominalRestLength() * ((n - 1 - splitNode) / totalSegments);
            double rightRest = state.restLength() * ((n - 1 - splitNode) / totalSegments);
            right = new CableState(rightId, state.type(), CableEndpoint.free(), state.end(),
                    rightNom, rightRest, rightNodes, false);
            applyCutImpulse(right, false);
        }

        return new CutResult(left, right);
    }

    private static void applyCutImpulse(CableState half, boolean tipAtEnd) {
        int n = half.nodeCount();
        int tipIdx = tipAtEnd ? n - 1 : 0;
        int neighborIdx = tipAtEnd ? n - 2 : 1;
        Vec3d pullDir = half.nodes()[neighborIdx].sub(half.nodes()[tipIdx]).normalized();
        Vec3d kick = pullDir.scale(0.035).add(0.0, -0.025, 0.0);
        half.prevNodes()[tipIdx] = half.nodes()[tipIdx].sub(kick);
        if (n >= 4) {
            half.prevNodes()[neighborIdx] = half.nodes()[neighborIdx].sub(kick.scale(0.45));
        }
    }

    private static double stepInternal(
            CableState state,
            VoxelCollider.SpatialCache cache,
            double baseDrag,
            boolean fastSettle
    ) {
        Vec3d[] nodes = state.nodes();
        Vec3d[] prev = state.prevNodes();
        int n = nodes.length;
        CableSpec spec = state.spec();
        double radius = spec.radius();
        double subDt = TICK_DT / SUBSTEPS;
        double gravStep = GRAVITY * subDt * subDt;
        boolean pinStart = state.start().pinned();
        boolean pinEnd = state.end().pinned();
        BlockCoord startAnchor = pinStart ? state.start().anchorBlock() : null;
        BlockCoord endAnchor = pinEnd ? state.end().anchorBlock() : null;

        // High-tension (TAUT) cables have a tiny gravity-to-tension ratio, so they pull razor-straight
        // instead of stretching under PBD solver compliance while still colliding cleanly with blocks.
        boolean isTaut = false;
        if (pinStart && pinEnd) {
            double straight = state.start().pinPoint().distanceTo(state.end().pinPoint());
            if (straight > 1.0e-4) {
                double excessRatio = (state.nominalRestLength() / straight) - 1.0;
                if (excessRatio <= 0.002) {
                    isTaut = true;
                    gravStep *= 0.02;
                }
            }
        }

        Vec3d[] tickStart = Arrays.copyOf(nodes, n);

        boolean[] touchedGround = new boolean[n];
        Vec3d[] contactNormals = new Vec3d[n];
        boolean anyObstructionPush = false;
        boolean anySeverePush = false;

        double bendAlpha = isTaut ? 0.28 : (spec.bendingStiffness() * 0.035);
        List<Aabb> localBoxes = new ArrayList<>(8);

        // Pre-pass: if a block was just placed directly enclosing nodes, gently lift them out
        // WITHOUT injecting fake Verlet velocity (prevents chaotic launching/jiggling!).
        for (int i = 0; i < n; i++) {
            if ((i == 0 && pinStart) || (i == n - 1 && pinEnd)) {
                continue;
            }
            BlockCoord ignore = (i == 1) ? startAnchor : (i == n - 2 ? endAnchor : null);
            Vec3d p = nodes[i];
            cache.collectLocal(p, radius, ignore, localBoxes);
            for (Aabb box : localBoxes) {
                Aabb.PushResult push = box.pushOutPoint(p, radius, localBoxes);
                if (push != null) {
                    Vec3d delta = push.position().sub(p);
                    if (delta.lengthSq() > 0.02 * 0.02) {
                        anySeverePush = true;
                    }
                    p = push.position();
                    prev[i] = prev[i].add(delta); // zero artificial impulse!
                    anyObstructionPush = true;
                }
            }
            nodes[i] = p;
        }

        double drag = (!fastSettle && anySeverePush) ? OBSTRUCTED_DRAG_PER_SUBSTEP : baseDrag;
        double segLen = state.restLength() / (n - 1);

        for (int s = 0; s < SUBSTEPS; s++) {
            Arrays.fill(touchedGround, false);
            Arrays.fill(contactNormals, null);

            // 1. Verlet integration
            for (int i = 0; i < n; i++) {
                if ((i == 0 && pinStart) || (i == n - 1 && pinEnd)) {
                    continue;
                }
                Vec3d p = nodes[i];
                Vec3d vel = p.sub(prev[i]).scale(drag);
                double vLenSq = vel.lengthSq();
                if (vLenSq > 0.22 * 0.22) {
                    vel = vel.scale(0.22 / Math.sqrt(vLenSq));
                }
                prev[i] = p;
                nodes[i] = new Vec3d(p.x() + vel.x(), p.y() + vel.y() + gravStep, p.z() + vel.z());
            }

            enforcePins(state);

            // 2. High-stiffness distance + bending + O(1) local voxel collision
            for (int iter = 0; iter < CONSTRAINT_ITERS; iter++) {
                boolean reverse = (iter & 1) == 1;

                if (!reverse) {
                    for (int i = 0; i < n - 1; i++) {
                        solveDistance(nodes, i, i + 1, segLen, i == 0 && pinStart, (i + 1) == n - 1 && pinEnd);
                    }
                } else {
                    for (int i = n - 2; i >= 0; i--) {
                        solveDistance(nodes, i, i + 1, segLen, i == 0 && pinStart, (i + 1) == n - 1 && pinEnd);
                    }
                }

                if (bendAlpha > 0.0 && (iter % 4 == 0)) {
                    for (int i = 1; i < n - 1; i++) {
                        Vec3d mid = nodes[i - 1].lerp(nodes[i + 1], 0.5);
                        nodes[i] = nodes[i].lerp(mid, bendAlpha);
                    }
                }

                enforcePins(state);

                boolean checkCollision = (iter % 4 == 3) || (iter >= CONSTRAINT_ITERS - 2);
                if (checkCollision) {
                    for (int i = 0; i < n; i++) {
                        if ((i == 0 && pinStart) || (i == n - 1 && pinEnd)) {
                            continue;
                        }
                        BlockCoord ignore = (i == 1) ? startAnchor : (i == n - 2 ? endAnchor : null);
                        Vec3d p = nodes[i];
                        cache.collectLocal(p, radius, ignore, localBoxes);
                        if (localBoxes.isEmpty()) {
                            continue;
                        }
                        for (Aabb box : localBoxes) {
                            Aabb.PushResult push = box.pushOutPoint(p, radius, localBoxes);
                            if (push != null) {
                                Vec3d delta = push.position().sub(p);
                                p = push.position();
                                // Prevent collision pushout from injecting explosive outward velocity
                                prev[i] = prev[i].add(delta);
                                touchedGround[i] = true;
                                contactNormals[i] = push.normal();
                                anyObstructionPush = true;
                            }
                        }
                        nodes[i] = p;
                    }
                }

                // Segment vs AABB collision on final iteration (prevents 90° corner clipping)
                if (iter == CONSTRAINT_ITERS - 1) {
                    for (int i = 0; i < n - 1; i++) {
                        boolean lockA = (i == 0 && pinStart);
                        boolean lockB = (i + 1 == n - 1 && pinEnd);
                        if (lockA && lockB) {
                            continue;
                        }
                        BlockCoord ignoreA = (i == 0) ? startAnchor : null;
                        BlockCoord ignoreB = (i + 1 == n - 1) ? endAnchor : null;
                        Vec3d a = nodes[i];
                        Vec3d b = nodes[i + 1];
                        cache.collectSegmentLocal(a, b, radius, ignoreA, ignoreB, localBoxes);
                        if (localBoxes.isEmpty()) {
                            continue;
                        }
                        for (Aabb box : localBoxes) {
                            double t = box.segmentPenetrationT(a, b, radius);
                            if (t <= 0.02 || t >= 0.98) {
                                continue;
                            }
                            Vec3d mid = a.lerp(b, t);
                            Aabb.PushResult push = box.pushOutPoint(mid, radius, localBoxes);
                            if (push == null) {
                                continue;
                            }
                            Vec3d delta = push.position().sub(mid);
                            double wA = lockA ? 0.0 : (1.0 - t);
                            double wB = lockB ? 0.0 : t;
                            double denom = wA * wA + wB * wB;
                            if (denom > 1.0e-9) {
                                double inv = 1.0 / denom;
                                if (!lockA) {
                                    Vec3d shiftA = delta.scale(wA * inv);
                                    a = a.add(shiftA);
                                    nodes[i] = a;
                                    prev[i] = prev[i].add(shiftA);
                                    touchedGround[i] = true;
                                    contactNormals[i] = push.normal();
                                }
                                if (!lockB) {
                                    Vec3d shiftB = delta.scale(wB * inv);
                                    b = b.add(shiftB);
                                    nodes[i + 1] = b;
                                    prev[i + 1] = prev[i + 1].add(shiftB);
                                    touchedGround[i + 1] = true;
                                    contactNormals[i + 1] = push.normal();
                                }
                                anyObstructionPush = true;
                            }
                        }
                    }
                }
            }

            // 3. Surface friction
            double friction = spec.surfaceFriction();
            for (int i = 0; i < n; i++) {
                if ((i == 0 && pinStart) || (i == n - 1 && pinEnd)) {
                    continue;
                }
                if (touchedGround[i] && contactNormals[i] != null) {
                    Vec3d vel = nodes[i].sub(prev[i]);
                    Vec3d normal = contactNormals[i];
                    double vn = vel.dot(normal);
                    Vec3d normalComp = normal.scale(vn);
                    Vec3d tangentComp = vel.sub(normalComp);
                    Vec3d dampedVel = tangentComp.scale(1.0 - friction)
                            .add(normalComp.scale(vn > 0 ? 0.05 : 0.0));
                    prev[i] = nodes[i].sub(dampedVel);
                }
            }

            // 4. Prevent vertical singularity pileup when a free end drops straight onto a floor
            if (!pinStart || !pinEnd) {
                preventFloorPileup(nodes, touchedGround, contactNormals, segLen, pinEnd, state.id());
            }
        }

        // 5. Bounded elastic detour relief + automatic retensioning back toward nominalRestLength!
        if (!fastSettle && pinStart && pinEnd) {
            double nominal = state.nominalRestLength();
            double currentRest = state.restLength();
            double actualLen = state.currentArcLength();
            double maxTempLen = nominal * MAX_TEMP_STRETCH_RATIO;

            if (anyObstructionPush && actualLen > currentRest * 1.025 && currentRest < maxTempLen) {
                // Only give bounded elastic give when a newly placed block truly forces a longer path
                double target = Math.min(maxTempLen, actualLen);
                state.setRestLength(currentRest + (target - currentRest) * 0.25);
            } else if (currentRest > nominal) {
                // Retension cleanly back toward nominal length once obstruction is cleared or slack remains
                double nextRest = Math.max(nominal, currentRest - RETENSION_RATE_PER_TICK);
                // If still resting over an obstruction that requires length >= actualLen, don't pull tighter than it
                if (anyObstructionPush && actualLen > nominal) {
                    nextRest = Math.max(nextRest, Math.min(maxTempLen, actualLen * 1.002));
                }
                state.setRestLength(nextRest);
            }
        }

        double maxMove = 0.0;
        for (int i = 0; i < n; i++) {
            double d = nodes[i].distanceTo(tickStart[i]);
            if (d > maxMove) {
                maxMove = d;
            }
        }
        return maxMove;
    }

    private static void enforcePins(CableState state) {
        if (state.start().pinned()) {
            state.nodes()[0] = state.start().pinPoint();
            state.prevNodes()[0] = state.start().pinPoint();
        }
        if (state.end().pinned()) {
            int last = state.nodeCount() - 1;
            state.nodes()[last] = state.end().pinPoint();
            state.prevNodes()[last] = state.end().pinPoint();
        }
    }

    private static void solveDistance(
            Vec3d[] nodes,
            int ia,
            int ib,
            double targetLen,
            boolean lockA,
            boolean lockB
    ) {
        if (lockA && lockB) {
            return;
        }
        Vec3d a = nodes[ia];
        Vec3d b = nodes[ib];
        Vec3d diff = b.sub(a);
        double dist = diff.length();
        if (dist < 1.0e-9) {
            return;
        }
        double err = (dist - targetLen) / dist;
        if (lockA) {
            nodes[ib] = b.sub(diff.scale(err));
        } else if (lockB) {
            nodes[ia] = a.add(diff.scale(err));
        } else {
            Vec3d half = diff.scale(0.5 * err);
            nodes[ia] = a.add(half);
            nodes[ib] = b.sub(half);
        }
    }

    private static void preventFloorPileup(
            Vec3d[] nodes,
            boolean[] touchedGround,
            Vec3d[] contactNormals,
            double segLen,
            boolean pinEnd,
            UUID id
    ) {
        double angle = ((id.getLeastSignificantBits() & 0xFF) / 255.0) * Math.PI * 2.0;
        double biasX = Math.cos(angle);
        double biasZ = Math.sin(angle);
        int n = nodes.length;

        for (int i = 1; i < n; i++) {
            if (!touchedGround[i] || contactNormals[i] == null || contactNormals[i].y() < 0.7) {
                continue;
            }
            if (i == n - 1 && pinEnd) {
                continue;
            }
            Vec3d prevNode = nodes[i - 1];
            Vec3d cur = nodes[i];
            double dx = cur.x() - prevNode.x();
            double dz = cur.z() - prevNode.z();
            double horizSq = dx * dx + dz * dz;
            double minHoriz = segLen * 0.45;
            if (horizSq < minHoriz * minHoriz) {
                double push = (minHoriz - Math.sqrt(horizSq)) * 0.25;
                double dirX, dirZ;
                if (horizSq > 1.0e-6) {
                    double inv = 1.0 / Math.sqrt(horizSq);
                    dirX = dx * inv;
                    dirZ = dz * inv;
                } else {
                    dirX = biasX;
                    dirZ = biasZ;
                }
                nodes[i] = new Vec3d(cur.x() + dirX * push, cur.y(), cur.z() + dirZ * push);
            }
        }
    }
}
