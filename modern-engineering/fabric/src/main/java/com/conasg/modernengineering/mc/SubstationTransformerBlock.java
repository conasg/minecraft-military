package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.api.CablePortProvider;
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

import java.util.List;

/**
 * Heavy finned steel substation transformer with side cooling radiators and 4 tall top ceramic
 * HV/LV insulator bushings. Acts as a high-capacity distribution hub for power stations and city
 * grid substations.
 */
public final class SubstationTransformerBlock extends Block implements CablePortProvider {

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape SHAPE = Block.box(0.5, 0.0, 0.5, 15.5, 16.0, 15.5);

    public SubstationTransformerBlock(Properties properties) {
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
        return SHAPE;
    }

    @Override
    public List<CablePort> cablePorts(BlockState state) {
        Direction f = state.getValue(FACING);
        // 4 top ceramic HV/LV bushings + front/back lower busbar taps
        return List.of(
                CablePortProvider.oriented(f, 4.0 / 16.0, 1.0, 4.5 / 16.0, Direction.UP, null),
                CablePortProvider.oriented(f, 12.0 / 16.0, 1.0, 4.5 / 16.0, Direction.UP, null),
                CablePortProvider.oriented(f, 4.0 / 16.0, 1.0, 11.5 / 16.0, Direction.UP, null),
                CablePortProvider.oriented(f, 12.0 / 16.0, 1.0, 11.5 / 16.0, Direction.UP, null),
                CablePortProvider.oriented(f, 0.5, 7.0 / 16.0, 0.5 / 16.0, Direction.NORTH, null),
                CablePortProvider.oriented(f, 0.5, 7.0 / 16.0, 15.5 / 16.0, Direction.SOUTH, null)
        );
    }
}
