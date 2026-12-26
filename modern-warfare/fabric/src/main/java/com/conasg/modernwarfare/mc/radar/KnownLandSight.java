package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.LineOfSight;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/**
 * Line of sight over long distances. Land that is not loaded counts as open and stays unloaded: asking the level for its
 * blocks would load or even make it, and stop the game meanwhile.
 */
public final class KnownLandSight implements LineOfSight {

    private final ServerLevel level;
    private int chunkX = Integer.MIN_VALUE;
    private int chunkZ;
    @Nullable
    private LevelChunk chunk;

    public KnownLandSight(ServerLevel level) {
        this.level = level;
    }

    @Override
    public boolean isClear(Vec3 from, Vec3 to) {
        var a = Conv.mc(from);
        var b = Conv.mc(to);
        BlockPos wall = BlockGetter.traverseBlocks(a, b, this, (sight, pos) -> sight.blocks(pos, a, b) ? pos : null, sight -> null);
        return wall == null;
    }

    private boolean blocks(BlockPos pos, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b) {
        LevelChunk here = level.isOutsideBuildHeight(pos) ? null : chunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (here == null) {
            return false;
        }
        BlockState state = here.getBlockState(pos);
        return !state.isAir() && state.getCollisionShape(level, pos).clip(a, b, pos) != null;
    }

    @Nullable
    private LevelChunk chunk(int x, int z) {
        if (x != chunkX || z != chunkZ) {
            chunkX = x;
            chunkZ = z;
            chunk = level.getChunkSource().getChunkNow(x, z);
        }
        return chunk;
    }
}
