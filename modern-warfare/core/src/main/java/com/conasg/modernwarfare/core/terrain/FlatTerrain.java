package com.conasg.modernwarfare.core.terrain;

/** Flat ground at a constant height. */
public record FlatTerrain(double height) implements TerrainSampler {

    @Override
    public double groundHeight(double x, double z) {
        return height;
    }
}
