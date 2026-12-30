package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.flight.FlightRoute;
import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.CruiseMissileItem;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** A plane's cruise missiles, sent to a place on the tablet's map. {@link VehicleArms} lets go of them. */
public final class VehicleStrike extends FireControl {

    /** Nearer than this it has no room to turn and dive. */
    static final double NEAREST = 90;
    static final double FURTHEST = 4000;
    /** Roughly what one covers in a second, all in all. */
    private static final double PACE = 74;
    /** A plane this near to the first corner has done that one itself. */
    public static final double PASSED = 100;
    public static final MissileConfig MISSILE = CruiseMissileItem.STORM_SHADOW_CONFIG;

    private final VehicleArms arms;
    /** Where a missile goes round by on the way to the target. Heights mean nothing. */
    private List<BlockPos> route = List.of();

    VehicleStrike(VehicleEntity vehicle, VehicleArms arms) {
        super(vehicle);
        this.arms = arms;
    }

    void setRoute(List<BlockPos> corners) {
        route = List.copyOf(corners.size() > FlightRoute.MOST_CORNERS ? corners.subList(0, FlightRoute.MOST_CORNERS) : corners);
    }

    /** The same as places for a missile to follow. */
    List<com.conasg.modernwarfare.core.math.Vec3> way() {
        return route.stream().map(at -> new com.conasg.modernwarfare.core.math.Vec3(at.getX() + 0.5, 0, at.getZ() + 0.5)).toList();
    }

    void tick() {
        if (!route.isEmpty() && way().getFirst().horizontalDistance(vehicle.state().position()) < PASSED) {
            route = route.subList(1, route.size());
        }
    }

    /** How far a missile let go now would fly. */
    private double length(Vec3 to) {
        List<com.conasg.modernwarfare.core.math.Vec3> all = new ArrayList<>();
        all.add(vehicle.state().position());
        all.addAll(way());
        all.add(Conv.core(to));
        return FlightRoute.line(all, MISSILE).length();
    }

    /** Whether one can get to the target the way it is drawn. */
    boolean reachesTarget() {
        return target != null && reaches(target) && FlightRoute.reaches(length(target), MISSILE);
    }

    /** Where the map says to go, or null. */
    @Nullable
    Vec3 target() {
        return target;
    }

    @Override
    public Snag snag() {
        return arms.store().rounds(ShellKind.CRUISE) == 0 ? Snag.EMPTY : target == null ? Snag.NO_TARGET
                : !vehicle.isFlying() ? Snag.DRIVING : reachesTarget() ? Snag.NONE : Snag.OFF_AIM;
    }

    boolean reaches(Vec3 place) {
        double away = vehicle.state().position().horizontalDistance(Conv.core(place));
        return away >= NEAREST && away <= FURTHEST;
    }

    /** The plane itself may be far above it. */
    @Override
    int unknownGround() {
        return vehicle.level().getSeaLevel();
    }

    @Override
    void replan() {
        // it finds its own way
    }

    @Override
    public void lay() {
        // nothing to turn
    }

    @Override
    public void stow() {
        target = null;
        route = List.of();
    }

    @Override
    public void fire(int count) {
        if (count > 0 && snag() == Snag.NONE && vehicle.driverSeat() instanceof ServerPlayer pilot) {
            arms.sendCruise(pilot, target, way());
        }
    }

    @Override
    public void fireAll() {
        fire(1);
    }

    @Override
    FirePayloads.Status status() {
        VehicleState s = vehicle.state();
        Vec3 to = target;
        double away = to == null ? 0 : s.position().horizontalDistance(Conv.core(to));
        FirePayloads.Problem problem = to == null ? FirePayloads.Problem.NO_TARGET : away < NEAREST ? FirePayloads.Problem.TOO_NEAR
                : away > FURTHEST || !reachesTarget() ? FirePayloads.Problem.TOO_FAR : FirePayloads.Problem.NONE;
        return new FirePayloads.Status(FirePayloads.Link.OK, vehicle.getName().getString(), s.position().x(), s.position().z(),
                Math.atan2(s.forward().x(), s.forward().z()), arms.store().rounds(ShellKind.CRUISE), arms.spec().room(ShellKind.CRUISE),
                null, false, false, VehicleLauncher.CraneUse.NONE, snag(), false, false, snag() == Snag.NONE, false, 0, problem,
                to == null ? BlockPos.ZERO : BlockPos.containing(to), BlockPos.ZERO, NEAREST, FURTHEST, away, to == null ? 0 : length(to) / PACE, 0, hits(),
                false, 0, true, null, route, false);
    }
}
