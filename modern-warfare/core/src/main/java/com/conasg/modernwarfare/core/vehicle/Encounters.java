package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What one vehicle knows about those around it. Each vehicle is moved by only one computer: its driver's, or the
 * server. So each works out just its own half of a collision, using copies of the others. As they all follow the
 * same rules, the halves match, and nobody has to send anything.
 */
public final class Encounters {

    /** Slower pushes than this are not worth remembering. */
    private static final double SHOVE = 0.8;
    /** How long to go on believing a shove worked, while waiting to hear so from whoever moves that vehicle. */
    private static final int BELIEVE = 6;

    /**
     * Another vehicle close by.
     *
     * @param id   the same from tick to tick
     * @param last how fast it was going a tick ago, before anything it is hitting now slowed it down
     */
    public record Other(int id, VehicleSpec spec, VehicleState state, Vec3 last) {
    }

    /** What this vehicle did to another one. */
    private record Shove(Vec3 before, Vec3 after, int until) {
        /** Whether the other vehicle's own reports show it by now. */
        boolean hasHappened(Vec3 now) {
            Vec3 change = after.sub(before);
            return now.sub(before).dot(change) > 0.4 * change.lengthSq();
        }
    }

    private final Map<Integer, Shove> shoves = new HashMap<>();
    private int now;

    /** Moves a vehicle on by one tick among the others. */
    public void tick(VehicleBody body, DriverInput input, Ground ground, List<Other> others) {
        now++;
        shoves.values().removeIf(shove -> shove.until() < now);
        List<VehicleBody> copies = others.stream().map(this::copy).toList();
        body.tick(input, ground, copies);
        for (int i = 0; i < copies.size(); i++) {
            Vec3 pushed = copies.get(i).velocity();
            if (pushed.sub(copies.get(i).state().velocity()).length() > SHOVE) {
                Other other = others.get(i);
                shoves.put(other.id(), new Shove(other.state().velocity(), pushed, now + BELIEVE));
            }
        }
    }

    private VehicleBody copy(Other other) {
        VehicleState s = other.state();
        Shove shove = shoves.get(other.id());
        // It may have hit us and slowed down already. What we feel is the speed it came with.
        Vec3 velocity = shove == null ? other.last() : shove.hasHappened(s.velocity()) ? s.velocity() : shove.after();
        return new VehicleBody(other.spec(),
                new VehicleState(s.position(), s.rotation(), velocity, s.spin(), s.steer(), s.throttle()));
    }
}
