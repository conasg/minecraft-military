package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Low-profile industrial junction hub mountable on any wall, ceiling, floor, or pole.
 * Supports up to 12 branching cables (power, field, or data) from a single clean node.
 */
public final class JunctionHubBlock extends Block {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;

    private static final VoxelShape SHAPE_UP = Block.box(3.0, 0.0, 3.0, 13.0, 4.0, 13.0);
    private static final VoxelShape SHAPE_DOWN = Block.box(3.0, 12.0, 3.0, 13.0, 16.0, 13.0);
    private static final VoxelShape SHAPE_NORTH = Block.box(3.0, 3.0, 12.0, 13.0, 13.0, 16.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(3.0, 3.0, 0.0, 13.0, 13.0, 4.0);
    private static final VoxelShape SHAPE_EAST = Block.box(0.0, 3.0, 3.0, 4.0, 13.0, 13.0);
    private static final VoxelShape SHAPE_WEST = Block.box(12.0, 3.0, 3.0, 16.0, 13.0, 13.0);

    public JunctionHubBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case UP -> SHAPE_UP;
            case DOWN -> SHAPE_DOWN;
            case NORTH -> SHAPE_NORTH;
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_WEST;
        };
    }

    /** World-space center attachment point just proud of the junction box face. */
    public static Vec3d attachmentTip(BlockPos pos, BlockState state, double cableRadius) {
        Direction dir = state.getValue(FACING);
        double distFromBase = (4.0 / 16.0) + cableRadius + 0.015;
        double fromCenter = distFromBase - 0.5;
        return new Vec3d(
                pos.getX() + 0.5 + dir.getStepX() * fromCenter,
                pos.getY() + 0.5 + dir.getStepY() * fromCenter,
                pos.getZ() + 0.5 + dir.getStepZ() * fromCenter
        );
    }
}
