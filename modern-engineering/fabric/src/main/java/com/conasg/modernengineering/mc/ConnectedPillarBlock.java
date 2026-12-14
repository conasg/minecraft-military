package com.conasg.modernengineering.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Axis-aligned structural pillar/column that automatically connects to identical same-axis
 * neighbors so collar caps / end borders only appear on the true ends of a multi-block beam
 * (or on both ends of a standalone single block).
 */
public class ConnectedPillarBlock extends RotatedPillarBlock {

    /** True when the model's +Y end (UP for Y, NORTH for Z, EAST for X) is an exposed cap. */
    public static final BooleanProperty CAP_TOP = BooleanProperty.create("cap_top");
    /** True when the model's -Y end (DOWN for Y, SOUTH for Z, WEST for X) is an exposed cap. */
    public static final BooleanProperty CAP_BOTTOM = BooleanProperty.create("cap_bottom");

    public ConnectedPillarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(CAP_TOP, true)
                .setValue(CAP_BOTTOM, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(CAP_TOP, CAP_BOTTOM);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState base = super.getStateForPlacement(ctx);
        if (base == null) {
            return null;
        }
        return updateCaps(base, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess scheduledTickAccess,
                                     BlockPos pos, Direction direction, BlockPos neighborPos,
                                     BlockState neighborState, RandomSource random) {
        Direction.Axis axis = state.getValue(AXIS);
        if (direction == topDirection(axis)) {
            return state.setValue(CAP_TOP, !connectsTo(neighborState, axis));
        }
        if (direction == bottomDirection(axis)) {
            return state.setValue(CAP_BOTTOM, !connectsTo(neighborState, axis));
        }
        return state;
    }

    private BlockState updateCaps(BlockState state, LevelReader level, BlockPos pos) {
        Direction.Axis axis = state.getValue(AXIS);
        boolean capTop = !connectsTo(level.getBlockState(pos.relative(topDirection(axis))), axis);
        boolean capBottom = !connectsTo(level.getBlockState(pos.relative(bottomDirection(axis))), axis);
        return state.setValue(CAP_TOP, capTop).setValue(CAP_BOTTOM, capBottom);
    }

    private boolean connectsTo(BlockState other, Direction.Axis axis) {
        return other.getBlock() == this && other.hasProperty(AXIS) && other.getValue(AXIS) == axis;
    }

    public static Direction topDirection(Direction.Axis axis) {
        return switch (axis) {
            case X -> Direction.EAST;
            case Z -> Direction.NORTH;
            case Y -> Direction.UP;
        };
    }

    public static Direction bottomDirection(Direction.Axis axis) {
        return switch (axis) {
            case X -> Direction.WEST;
            case Z -> Direction.SOUTH;
            case Y -> Direction.DOWN;
        };
    }
}
