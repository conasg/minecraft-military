package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.radar.RadarSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * The long-range phased-array radar: a fixed staring panel. {@code FACING} is its boresight —
 * it sees a 120° sector out of its face to very long range, and nothing behind. No moving
 * parts, so it's an ordinary (oversized) block model, not a GeckoLib renderer.
 */
public class ArrayRadarBlock extends RadarBlock {

    public static final net.minecraft.world.level.block.state.properties.EnumProperty<Direction> FACING =
            HorizontalDirectionalBlock.FACING;

    public ArrayRadarBlock(Properties properties, RadarSpec spec,
                           Supplier<BlockEntityType<RadarBlockEntity>> beType) {
        super(properties, spec, beType);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // The array faces AWAY from the player placing it — you stand at the site looking out
        // along the threat axis you want covered.
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL; // static panel — a plain (big) JSON model
    }

    /** The boresight azimuth in the core's bearing convention (atan2(x, z)). */
    public static double boresight(BlockState state) {
        Direction dir = state.getValue(FACING);
        return Math.atan2(dir.getStepX(), dir.getStepZ());
    }
}
