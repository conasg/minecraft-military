package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.RocketLauncher.Snag;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** A plane's cruise missiles, sent to a place on the tablet's map. {@link VehicleArms} lets go of them. */
public final class VehicleStrike extends FireControl {

    /** Nearer than this it has no room to turn and dive. */
    static final double NEAREST = 90;
    static final double FURTHEST = 4000;
    /** Roughly what one covers in a second, all in all. */
    private static final double PACE = 74;

    private final VehicleArms arms;

    VehicleStrike(VehicleEntity vehicle, VehicleArms arms) {
        super(vehicle);
        this.arms = arms;
    }

    /** Where the map says to go, or null. */
    @Nullable
    Vec3 target() {
        return target;
    }

    @Override
    public Snag snag() {
        return arms.store().rounds(ShellKind.CRUISE) == 0 ? Snag.EMPTY : target == null ? Snag.NO_TARGET
                : !vehicle.isFlying() ? Snag.DRIVING : reaches(target) ? Snag.NONE : Snag.OFF_AIM;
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
    }

    @Override
    public void fire(int count) {
        if (count > 0 && snag() == Snag.NONE && vehicle.driverSeat() instanceof ServerPlayer pilot) {
            arms.sendCruise(pilot, target);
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
                : away > FURTHEST ? FirePayloads.Problem.TOO_FAR : FirePayloads.Problem.NONE;
        return new FirePayloads.Status(FirePayloads.Link.OK, vehicle.getName().getString(), s.position().x(), s.position().z(),
                Math.atan2(s.forward().x(), s.forward().z()), arms.store().rounds(ShellKind.CRUISE), arms.spec().room(ShellKind.CRUISE),
                null, false, false, VehicleLauncher.CraneUse.NONE, snag(), false, false, snag() == Snag.NONE, false, 0, problem,
                to == null ? BlockPos.ZERO : BlockPos.containing(to), BlockPos.ZERO, NEAREST, FURTHEST, away, away / PACE, 0, hits(),
                false, 0, true);
    }
}
