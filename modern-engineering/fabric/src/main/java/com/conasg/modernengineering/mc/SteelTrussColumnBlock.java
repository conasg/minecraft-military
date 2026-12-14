package com.conasg.modernengineering.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Narrow 8x16x8 structural steel lattice truss column matching a standalone Minecraft wall post.
 * Automatically merges adjoining end collars when stacked vertically or horizontally so two
 * adjoining columns form one uniform steel joint without doubled bands.
 */
public final class SteelTrussColumnBlock extends ConnectedPillarBlock {

    private static final VoxelShape SHAPE_Y = Block.box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0);
    private static final VoxelShape SHAPE_X = Block.box(0.0, 4.0, 4.0, 16.0, 12.0, 12.0);
    private static final VoxelShape SHAPE_Z = Block.box(4.0, 4.0, 0.0, 12.0, 12.0, 16.0);

    public SteelTrussColumnBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction.Axis axis = state.getValue(AXIS);
        return switch (axis) {
            case X -> SHAPE_X;
            case Z -> SHAPE_Z;
            default -> SHAPE_Y;
        };
    }
}
