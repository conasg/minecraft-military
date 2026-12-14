package com.conasg.modernengineering.core;

import java.util.Arrays;
import java.util.UUID;

/**
 * Complete mutable simulation and persistence state of a single flexible cable.
 * <p>
 * Most of the time a cable is {@link #isSleeping() sleeping} (zero per-tick cost).
 * When placed, disturbed by a nearby block change, or cut mid-span, it becomes active
 * for a short burst until kinetic motion settles back below the sleep threshold.
 */
public final class CableState {

    private final UUID id;
    private final CableType type;
    private CableEndpoint start;
    private CableEndpoint end;
    private double nominalRestLength;
    private double restLength;
    private Vec3d[] nodes;
    private Vec3d[] prevNodes;
    private boolean sleeping;
    private int quietTicks;
    private int activeTicks;

    public CableState(
            UUID id,
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            double restLength,
            Vec3d[] nodes,
            boolean sleeping
    ) {
        this(id, type, start, end, restLength, restLength, nodes, sleeping);
    }

    public CableState(
            UUID id,
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            double nominalRestLength,
            double restLength,
            Vec3d[] nodes,
            boolean sleeping
    ) {
        if (nodes == null || nodes.length < 2) {
            throw new IllegalArgumentException("Cable requires at least 2 nodes");
        }
        this.id = id;
        this.type = type;
        this.start = start;
        this.end = end;
        this.nominalRestLength = Math.max(0.05, nominalRestLength);
        this.restLength = Math.max(0.05, restLength);
        this.nodes = Arrays.copyOf(nodes, nodes.length);
        this.prevNodes = Arrays.copyOf(nodes, nodes.length);
        this.sleeping = sleeping;
    }

    public UUID id() {
        return id;
    }

    public CableType type() {
        return type;
    }

    public CableSpec spec() {
        return type.spec();
    }

    public CableEndpoint start() {
        return start;
    }

    public void setStart(CableEndpoint start) {
        this.start = start;
    }

    public CableEndpoint end() {
        return end;
    }

    public void setEnd(CableEndpoint end) {
        this.end = end;
    }

    public double nominalRestLength() {
        return nominalRestLength;
    }

    public void setNominalRestLength(double nominalRestLength) {
        this.nominalRestLength = Math.max(0.05, nominalRestLength);
    }

    public double restLength() {
        return restLength;
    }

    public void setRestLength(double restLength) {
        this.restLength = Math.max(0.05, restLength);
    }

    public int nodeCount() {
        return nodes.length;
    }

    public Vec3d[] nodes() {
        return nodes;
    }

    public Vec3d[] prevNodes() {
        return prevNodes;
    }

    public Vec3d node(int index) {
        return nodes[index];
    }

    public boolean isSleeping() {
        return sleeping;
    }

    public void setSleeping(boolean sleeping) {
        this.sleeping = sleeping;
        if (sleeping) {
            syncPrevToCurrent();
        }
    }

    public int quietTicks() {
        return quietTicks;
    }

    public void setQuietTicks(int quietTicks) {
        this.quietTicks = quietTicks;
    }

    public int activeTicks() {
        return activeTicks;
    }

    public void setActiveTicks(int activeTicks) {
        this.activeTicks = activeTicks;
    }

    public void syncPrevToCurrent() {
        System.arraycopy(nodes, 0, prevNodes, 0, nodes.length);
    }

    /** True if both endpoints are pinned (an intact end-to-end connection). */
    public boolean isIntactLink() {
        return start.pinned() && end.pinned();
    }

    /** True if neither endpoint is pinned (completely loose cable lying on the world). */
    public boolean isCompletelyLoose() {
        return !start.pinned() && !end.pinned();
    }

    public double currentArcLength() {
        double total = 0.0;
        for (int i = 0; i < nodes.length - 1; i++) {
            total += nodes[i].distanceTo(nodes[i + 1]);
        }
        return total;
    }

    public Aabb bounds(double margin) {
        return Aabb.fromPoints(nodes, margin);
    }
}
