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
 * Compact ceramic cable insulator post that mounts onto any face of a pole, wall, roof,
 * generator, radar, or computer. Cables snap cleanly to its tip (and can also attach directly
 * to any other solid block face without needing an insulator).
 */
public final class InsulatorBlock extends Block {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;

    private static final VoxelShape SHAPE_UP = Block.box(6.0, 0.0, 6.0, 10.0, 7.0, 10.0);
    private static final VoxelShape SHAPE_DOWN = Block.box(6.0, 9.0, 6.0, 10.0, 16.0, 10.0);
    private static final VoxelShape SHAPE_NORTH = Block.box(6.0, 6.0, 9.0, 10.0, 10.0, 16.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(6.0, 6.0, 0.0, 10.0, 10.0, 7.0);
    private static final VoxelShape SHAPE_EAST = Block.box(0.0, 6.0, 6.0, 7.0, 10.0, 10.0);
    private static final VoxelShape SHAPE_WEST = Block.box(9.0, 6.0, 6.0, 16.0, 10.0, 10.0);

    public InsulatorBlock(Properties properties) {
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

    /** World-space cable attachment tip cleanly above the top cap of this insulator block. */
    public static Vec3d attachmentTip(BlockPos pos, BlockState state, double cableRadius) {
        Direction dir = state.getValue(FACING);
        // Model cap ends at 7.5/16 from the base face; offset cleanly clear of collision box + cable radius
        double distFromBase = (7.5 / 16.0) + cableRadius + 0.015;
        double fromCenter = distFromBase - 0.5;
        double cx = pos.getX() + 0.5 + dir.getStepX() * fromCenter;
        double cy = pos.getY() + 0.5 + dir.getStepY() * fromCenter;
        double cz = pos.getZ() + 0.5 + dir.getStepZ() * fromCenter;
        return new Vec3d(cx, cy, cz);
    }
}
