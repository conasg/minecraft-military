package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Aabb;
import com.conasg.modernengineering.core.VoxelCollider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Consumer;

/**
 * Per-voxel bridge from Minecraft's exact {@link VoxelShape} collision geometry into `:core`.
 * Combined with {@link VoxelCollider.SpatialCache}, each visited block is queried at most once
 * per solve/tick, making placement and live preview instantaneous.
 */
public final class LevelVoxelCollider implements VoxelCollider {

    private final Level level;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    public LevelVoxelCollider(Level level) {
        this.level = level;
    }

    @Override
    public void collectBlockColliders(int bx, int by, int bz, Consumer<Aabb> sink) {
        if (by < level.getMinY() || by >= level.getMaxY()) {
            return;
        }
        cursor.set(bx, by, bz);
        if (!level.hasChunkAt(cursor)) {
            return;
        }
        BlockState state = level.getBlockState(cursor);
        if (state.isAir()) {
            return;
        }
        VoxelShape shape = state.getCollisionShape(level, cursor);
        if (shape.isEmpty()) {
            return;
        }
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) ->
                sink.accept(new Aabb(bx + x0, by + y0, bz + z0, bx + x1, by + y1, bz + z1)));
    }
}
