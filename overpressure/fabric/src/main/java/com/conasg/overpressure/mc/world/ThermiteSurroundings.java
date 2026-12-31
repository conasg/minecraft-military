package com.conasg.overpressure.mc.world;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.ThermitePiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.Optional;

/** What a piece of thermite finds in the world, on either side of the game. Land that is not loaded counts as ground. */
public record ThermiteSurroundings(Level level) implements ThermitePiece.Surroundings {

    @Override
    public Optional<ThermitePiece.Hit> hit(Vec3 from, Vec3 to) {
        if (!LoadedLand.hasBlock(level, BlockPos.containing(to.x(), to.y(), to.z()))) {
            return Optional.of(new ThermitePiece.Hit(from, true));
        }
        var hit = level.clip(new ClipContext(new net.minecraft.world.phys.Vec3(from.x(), from.y(), from.z()),
                new net.minecraft.world.phys.Vec3(to.x(), to.y(), to.z()), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) {
            return Optional.empty();
        }
        var at = hit.getLocation();
        return Optional.of(new ThermitePiece.Hit(new Vec3(at.x, at.y, at.z), hit.isInside() || hit.getDirection() == Direction.UP));
    }
}
