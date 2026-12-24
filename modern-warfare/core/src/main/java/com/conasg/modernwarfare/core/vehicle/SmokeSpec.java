package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;

/** Tubes that throw smoke grenades, which make one long cloud between them. */
public record SmokeSpec(List<Tube> tubes) {

    /** @param way which way it throws, one block long */
    public record Tube(Vec3 mouth, Vec3 way) {
    }

    public SmokeSpec {
        tubes = List.copyOf(tubes);
    }

    /** One bit for each tube, all loaded. */
    public int full() {
        return (1 << tubes.size()) - 1;
    }
}
