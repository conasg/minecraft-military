package com.conasg.modernengineering.core;

/** Physical and visual specification of a flexible cable variant. */
public record CableSpec(
        String id,
        double radius,
        double maxSpan,
        double defaultSlackFactor,
        double bendingStiffness,
        double surfaceFriction,
        boolean drapeToGround,
        int bodyRgb,
        int endCapRgb
) {
}
