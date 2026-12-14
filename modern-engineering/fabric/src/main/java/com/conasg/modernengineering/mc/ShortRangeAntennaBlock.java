package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Modern compact VHF/UHF Short-Range Dipole Antenna (100-block radius).
 * Connect to an indoor {@link WirelessTransceiverBlock} via a Data or Combined cable.
 */
public final class ShortRangeAntennaBlock extends Block {

    private static final VoxelShape SHAPE = Block.box(5.0, 0.0, 5.0, 11.0, 16.0, 11.0);

    public ShortRangeAntennaBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** Coaxial feed point at the base junction box of this antenna. */
    public static Vec3d coaxFeedPoint(BlockPos pos, double cableRadius) {
        return new Vec3d(pos.getX() + 0.5, pos.getY() + (3.0 / 16.0) + cableRadius, pos.getZ() + 0.5);
    }
}
