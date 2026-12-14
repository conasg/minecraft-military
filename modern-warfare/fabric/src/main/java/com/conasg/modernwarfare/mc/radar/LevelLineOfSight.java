package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.LineOfSight;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Line-of-sight against the world, realised with {@code Level.clip} — the same block raycast used
 * for selection and projectiles. The sweeping radar only calls this for the narrow sector its beam
 * currently covers, so the expensive raycasts are naturally rate-limited.
 */
public final class LevelLineOfSight implements LineOfSight {

    private final Level level;

    public LevelLineOfSight(Level level) {
        this.level = level;
    }

    @Override
    public boolean isClear(Vec3 from, Vec3 to) {
        net.minecraft.world.phys.Vec3 a = Conv.mc(from);
        net.minecraft.world.phys.Vec3 b = Conv.mc(to);
        BlockHitResult hit = level.clip(new ClipContext(
                a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        // Clear if the ray reached the target without hitting a block first.
        return hit.getType() == HitResult.Type.MISS;
    }
}
