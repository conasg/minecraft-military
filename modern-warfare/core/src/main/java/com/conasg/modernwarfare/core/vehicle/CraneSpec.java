package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Optional;

/**
 * A launcher's own crane: a pair of beams that slide out over a pod lying on the ground, lift it and draw it in.
 *
 * @param seat     the middle of a pod in the launcher, from the hinge
 * @param shortest how far the beams must slide out for a pod to hang clear of the vehicle
 * @param longest  as far as they go
 * @param guided   how much nearer or further than that a pod can lie: the crew steady it on its way
 * @param aside    the least it must turn from straight ahead, in degrees, to clear the cab
 * @param deepest  how far down the hook goes
 */
public record CraneSpec(Vec3 seat, double shortest, double longest, double guided, double aside, double deepest) {

    private static final double SHALLOWEST = 0.3;

    /**
     * How to reach a pod.
     *
     * @param turn  where to point the launcher, in degrees
     * @param out   how far the beams slide
     * @param depth how far the hook goes down
     * @param slack how much further out than the hook the pod lies
     * @param swing which way the pod lies, in degrees from the way the launcher points
     */
    public record Reach(double turn, double out, double depth, double slack, double swing) {
    }

    /**
     * @param pod  the middle of a pod, in the vehicle's space
     * @param lies which way it lies, in degrees to the left of the vehicle's nose. Either end will do
     * @return nothing if the crane cannot get to it
     */
    public Optional<Reach> to(LauncherSpec launcher, Vec3 pod, double lies) {
        Vec3 from = pod.sub(launcher.turntable());
        double turn = Math.toDegrees(Math.atan2(from.x(), from.z()));
        double far = Math.hypot(from.x(), from.z()) - middle(launcher);
        double out = Vec3.clamp(far, shortest, longest);
        double depth = launcher.hinge().y() + seat.y() - from.y();
        if (Math.abs(turn) < aside || Math.abs(far - out) > guided || depth < SHALLOWEST || depth > deepest) {
            return Optional.empty();
        }
        double swing = lies - turn;
        return Optional.of(new Reach(turn, out, depth, far - out, swing - 180 * Math.round(swing / 180)));
    }

    /** From the turntable's middle to the middle of a pod in its place. */
    public double middle(LauncherSpec launcher) {
        return launcher.hinge().z() + seat.z();
    }

    /** Where a pod would hang with the launcher turned that way, before it is lowered, in the vehicle's space. */
    public Vec3 hanging(LauncherSpec launcher, double turn) {
        return launcher.onTurntable(new Vec3(0, launcher.hinge().y() + seat.y(),
                middle(launcher) + (shortest + longest) / 2), turn);
    }
}
