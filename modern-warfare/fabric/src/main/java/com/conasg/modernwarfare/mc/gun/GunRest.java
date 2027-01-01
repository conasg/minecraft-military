package com.conasg.modernwarfare.mc.gun;

import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.core.gun.Support;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Whether somebody has their gun lying on something: a wall, a fence, a windowsill. Both sides of the game ask here. */
public final class GunRest {

    /** How far ahead of the eye the front of the gun is, in blocks. */
    private static final double[] AHEAD = {0.5, 0.75, 1.0};
    /** How far below the eye something may be and still hold the gun up. A block's edge is 0.62 below one who stands. */
    private static final double REACH = 0.66;
    /** Blocks per tick. Whoever walks has picked the gun up. */
    private static final double STILL = 0.04;

    private GunRest() {
    }

    /** @param speed over the ground, in blocks per tick */
    public static Support supportOf(Player player, boolean aims, double speed) {
        if (aims && player.onGround() && speed < STILL && isOnSomething(player)) {
            return Support.RESTED;
        }
        return Lying.is(player) ? Support.LYING : player.isCrouching() ? Support.CROUCHED : Support.STANDING;
    }

    private static boolean isOnSomething(Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 ahead = Vec3.directionFromRotation(0, player.getYRot());
        if (hits(player, eye, eye.add(ahead.scale(AHEAD[AHEAD.length - 1])))) {
            return false; // no room for the gun
        }
        for (double far : AHEAD) {
            Vec3 above = eye.add(ahead.scale(far));
            if (hits(player, above, above.subtract(0, REACH, 0))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hits(Player player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS;
    }
}
