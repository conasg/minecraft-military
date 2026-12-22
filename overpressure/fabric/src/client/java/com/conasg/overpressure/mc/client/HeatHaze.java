package com.conasg.overpressure.mc.client;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Hot exhaust jets that make the air behind them shimmer. Mods add theirs while the level is being
 * drawn; {@link BlastPostEffect} bends the finished picture around them in the same frame.
 */
public final class HeatHaze {

    static final int MAX_JETS = 4;
    /** Beyond this the shimmer is smaller than a pixel. */
    private static final double MAX_DISTANCE = 110.0;

    record Jet(Vec3 nozzle, Vec3 direction, float radius, float length) {}

    private static final List<Jet> JETS = new ArrayList<>();

    private HeatHaze() {}

    /**
     * @param nozzle    world position the exhaust leaves from
     * @param direction unit vector the exhaust blows towards
     * @param radius    nozzle radius in blocks
     * @param length    how far behind the nozzle the air still shimmers, in blocks
     */
    public static void addJet(Vec3 nozzle, Vec3 direction, float radius, float length) {
        JETS.add(new Jet(nozzle, direction, radius, length));
    }

    /** Takes this frame's nearest jets, leaving none behind for the next frame. */
    static List<Jet> drain(Vec3 camera) {
        if (JETS.isEmpty()) {
            return List.of();
        }
        List<Jet> near = new ArrayList<>(JETS);
        JETS.clear();
        near.removeIf(j -> j.nozzle.distanceToSqr(camera) > MAX_DISTANCE * MAX_DISTANCE);
        near.sort(Comparator.comparingDouble(j -> j.nozzle.distanceToSqr(camera)));
        return near.size() > MAX_JETS ? near.subList(0, MAX_JETS) : near;
    }
}
