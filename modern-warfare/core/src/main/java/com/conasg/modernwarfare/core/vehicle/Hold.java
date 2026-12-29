package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The room in a big aircraft as something to drive into. Its floor and ramp become ground for whatever drives there, and
 * its walls guide it, so that nobody has to steer to the inch.
 */
public final class Hold {

    /** The floor is made of flat pieces this long, thin enough to stand on from either side. */
    private static final double PIECE = 0.4;
    private static final double THICK = 0.25;
    /** What stays free between a vehicle and the walls, over its roof, and before the wall in front. */
    private static final double GAP = 0.03;
    private static final double ROOF = 0.10;
    private static final double PASSAGE = 1.0;
    /** The share of its own weight an aircraft can carry. */
    private static final double LIFTS = 0.42;
    /** How far off the middle, and out of line, something may be and still find the ramp. */
    private static final double ASIDE = 1.0;
    private static final double ASKEW = Math.cos(Math.toRadians(35));
    /** Within so many blocks driven it is brought well into line. */
    private static final double GUIDES = 2.5;
    private static final double BELOW = 2.0;
    /** Faster than this inside, it is slowed down, by so much a tick. */
    private static final double WALKING = 3.0;
    private static final double SLOWS = 0.85;

    private Hold() {
    }

    /** Whether one vehicle can be carried in another at all. */
    public static boolean fits(VehicleSpec carrier, VehicleSpec load) {
        if (carrier.ramp().isEmpty() || !carrier.ramp().orElseThrow().whole() || load.flies()) {
            return false;
        }
        Box aisle = carrier.ramp().orElseThrow().aisle();
        Box b = load.bounds();
        return Math.max(b.maxX(), -b.minX()) + GAP < aisle.maxX() && b.maxY() + ROOF < aisle.maxY() - aisle.minY()
                && b.maxZ() - b.minZ() < aisle.maxZ() - PASSAGE - aisle.minZ() && load.mass() <= carrier.mass() * LIFTS;
    }

    /** Where a vehicle is tied down, in the space of the one that carries it. */
    public record Place(Vec3 at, Quat turn) {

        public static Place of(VehicleState carrier, VehicleState load) {
            return new Place(carrier.toLocal(load.position()), carrier.rotation().inverse().times(load.rotation()).normalize());
        }

        public VehicleState on(VehicleState carrier, double steer, double throttle) {
            return new VehicleState(carrier.toWorld(at), carrier.rotation().times(turn).normalize(), carrier.velocity(), carrier.spin(), steer, throttle);
        }

        /** As if the carrier were the world. */
        public VehicleState inside() {
            return VehicleState.parked(at, turn);
        }
    }

    /** From its rear end to its front along the hold, whichever way round it stands. */
    private static double[] ends(VehicleSpec load, Place place) {
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        for (Vec3 corner : corners(load)) {
            double z = place.at().add(place.turn().rotate(corner)).z();
            low = Math.min(low, z);
            high = Math.max(high, z);
        }
        return new double[] {low, high};
    }

    private static List<Vec3> corners(VehicleSpec load) {
        Box b = load.bounds();
        return List.of(new Vec3(b.minX(), 0, b.minZ()), new Vec3(b.maxX(), 0, b.minZ()), new Vec3(b.minX(), 0, b.maxZ()), new Vec3(b.maxX(), 0, b.maxZ()));
    }

    /** Whether it is on the ramp, in the hold or right behind them, and lined up well enough to go on. */
    public static boolean isLinedUp(VehicleSpec carrier, VehicleSpec load, Place place) {
        RampSpec ramp = carrier.ramp().orElseThrow();
        double[] ends = ends(load, place);
        double end = ramp.hinge().z() - ramp.length() * Math.cos(ramp.slope());
        return Math.abs(place.turn().rotate(new Vec3(0, 0, 1)).z()) > ASKEW && Math.abs(place.at().x()) < ASIDE
                && ends[1] > end - 1 && ends[0] < ramp.aisle().maxZ()
                && place.at().y() > ramp.aisle().minY() - BELOW && place.at().y() < ramp.aisle().minY() + 1;
    }

    /** Whether all of it is on the level floor, so that the ramp can close behind it. */
    public static boolean isIn(VehicleSpec carrier, VehicleSpec load, Place place) {
        RampSpec ramp = carrier.ramp().orElseThrow();
        return ends(load, place)[0] > ramp.hinge().z() && isLinedUp(carrier, load, place) && place.at().y() > ramp.aisle().minY() - 0.4;
    }

    /** Whether it stands where the ramp has to go. */
    public static boolean isOnRamp(VehicleSpec carrier, VehicleSpec load, Place place) {
        return isLinedUp(carrier, load, place) && !isIn(carrier, load, place) && ends(load, place)[1] > carrier.ramp().orElseThrow().hinge().z() - 3.5;
    }

    /** Whether somebody could not sit on a seat, because it is standing there. */
    public static boolean blocks(VehicleSpec load, Place place, SeatSpec seat) {
        double[] ends = ends(load, place);
        return seat.hips().z() > ends[0] - 0.35 && seat.hips().z() < ends[1] + 0.35;
    }

    /** The floor and the ramp as ground, for a vehicle around {@code near}. */
    public static List<Box> floor(RampSpec ramp, VehicleState carrier, Vec3 near, double reach) {
        List<Box> pieces = new ArrayList<>();
        double end = ramp.hinge().z() - ramp.length() * Math.cos(ramp.slope());
        int x0 = (int) Math.floor((near.x() - reach) / PIECE);
        int x1 = (int) Math.ceil((near.x() + reach) / PIECE);
        int z0 = (int) Math.floor((near.z() - reach) / PIECE);
        int z1 = (int) Math.ceil((near.z() + reach) / PIECE);
        for (int ix = x0; ix <= x1; ix++) {
            for (int iz = z0; iz <= z1; iz++) {
                Vec3 middle = new Vec3((ix + 0.5) * PIECE, carrier.position().y(), (iz + 0.5) * PIECE);
                Vec3 at = carrier.toLocal(middle);
                if (Math.abs(at.x()) > ramp.aisle().maxX() + PIECE || at.z() < end || at.z() > ramp.aisle().maxZ()) {
                    continue;
                }
                double height = at.z() >= ramp.hinge().z() ? ramp.aisle().minY() : ramp.hinge().y() - (ramp.hinge().z() - at.z()) * Math.tan(ramp.slope());
                double top = carrier.toWorld(new Vec3(at.x(), height, at.z())).y();
                pieces.add(new Box(middle.x() - PIECE / 2, top - THICK, middle.z() - PIECE / 2, middle.x() + PIECE / 2, top, middle.z() + PIECE / 2));
            }
        }
        return pieces;
    }

    /** Keeps something that drives in here off the walls, and brings it into line as it rolls. */
    public static VehicleState guide(VehicleSpec carrier, VehicleSpec load, VehicleState around, VehicleState now) {
        Place place = Place.of(around, now);
        RampSpec ramp = carrier.ramp().orElseThrow();
        double[] ends = ends(load, place);
        double end = ramp.hinge().z() - ramp.length() * Math.cos(ramp.slope());
        if (!isLinedUp(carrier, load, place) || ends[1] < end) {
            return now;
        }
        Vec3 nose = place.turn().rotate(new Vec3(0, 0, 1));
        double off = nose.z() > 0 ? Math.atan2(nose.x(), nose.z()) : Math.atan2(-nose.x(), -nose.z());
        double share = 1 - Math.exp(-now.velocity().sub(around.velocity()).length() * 0.05 / GUIDES);
        Quat turn = Quat.aroundAxis(Vec3.UP, -off * share).times(place.turn()).normalize();
        double x = place.at().x() * (1 - share);
        double z = place.at().z();
        // Only what is between the walls has to keep off them
        double side = ramp.aisle().maxX() - GAP;
        for (Vec3 corner : corners(load)) {
            Vec3 at = turn.rotate(corner);
            if (at.z() + z > ramp.hinge().z()) {
                x = Math.clamp(x, Math.min(0, -side - at.x()), Math.max(0, side - at.x()));
            }
        }
        double past = ends[1] - (ramp.aisle().maxZ() - PASSAGE);
        Vec3 velocity = around.rotation().inverse().rotate(now.velocity().sub(around.velocity()));
        if (ends[0] > ramp.hinge().z() - 2 && velocity.length() > WALKING) {
            velocity = velocity.scale(SLOWS);
        }
        if (past > 0) {
            z -= past;
            velocity = new Vec3(velocity.x(), velocity.y(), Math.min(0, velocity.z()));
        }
        return new VehicleState(around.toWorld(new Vec3(x, place.at().y(), z)), around.rotation().times(turn).normalize(),
                around.velocity().add(around.rotation().rotate(velocity)), now.spin(), now.steer(), now.throttle());
    }

    /**
     * Where somebody can get down from a vehicle that is tied down in here: beside it if there is room, or behind or before
     * it.
     */
    public static Vec3 beside(VehicleSpec carrier, List<VehicleSpec> loads, List<Place> places, int from, double radius) {
        Box aisle = carrier.ramp().orElseThrow().aisle();
        double[] ends = ends(loads.get(from), places.get(from));
        double middle = Math.clamp((ends[0] + ends[1]) / 2 + 1, aisle.minZ() + radius, aisle.maxZ() - radius);
        double wall = aisle.maxX() - radius;
        List<Vec3> spots = List.of(new Vec3(wall, aisle.minY(), middle), new Vec3(-wall, aisle.minY(), middle),
                new Vec3(0, aisle.minY(), ends[1] + radius + 0.1), new Vec3(0, aisle.minY(), ends[0] - radius - 0.1));
        for (Vec3 spot : spots) {
            boolean clear = spot.z() > aisle.minZ() + radius && spot.z() < aisle.maxZ() - radius + 0.01;
            for (int i = 0; i < loads.size() && clear; i++) {
                clear = !HullShape.touches(loads.get(i), places.get(i).inside(), spot, radius - SQUEEZE, 1.7);
            }
            if (clear) {
                return spot;
            }
        }
        return new Vec3(0, aisle.minY(), aisle.maxZ() - radius);
    }

    /** People make themselves this much thinner to get past. */
    public static final double SQUEEZE = 0.12;
}
