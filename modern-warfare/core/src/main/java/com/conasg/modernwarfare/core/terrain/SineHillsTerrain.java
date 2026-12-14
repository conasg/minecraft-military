package com.conasg.modernwarfare.core.terrain;

/**
 * Rolling sinusoidal hills over a base height: a deterministic, differentiable test
 * terrain for exercising terrain-following (cresting ridges, not diving into gullies).
 *
 * <p>height(x,z) = base + amplitude · (sin(x/wavelength·2π) + sin(z/wavelength·2π)) / 2
 */
public record SineHillsTerrain(double base, double amplitude, double wavelength) implements TerrainSampler {

    @Override
    public double groundHeight(double x, double z) {
        double k = 2 * Math.PI / wavelength;
        return base + amplitude * (Math.sin(x * k) + Math.sin(z * k)) / 2.0;
    }
}
