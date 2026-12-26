package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Where to point a gun that is carried along at speed. A shell keeps the speed of the plane it leaves, and what it is meant
 * for has flown on by the time it gets there.
 */
public final class GunLead {

    private static final int ROUNDS = 6;

    private GunLead() {
    }

    /**
     * @param way     which way to point the gun, one block long
     * @param seconds until the shell gets there
     */
    public record Aim(Vec3 way, double seconds) {
    }

    /**
     * @param carried how fast the gun moves, in blocks per second
     * @param moving  the same for the target
     */
    public static Aim at(ShellKind kind, Vec3 muzzle, Vec3 carried, Vec3 target, Vec3 moving) {
        Vec3 to = target.sub(muzzle);
        Vec3 drift = moving.sub(carried);
        double seconds = 0;
        Vec3 aim = to;
        for (int i = 0; i < ROUNDS; i++) {
            aim = to.add(drift.scale(seconds)).add(0, ShellKind.GRAVITY * seconds * seconds / 2, 0);
            seconds = aim.length() / kind.speed();
        }
        return new Aim(aim.normalize(), seconds);
    }

    /** Where a shell fired now would be once it is this far from where the gun was. */
    public static Vec3 lands(ShellKind kind, Vec3 muzzle, Vec3 way, Vec3 carried, double range) {
        Vec3 velocity = way.scale(kind.speed()).add(carried);
        double seconds = range / velocity.length();
        return muzzle.add(velocity.scale(seconds)).add(0, -ShellKind.GRAVITY * seconds * seconds / 2, 0);
    }
}
