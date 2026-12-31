package com.conasg.overpressure.mc.world;

import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Live view of the chunks that are already loaded. Main server thread only; never loads a chunk. */
public record LoadedWorldView(ServerLevel level) implements VoxelWorldView {

    @Override
    public VoxelMaterial get(int x, int y, int z) {
        return isLoaded(x, y, z)
                ? BlockMaterialMapper.classify(level.getBlockState(new BlockPos(x, y, z)))
                : VoxelMaterial.AIR;
    }

    @Override
    public boolean isLoaded(int x, int y, int z) {
        return y >= minY() && y <= maxY() && LoadedLand.has(level, x >> 4, z >> 4);
    }

    @Override
    public int minY() {
        return level.getMinY();
    }

    @Override
    public int maxY() {
        return level.getMaxY();
    }
}
