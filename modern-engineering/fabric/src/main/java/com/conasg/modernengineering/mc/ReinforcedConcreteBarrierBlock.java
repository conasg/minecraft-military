package com.conasg.modernengineering.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Heavy poured-concrete military Jersey / blast perimeter barrier with sloped deflection profile
 * and Obsidian-tier bunker hardness.
 */
public final class ReinforcedConcreteBarrierBlock extends Block {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    // Runs east-west when facing north/south, and north-south when facing east/west
    private static final VoxelShape SHAPE_NS = Shapes.or(
            Block.box(0.0, 0.0, 2.0, 16.0, 4.0, 14.0),
            Block.box(0.0, 4.0, 4.0, 16.0, 10.0, 12.0),
            Block.box(0.0, 10.0, 6.0, 16.0, 16.0, 10.0)
    );
    private static final VoxelShape SHAPE_EW = Shapes.or(
            Block.box(2.0, 0.0, 0.0, 14.0, 4.0, 16.0),
            Block.box(4.0, 4.0, 0.0, 12.0, 10.0, 16.0),
            Block.box(6.0, 10.0, 0.0, 10.0, 16.0, 16.0)
    );

    public ReinforcedConcreteBarrierBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction dir = state.getValue(FACING);
        return (dir == Direction.EAST || dir == Direction.WEST) ? SHAPE_EW : SHAPE_NS;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
