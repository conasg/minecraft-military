package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A radar that rides on a vehicle. In a plane's nose it sees everything in a wide cone ahead of it at once, and nothing beside
 * or behind it. One that turns on an arm sees all round.
 */
public final class NoseRadar implements Sensor {

    private final Spec spec;
    private Vec3 facing = new Vec3(0, 0, 1);

    /** @param halfWidth how far to each side of the nose it sees, in degrees. 180 for all round */
    public record Spec(double range, double halfWidth) {
    }

    public NoseRadar(Spec spec) {
        this.spec = spec;
    }

    public Spec spec() {
        return spec;
    }

    /** @param way where the nose points, one block long */
    public void face(Vec3 way) {
        facing = way;
    }

    /** What it gives away while it is on. */
    public Emission emission(Vec3 from) {
        return new Emission(from, spec.range(), facing, Math.toRadians(spec.halfWidth()));
    }

    @Override
    public List<Detection> update(Vec3 sensorPos, List<DetectableTarget> world, LineOfSight los, double dt) {
        List<Detection> found = new ArrayList<>();
        double edge = spec.halfWidth() >= 180 ? -2 : Math.cos(Math.toRadians(spec.halfWidth()));
        for (DetectableTarget target : world) {
            Vec3 to = target.position().sub(sensorPos);
            double away = to.length();
            if (away > 1 && away <= spec.range() * target.signature() && to.dot(facing) / away >= edge
                    && los.isClear(sensorPos, target.position())) {
                found.add(new Detection(target.id(), target.position(), target.velocity()));
            }
        }
        return found;
    }
}
